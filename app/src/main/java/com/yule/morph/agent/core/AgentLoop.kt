package com.yule.morph.agent.core

import com.yule.morph.agent.provider.AgentModelRetry
import com.yule.morph.agent.provider.LlmAssistantTurn
import com.yule.morph.agent.provider.LlmChatRequest
import com.yule.morph.agent.provider.LlmProvider
import com.yule.morph.agent.provider.ProviderEvent
import java.util.concurrent.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class AgentRunStatus { COMPLETED, AWAITING_USER, CANCELLED, FAILED }

data class AgentLoopConfig(
    val maxSteps: Int = 20,
    val repeatWarnAt: Int = 2,
    val repeatBreakAt: Int = 3,
    val maxHistoryChars: Int = 160_000
)

data class AgentModelConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val maxTokens: Int? = null,
    val reasoningEffort: String? = null
)

sealed interface AgentLoopEvent {
    data class DraftUpdated(val messageId: String, val parts: List<ChatPart>) : AgentLoopEvent
    data object DraftCleared : AgentLoopEvent
    data class AssistantCommitted(val message: ChatMessage) : AgentLoopEvent
    data class ToolUpdated(val messageId: String, val tool: ChatPart.Tool) : AgentLoopEvent
    data class StatusChanged(val statusText: String?) : AgentLoopEvent
}

data class AgentLoopOutcome(
    val messages: List<ChatMessage>,
    val status: AgentRunStatus,
    val errorMessage: String? = null
)

