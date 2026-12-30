package com.yule.morph.agent.core

import com.yule.morph.agent.tools.SessionDeliveryState

/** Ordered item inside a process segment so tools stay interleaved exactly between thinking blocks. */
sealed interface ProcessItem {
    data class Reasoning(val text: String) : ProcessItem
    data class ToolCall(val tool: ChatPart.Tool) : ProcessItem
}

/** Flat LazyColumn rows so each bubble/process block composes and measures independently. */
sealed interface ChatRow {
    val key: String

    data object NotConfiguredBanner : ChatRow {
        override val key: String get() = "row_not_configured"
    }

    data object WelcomeCard : ChatRow {
        override val key: String get() = "row_welcome"
    }

    data class Suggestion(val index: Int) : ChatRow {
        override val key: String get() = "row_suggestion_$index"
    }

    data class UserMsg(val message: ChatMessage) : ChatRow {
        override val key: String get() = "user_${message.id}"
    }

    /** One contiguous chunk of reasoning + tool calls (a turn may have multiple cards). */
    data class Process(
        val processKey: String,
        val turnKey: String,
        val items: List<ProcessItem>,
        val isActiveSegment: Boolean,
        val isRunningNow: Boolean
    ) : ChatRow {
        override val key: String get() = "process_$processKey"
        val reasoning: List<String> get() = items.filterIsInstance<ProcessItem.Reasoning>().map { it.text }
        val tools: List<ChatPart.Tool> get() = items.filterIsInstance<ProcessItem.ToolCall>().map { it.tool }
    }

    /** Assistant utterance spoken between tool/reasoning steps — rendered standalone outside process cards. */
    data class SegmentText(val messageId: String, val text: String) : ChatRow {
        override val key: String get() = "segtext_$messageId"
    }

    /** Compact footer summarizing total thinking blocks and tool calls of the turn's activity segments. */
    data class ProcessSummary(
        val turnKey: String,
        val thinkingCount: Int,
        val toolCount: Int
    ) : ChatRow {
        override val key: String get() = "procsum_$turnKey"
    }

    data class Answer(
        val turnKey: String,
        val finalText: String,
        val isLive: Boolean,
        val usage: TokenUsage?,
        val elapsedMs: Long = 0L,
        val trace: List<AnswerTraceStage> = emptyList()
    ) : ChatRow {
        override val key: String get() = "answer_$turnKey"
    }

    data class Delivery(val state: SessionDeliveryState) : ChatRow {
        override val key: String get() = "delivery_${state.sourceMessageId}"
    }
}

enum class AnswerTraceKind { MODEL, TOOL }

/** One timed stage inside an assistant turn (a model round or a tool execution). */
data class AnswerTraceStage(
    val kind: AnswerTraceKind,
    val title: String,
    val detail: String,
    val durationMs: Long,
    val startMs: Long,
    val durationKnown: Boolean = true
)

object ChatRowsBuilder {
    val suggestionsData: List<Triple<String, String, String>> = listOf(
        Triple("图片批量转 JPG", "把这批图片统一转成 JPG，质量 85", "先点底部「附件」选图片"),
        Triple("视频提取 MP3 音频", "把视频里的声音提取出来存成 MP3", "先点底部「附件」选视频"),
        Triple("PDF 提取指定页", "把这份 PDF 的第 1–3 页单独提取出来", "先点底部「附件」选 PDF"),
        Triple("单位与进制快算", "72 华氏度是多少摄氏度？顺便把 255 转成十六进制", "无需附件，直接点发送即可")
    )