class AgentLoop(
    private val provider: LlmProvider,
    private val tools: List<AgentTool>,
    private val env: AgentToolEnv,
    private val modelConfig: AgentModelConfig,
    private val config: AgentLoopConfig = AgentLoopConfig(),
    private val retry: AgentModelRetry = AgentModelRetry(),
    private val systemPromptProvider: (List<AgentTool>) -> String = { "" },
    private val fileLineResolver: (String) -> String = { it },
    private val pendingInbox: () -> List<String> = { emptyList() },
    private val toolPermissionProvider: (String) -> ToolPermissionMode? = { null },
    private val hiddenToolsProvider: () -> Set<String> = { emptySet() },
    private val networkToolDisabledProvider: () -> Boolean = { false }
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun run(
        initialMessages: List<ChatMessage>,
        runController: AgentRunController,
        onMessagesCheckpoint: suspend (List<ChatMessage>) -> Unit = {},
        onEvent: suspend (AgentLoopEvent) -> Unit = {}
    ): AgentLoopOutcome {
        val messages = initialMessages.toMutableList()
        val visibleTools = tools.filter { toolPermissionProvider(it.name) != ToolPermissionMode.DENY && it.name !in hiddenToolsProvider() }

        suspend fun persist() {
            onMessagesCheckpoint(messages.toList())
        }

        try {
            // 统一入口：审批/回答后恢复未完成的工具批次。
            val last = messages.lastOrNull()
            if (last != null && last.role == MessageRole.ASSISTANT && last.toolParts.isNotEmpty() && !last.isToolBatchSettled()) {
                runBatch(messages, last.id, runController, onEvent, { persist() })
                val after = messages.lastOrNull()
                if (after == null || !after.isToolBatchSettled()) {
                    onEvent(AgentLoopEvent.StatusChanged(null))
                    persist()
                    return AgentLoopOutcome(messages.toList(), AgentRunStatus.AWAITING_USER)
                }
            }

            var round = 1
            var lastBatchSig: String? = null
            var consecutiveIdenticalBatches = 0
            var forcedWrapUpReason: String? = null

            while (true) {
                runController.throwIfCancelled()

                val inbox = pendingInbox().filter { it.isNotBlank() }
                if (inbox.isNotEmpty()) {
                    inbox.forEach { text ->
                        messages.add(ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text(text))))
                    }
                    persist()
                }

                val trimmed = trimContext(messages, config.maxHistoryChars)
                if (trimmed != messages) {
                    messages.clear()
                    messages.addAll(trimmed)
                    persist()
                }

                val request = LlmChatRequest(
                    baseUrl = modelConfig.baseUrl,
                    apiKey = modelConfig.apiKey,
                    model = modelConfig.model,
                    systemPrompt = systemPromptProvider(visibleTools),
                    messagesJson = OpenAiMessageProjector.project(messages, fileLineResolver),
                    tools = visibleTools.map { it.spec() },
                    maxTokens = modelConfig.maxTokens,
                    reasoningEffort = modelConfig.reasoningEffort
                )

                val draftId = "draft-$round"
                var textBuf = StringBuilder()
                var reasoningBuf = StringBuilder()
                var lastUsage: TokenUsage? = null

                fun draftParts(): List<ChatPart> {
                    val parts = mutableListOf<ChatPart>()
                    val reasoning = reasoningBuf.toString().trim()
                    if (reasoning.isNotEmpty()) parts.add(ChatPart.Reasoning(reasoning))
                    val text = textBuf.toString()
                    if (text.isNotBlank()) parts.add(ChatPart.Text(text))
                    return parts
                }

                onEvent(AgentLoopEvent.StatusChanged("正在思考…"))

                val modelStartNs = System.nanoTime()
                val turn = retry.execute(
                    runController = runController,
                    onRetry = { ev ->
                        onEvent(
                            AgentLoopEvent.StatusChanged(
                                "网络波动，稍后重试（第 ${ev.attempt}/${ev.maxRetries} 次）：${ev.reason.take(40)}"
                            )
                        )
                    }
                ) {
                    textBuf = StringBuilder()
                    reasoningBuf = StringBuilder()
                    lastUsage = null
                    onEvent(AgentLoopEvent.DraftCleared)
                    provider.completeStream(request, runController) { ev ->
                        when (ev) {
                            is ProviderEvent.TextDelta -> {
                                textBuf.append(ev.text)
                                onEvent(AgentLoopEvent.StatusChanged("正在生成回复…"))
                                onEvent(AgentLoopEvent.DraftUpdated(draftId, draftParts()))
                            }
                            is ProviderEvent.ReasoningDelta -> {
                                reasoningBuf.append(ev.text)
                                onEvent(AgentLoopEvent.DraftUpdated(draftId, draftParts()))
                            }
                            is ProviderEvent.Usage -> {
                                lastUsage = ev.usage
                            }
                            is ProviderEvent.Retrying -> Unit
                            ProviderEvent.RequestStarted -> Unit
                        }
                    }
                }

                val modelElapsedMs = ((System.nanoTime() - modelStartNs) / 1_000_000L).coerceAtLeast(0L)
                onEvent(AgentLoopEvent.DraftCleared)

                if (turn.stopReason == StopReason.CONTENT_FILTER) {
                    onEvent(AgentLoopEvent.StatusChanged(null))
                    return AgentLoopOutcome(
                        messages = messages.toList(),
                        status = AgentRunStatus.FAILED,
                        errorMessage = "模型服务商拦截了本次回复（content_filter）。请调整提问或更换模型。"
                    )
                }

                val parts = mutableListOf<ChatPart>()
                val reasoningText = turn.reasoning.trim()
                if (reasoningText.isNotEmpty()) parts.add(ChatPart.Reasoning(reasoningText))
                val textText = turn.text.trim()
                if (textText.isNotEmpty()) parts.add(ChatPart.Text(textText))

                val usedCallIds = mutableSetOf<String>()
                turn.toolCalls.forEach { call ->
                    var callId = call.id.ifBlank { newToolCallId() }
                    if (callId in usedCallIds) {
                        var suffix = 2
                        while ("${callId}_$suffix" in usedCallIds) suffix++
                        callId = "${callId}_$suffix"
                    }
                    usedCallIds.add(callId)

                    if (turn.stopReason == StopReason.MAX_TOKENS) {
                        parts.add(
                            ChatPart.Tool(
                                toolCallId = callId,
                                toolName = call.name,
                                argumentsJson = call.argumentsJson,
                                approvalState = ApprovalState.AUTO,
                                state = ToolExecState.ERROR,
                                outputJson = buildJsonObject {
                                    put("ok", false)
                                    put("code", "TRUNCATED_TOOL_CALL")
                                    put("message", "模型输出达到长度上限，工具参数可能不完整；本次未执行，请精简参数后重新提交。")
                                }.toString(),
                                summary = "输出被长度上限截断，未执行"
                            )
                        )
                    } else {
                        val tool = tools.firstOrNull { it.name == call.name }
                        val parsedArgs = parseArgsObject(call.argumentsJson)
                        val permMode = toolPermissionProvider(call.name)
                        if (call.name in hiddenToolsProvider()) {
                            parts.add(
                                ChatPart.Tool(
                                    toolCallId = callId,
                                    toolName = call.name,
                                    argumentsJson = call.argumentsJson,
                                    approvalState = ApprovalState.DENIED,
                                    state = ToolExecState.FINISHED,
                                    outputJson = buildJsonObject {
                                        put("ok", false)
                                        put("code", "NETWORK_TOOLS_HIDDEN")
                                        put("message", "该联网工具已被用户在「联网工具展示」设置中隐藏关闭，本次未执行。请勿编造结果。")
                                    }.toString(),
                                    summary = "联网工具已隐藏关闭"
                                )
                            )
                        } else if (permMode == ToolPermissionMode.DENY) {
                            parts.add(
                                ChatPart.Tool(
                                    toolCallId = callId,
                                    toolName = call.name,
                                    argumentsJson = call.argumentsJson,
                                    approvalState = ApprovalState.DENIED,
                                    state = ToolExecState.FINISHED,
                                    outputJson = buildJsonObject {
                                        put("ok", false)
                                        put("code", "TOOL_PERMISSION_DENIED")
                                        put("message", "用户已在工具权限设置中将该工具设为「默认拒绝」，本次未执行且不会弹确认框。请改用其他可用工具或直接文字回答用户，不要反复重试。")
                                    }.toString(),
                                    summary = "已按工具权限设置拒绝（默认拒绝）"
                                )
                            )
                        } else {
                            val needsApproval = when (permMode) {
                                ToolPermissionMode.ASK -> true
                                ToolPermissionMode.ALLOW -> tool?.alwaysRequiresUserInteraction == true
                                ToolPermissionMode.DENY -> false
                                null -> tool?.needsApproval(parsedArgs) == true
                            }
                            parts.add(
                                ChatPart.Tool(
                                    toolCallId = callId,
                                    toolName = call.name,
                                    argumentsJson = call.argumentsJson,
                                    approvalState = if (needsApproval) ApprovalState.PENDING else ApprovalState.AUTO,
                                    state = if (needsApproval) ToolExecState.AWAITING_APPROVAL else ToolExecState.READY
                                )
                            )
                        }
                    }
                }

                val msg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    parts = parts,
                    usage = turn.usage ?: lastUsage,
                    elapsedMs = modelElapsedMs
                )
                messages.add(msg)
                persist()
                onEvent(AgentLoopEvent.AssistantCommitted(msg))

                if (turn.stopReason == StopReason.MAX_TOKENS) {
                    if (msg.toolParts.isNotEmpty()) {
                        if (round >= config.maxSteps && forcedWrapUpReason == null) {
                            forcedWrapUpReason = "达到单次执行步数预算（${config.maxSteps} 步）"
                            messages.add(
                                ChatMessage(
                                    role = MessageRole.USER,
                                    parts = listOf(ChatPart.Text("已达到单次执行步数预算。下一轮仅做阶段性总结，不要调用任何新工具。")),
                                    isInternal = true
                                )
                            )
                            persist()
                        }
                        round++
                        continue
                    }
                    onEvent(AgentLoopEvent.StatusChanged(null))
                    return AgentLoopOutcome(
                        messages = messages.toList(),
                        status = AgentRunStatus.FAILED,
                        errorMessage = "模型输出额度已耗尽但未生成正文，请降低思考强度或调整模型"
                    )
                }

                if (forcedWrapUpReason != null) {
                    if (msg.toolParts.isNotEmpty()) {
                        var updatedMsg = msg
                        for (toolPart in msg.toolParts) {
                            if (toolPart.isSettled) continue
                            val updated = toolPart.copy(
                                outputJson = buildJsonObject {
                                    put("ok", false)
                                    put("code", "STEP_BUDGET_EXHAUSTED")
                                    put("message", "已进入收尾阶段，本次工具未执行")
                                }.toString(),
                                state = ToolExecState.ERROR,
                                summary = "收尾阶段工具调用已跳过"
                            )
                            updatedMsg = updatedMsg.withToolPartUpdated(updated)
                            replaceMessage(messages, msg.id, updatedMsg)
                            onEvent(AgentLoopEvent.ToolUpdated(msg.id, updated))
                        }
                        persist()
                        if (updatedMsg.textContent.isEmpty()) {
                            messages.add(
                                ChatMessage(
                                    role = MessageRole.ASSISTANT,
                                    parts = listOf(
                                        ChatPart.Text("已触发单次任务预算保护，停止继续调用工具。已完成的结果均已保留，你可以点击「继续」或发送补充说明让我接着处理。")
                                    )
                                )
                            )
                            persist()
                        }
                        onEvent(AgentLoopEvent.StatusChanged(null))
                        return AgentLoopOutcome(messages.toList(), AgentRunStatus.COMPLETED)
                    }
                    persist()
                    onEvent(AgentLoopEvent.StatusChanged(null))
                    return AgentLoopOutcome(messages.toList(), AgentRunStatus.COMPLETED)
                }

                if (msg.toolParts.isNotEmpty()) {
                    val batchMsg = runBatch(messages, msg.id, runController, onEvent, { persist() }) ?: msg
                    if (!batchMsg.isToolBatchSettled()) {
                        onEvent(AgentLoopEvent.StatusChanged(null))
                        persist()
                        return AgentLoopOutcome(messages.toList(), AgentRunStatus.AWAITING_USER)
                    }

                    val signature = batchMsg.toolParts.joinToString("\u001f") {
                        "${it.toolName}:${it.argumentsJson.trim()}"
                    }
                    if (signature == lastBatchSig) {
                        consecutiveIdenticalBatches++
                    } else {
                        lastBatchSig = signature
                        consecutiveIdenticalBatches = 1
                    }

                    if (consecutiveIdenticalBatches == config.repeatWarnAt && forcedWrapUpReason == null) {
                        messages.add(
                            ChatMessage(
                                role = MessageRole.USER,
                                parts = listOf(ChatPart.Text("检测到你可能在重复调用相同的工具和参数。请不要原样重复相同参数调用；如果已有足够信息，请直接总结结果或换用不同参数。")),
                                isInternal = true
                            )
                        )
                        persist()
                    }
                    if (consecutiveIdenticalBatches >= config.repeatBreakAt && forcedWrapUpReason == null) {
                        forcedWrapUpReason = "检测到连续重复工具调用，触发防空转收尾"
                        messages.add(
                            ChatMessage(
                                role = MessageRole.USER,
                                parts = listOf(ChatPart.Text("检测到连续重复工具调用，已触发防空转收尾。下一轮严禁调用任何工具，只用文字总结已完成的事实与未完成原因。")),
                                isInternal = true
                            )
                        )
                        persist()
                    }

                    if (forcedWrapUpReason == null && round >= config.maxSteps) {
                        forcedWrapUpReason = "达到单次执行步数预算（${config.maxSteps} 步）"
                        messages.add(
                            ChatMessage(
                                role = MessageRole.USER,
                                parts = listOf(ChatPart.Text("已达到单次执行步数预算。下一轮仅做阶段性总结，不要调用任何新工具。")),
                                isInternal = true
                            )
                        )
                        persist()
                    }

                    round++
                    continue
                }

                // 模型以纯文本结束。
                val queued = pendingInbox().filter { it.isNotBlank() }
                if (queued.isNotEmpty()) {
                    queued.forEach { text ->
                        messages.add(ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text(text))))
                    }
                    persist()
                    round++
                    continue
                }

                if (msg.textContent.isBlank()) {
                    messages.removeAll { it.id == msg.id }
                    persist()
                    onEvent(AgentLoopEvent.StatusChanged(null))
                    return AgentLoopOutcome(
                        messages = messages.toList(),
                        status = AgentRunStatus.FAILED,
                        errorMessage = "模型未返回正文或工具调用，请稍后重试或更换模型"
                    )
                }

                onEvent(AgentLoopEvent.StatusChanged(null))
                return AgentLoopOutcome(messages.toList(), AgentRunStatus.COMPLETED)
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                val lastAssistantIdx = messages.indexOfLast { it.role == MessageRole.ASSISTANT }
                if (lastAssistantIdx >= 0) {
                    val assistant = messages[lastAssistantIdx]
                    if (assistant.toolParts.any { !it.isSettled }) {
                        var updatedMsg = assistant
                        for (toolPart in assistant.toolParts) {
                            if (toolPart.isSettled) continue
                            val updated = toolPart.copy(
                                outputJson = OpenAiMessageProjector.toolInterruptedJson(),
                                state = ToolExecState.ERROR,
                                summary = "已停止或中断"
                            )
                            updatedMsg = updatedMsg.withToolPartUpdated(updated)
                        }
                        messages[lastAssistantIdx] = updatedMsg
                        persist()
                    }
                }
                onEvent(AgentLoopEvent.DraftCleared)
                onEvent(AgentLoopEvent.StatusChanged(null))
            }
            return AgentLoopOutcome(messages.toList(), AgentRunStatus.CANCELLED)
        }
    }

    private suspend fun runBatch(
        messages: MutableList<ChatMessage>,
        messageId: String,
        runController: AgentRunController,
        onEvent: suspend (AgentLoopEvent) -> Unit,
        persist: suspend () -> Unit
    ): ChatMessage? {
        fun currentMessage(): ChatMessage? = messages.firstOrNull { it.id == messageId }

        fun replacePart(updated: ChatPart.Tool) {
            val idx = messages.indexOfFirst { it.id == messageId }
            if (idx >= 0) messages[idx] = messages[idx].withToolPartUpdated(updated)
        }

        // 阶段一：处理非执行类 settle（用户拒绝 / ask_user 已回答）。
        val initialParts = currentMessage()?.toolParts.orEmpty()
        for (part in initialParts) {
            if (part.isSettled) continue
            val updated: ChatPart.Tool? = when (part.approvalState) {
                ApprovalState.DENIED -> {
                    val reason = part.summary.trim().ifBlank { "用户取消了该操作" }
                    part.copy(
                        outputJson = buildJsonObject {
                            put("ok", false)
                            put("code", "USER_DENIED")
                            put("message", reason)
                        }.toString(),
                        state = ToolExecState.FINISHED,
                        summary = part.summary.ifBlank { "已拒绝" }
                    )
                }
                ApprovalState.ANSWERED -> {
                    part.copy(
                        outputJson = buildJsonObject {
                            put("ok", true)
                            put("answer", part.summary)
                        }.toString(),
                        state = ToolExecState.FINISHED
                    )
                }
                else -> null
            }
            if (updated != null) {
                replacePart(updated)
                onEvent(AgentLoopEvent.ToolUpdated(messageId, updated))
                persist()
            }
        }

        // 阶段二：按顺序执行可执行工具。
        val executableSnapshot = currentMessage()?.toolParts.orEmpty()
        for (part in executableSnapshot) {
            if (part.isSettled) continue
            if (part.toolName == "ask_user") continue
            if (part.approvalState != ApprovalState.AUTO && part.approvalState != ApprovalState.APPROVED) continue

            runController.throwIfCancelled()

            val running = part.copy(state = ToolExecState.RUNNING)
            replacePart(running)
            onEvent(AgentLoopEvent.ToolUpdated(messageId, running))
            persist()
            onEvent(AgentLoopEvent.StatusChanged("正在执行工具：${part.toolName}…"))

            val tool = tools.firstOrNull { it.name == part.toolName }
            val toolStartNs = System.nanoTime()
            val rawResult: ChatPart.Tool = try {
                if (tool == null) {
                    running.copy(
                        outputJson = buildJsonObject {
                            put("ok", false)
                            put("code", "TOOL_NOT_AVAILABLE")
                            put("message", "当前不可用工具：${part.toolName}，请使用已提供的工具列表中的工具")
                        }.toString(),
                        state = ToolExecState.ERROR,
                        summary = "当前不可用工具：${part.toolName}"
                    )
                } else if (tool.isNetworkTool && networkToolDisabledProvider()) {
                    // Tool-level network gate: chat with the model is never blocked by this switch.
                    running.copy(
                        outputJson = buildJsonObject {
                            put("ok", false)
                            put("code", "NETWORK_DISABLED")
                            put("message", "联网工具当前已被用户关闭（「禁用联网工具」已开启），本次未发起网络请求。请正常继续与用户对话，并明确提醒用户：使用该联网工具需要开启联网，请前往「设置 → AI 助手（BYOK）」关闭「禁用联网工具」开关后再试；不要编造查询结果。")
                        }.toString(),
                        state = ToolExecState.FINISHED,
                        summary = "联网工具未开启，本次未执行"
                    )
                } else {
                    val output = tool.execute(parseArgsObject(part.argumentsJson), env)
                    running.copy(
                        outputJson = output.payloadJson,
                        summary = output.summary,
                        taskIds = output.taskIds,
                        state = ToolExecState.FINISHED
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                val message = (e.message ?: e.javaClass.simpleName).take(500)
                running.copy(
                    outputJson = buildJsonObject {
                        put("ok", false)
                        put("code", "TOOL_ERROR")
                        put("message", message)
                    }.toString(),
                    state = ToolExecState.ERROR,
                    summary = "工具执行出错：${message.take(60)}"
                )
            }

            val toolElapsedMs = ((System.nanoTime() - toolStartNs) / 1_000_000L).coerceAtLeast(0L)
            val result = rawResult.copy(elapsedMs = toolElapsedMs)
            replacePart(result)
            onEvent(AgentLoopEvent.ToolUpdated(messageId, result))
            persist()
        }

        return currentMessage()
    }

    private fun replaceMessage(messages: MutableList<ChatMessage>, messageId: String, updated: ChatMessage) {
        val idx = messages.indexOfFirst { it.id == messageId }
        if (idx >= 0) messages[idx] = updated
    }

    private fun parseArgsObject(raw: String): JsonObject =
        runCatching {
            json.parseToJsonElement(raw.ifBlank { "{}" }) as? JsonObject
        }.getOrNull() ?: JsonObject(emptyMap())

    companion object {
        fun recoverInterruptedToolParts(messages: List<ChatMessage>): Pair<List<ChatMessage>, Boolean> {
            var changed = false
            val updated = messages.map { msg ->
                if (msg.role != MessageRole.ASSISTANT ||
                    msg.toolParts.none { !it.isSettled && it.state == ToolExecState.RUNNING }
                ) {
                    msg
                } else {
                    changed = true
                    val newParts = msg.parts.map { part ->
                        if (part is ChatPart.Tool && !part.isSettled && part.state == ToolExecState.RUNNING) {
                            part.copy(
                                outputJson = OpenAiMessageProjector.toolInterruptedJson(),
                                state = ToolExecState.ERROR,
                                summary = "上次运行中断，状态未知"
                            )
                        } else {
                            part
                        }
                    }
                    msg.copy(parts = newParts)
                }
            }
            return updated to changed
        }

        fun trimContext(messages: List<ChatMessage>, maxChars: Int): List<ChatMessage> {
            if (messages.isEmpty()) return messages
            val last = messages.last()
            if (last.role == MessageRole.ASSISTANT && last.toolParts.isNotEmpty() && !last.isToolBatchSettled()) {
                return messages
            }
            if (maxChars <= 0) return messages

            fun messageChars(msg: ChatMessage): Int = msg.parts.sumOf { part ->
                when (part) {
                    is ChatPart.Text -> part.text.length
                    is ChatPart.Reasoning -> part.text.length
                    is ChatPart.Tool -> part.argumentsJson.length + (part.outputJson?.length ?: 0)
                }
            }

            var total = messages.sumOf { messageChars(it) }
            if (total <= maxChars) return messages

            val protectedIndex = messages.indexOfLast { it.role == MessageRole.USER && !it.isInternal }
            var start = 0
            while (start < messages.size && total > maxChars) {
                if (messages.size - start <= 6) break
                if (start == protectedIndex) break
                total -= messageChars(messages[start])
                start++
            }
            if (start == 0) return messages

            val kept = messages.subList(start, messages.size).toMutableList()
            val foldLimit = kept.size - 8
            for (i in 0 until foldLimit.coerceAtLeast(0)) {
                val msg = kept[i]
                if (msg.role != MessageRole.ASSISTANT || msg.toolParts.isEmpty()) continue
                var changed = false
                val newParts = msg.parts.map { part ->
                    val output = (part as? ChatPart.Tool)?.outputJson
                    if (part is ChatPart.Tool && output != null && output.length > 2000) {
                        changed = true
                        part.copy(
                            outputJson = buildJsonObject {
                                put("ok", true)
                                put("folded", true)
                                put("note", "早期工具结果已折叠")
                                put("summary", part.summary)
                            }.toString()
                        )
                    } else {
                        part
                    }
                }
                if (changed) kept[i] = msg.copy(parts = newParts)
            }
            return kept
        }
    }
}