    fun build(
        nonInternalMessages: List<ChatMessage>,
        isRunning: Boolean,
        awaitingUser: Boolean,
        draftParts: List<ChatPart>,
        delivery: SessionDeliveryState?,
        showNotConfigured: Boolean
    ): List<ChatRow> {
        val rows = mutableListOf<ChatRow>()
        if (showNotConfigured) rows.add(ChatRow.NotConfiguredBanner)
        val groups = groupAgentConversation(nonInternalMessages, isRunning)
        if (groups.isEmpty() && draftParts.isEmpty()) {
            rows.add(ChatRow.WelcomeCard)
            suggestionsData.indices.forEach { rows.add(ChatRow.Suggestion(it)) }
        }

        var lastUserMsgId = "start"
        groups.forEachIndexed { index, group ->
            when (group) {
                is ConversationGroup.User -> {
                    lastUserMsgId = group.message.id
                    rows.add(ChatRow.UserMsg(group.message))
                }
                is ConversationGroup.AgentTurn -> {
                    val turnKey = "turn_$lastUserMsgId"
                    val isActiveTurn = isRunning && index == groups.lastIndex
                    val allTools = group.messages.flatMap { it.toolParts }
                    val liveDraftText = draftParts.filterIsInstance<ChatPart.Text>().joinToString("\n") { it.text }

                    val cleanFinalIdx = group.messages.indexOfLast { it.toolParts.isEmpty() && it.textContent.isNotBlank() }
                    val finalIdx = when {
                        cleanFinalIdx >= 0 -> cleanFinalIdx
                        !isActiveTurn -> group.messages.indexOfLast { it.textContent.isNotBlank() }
                        else -> -1
                    }
                    val finalText = if (finalIdx >= 0) group.messages[finalIdx].textContent else ""

                    var segIndex = 0
                    var segItems = mutableListOf<ProcessItem>()

                    fun flushSegment(isActive: Boolean) {
                        if (segItems.isNotEmpty() || isActive) {
                            val segKey = "${turnKey}_seg${segIndex++}"
                            rows.add(
                                ChatRow.Process(
                                    processKey = segKey,
                                    turnKey = turnKey,
                                    items = segItems.toList(),
                                    isActiveSegment = isActive,
                                    isRunningNow = isActiveTurn
                                )
                            )
                        }
                        segItems = mutableListOf()
                    }

                    group.messages.forEachIndexed { msgIdx, m ->
                        m.parts.forEach { part ->
                            when (part) {
                                is ChatPart.Reasoning -> if (part.text.isNotBlank()) segItems.add(ProcessItem.Reasoning(part.text))
                                is ChatPart.Tool -> segItems.add(ProcessItem.ToolCall(part))
                                is ChatPart.Text -> Unit
                            }
                        }
                        val spoken = m.textContent.trim()
                        if (spoken.isNotEmpty()) {
                            if (msgIdx == finalIdx) {
                                flushSegment(isActive = false)
                            } else {
                                // Intermediate spoken words split the process stream and stand on their own.
                                flushSegment(isActive = false)
                                rows.add(ChatRow.SegmentText(messageId = m.id, text = m.textContent))
                            }
                        }
                    }

                    draftParts.forEach { part ->
                        if (part is ChatPart.Reasoning && part.text.isNotBlank()) segItems.add(ProcessItem.Reasoning(part.text))
                    }
                    val isLiveAnswer = isActiveTurn && liveDraftText.isNotBlank()
                    val trailingActive = isActiveTurn && !isLiveAnswer
                    flushSegment(isActive = trailingActive)

                    val thinkingCount = group.messages.sumOf { m ->
                        m.parts.count { it is ChatPart.Reasoning && it.text.isNotBlank() }
                    } + draftParts.count { it is ChatPart.Reasoning && it.text.isNotBlank() }
                    val toolCount = allTools.size
                    if (thinkingCount > 0 || toolCount > 0) {
                        rows.add(ChatRow.ProcessSummary(turnKey = turnKey, thinkingCount = thinkingCount, toolCount = toolCount))
                    }

                    if (finalText.isNotBlank() || isLiveAnswer) {
                        val usage = if (!isActiveTurn) group.messages.lastOrNull { it.usage != null }?.usage else null
                        val trace = if (!isActiveTurn) buildAnswerTrace(group.messages) else emptyList()
                        val elapsedMs = if (!isActiveTurn) {
                            trace.sumOf { it.durationMs }.takeIf { it > 0L } ?: group.messages.sumOf { it.elapsedMs }
                        } else 0L
                        rows.add(
                            ChatRow.Answer(
                                turnKey = turnKey,
                                finalText = finalText,
                                isLive = isLiveAnswer,
                                usage = usage,
                                elapsedMs = elapsedMs,
                                trace = trace
                            )
                        )
                    }
                }
            }
        }

        if (!isRunning && !awaitingUser && delivery != null && delivery.items.isNotEmpty()) {
            rows.add(ChatRow.Delivery(delivery))
        }
        return rows
    }
    /** Builds ordered per-stage timings for a completed assistant turn. */
    fun buildAnswerTrace(messages: List<ChatMessage>): List<AnswerTraceStage> {
        val stages = mutableListOf<AnswerTraceStage>()
        var cursor = 0L
        messages.forEach { msg ->
            val tools = msg.toolParts
            if (msg.elapsedMs > 0L) {
                val isToolRound = tools.isNotEmpty()
                val title = if (isToolRound) "思考" else "回复"
                val detail = if (isToolRound) "决定调用 ${tools.size} 个工具" else ""
                stages += AnswerTraceStage(AnswerTraceKind.MODEL, title, detail, msg.elapsedMs, cursor)
                cursor += msg.elapsedMs
            }
            tools.forEach { tool ->
                val known = tool.elapsedMs >= 0L
                stages += AnswerTraceStage(
                    kind = AnswerTraceKind.TOOL,
                    title = "工具 · ${tool.toolName}",
                    detail = tool.summary,
                    durationMs = if (known) tool.elapsedMs else 0L,
                    startMs = cursor,
                    durationKnown = known
                )
                if (known) cursor += tool.elapsedMs
            }
        }
        return stages
    }

}
