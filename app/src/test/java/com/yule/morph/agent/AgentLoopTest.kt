package com.yule.morph.agent

import com.yule.morph.agent.core.AgentCancelledException
import com.yule.morph.agent.core.AgentLoop
import com.yule.morph.agent.core.AgentLoopConfig
import com.yule.morph.agent.core.AgentLoopEvent
import com.yule.morph.agent.core.AgentModelConfig
import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.isToolBatchSettled
import com.yule.morph.agent.core.AgentRunStatus
import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolCall
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ApprovalState
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.core.StopReason
import com.yule.morph.agent.core.ToolExecState
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.agent.provider.AgentModelRetry
import com.yule.morph.agent.provider.LlmAssistantTurn
import com.yule.morph.agent.provider.LlmChatRequest
import com.yule.morph.agent.provider.LlmProvider
import com.yule.morph.agent.provider.ProviderEvent
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopTest {

    private class ScriptedProvider : LlmProvider {
        val requests = mutableListOf<LlmChatRequest>()
        private val scripts = mutableListOf<suspend (onEvent: suspend (ProviderEvent) -> Unit) -> LlmAssistantTurn>()

        fun enqueue(script: suspend (onEvent: suspend (ProviderEvent) -> Unit) -> LlmAssistantTurn) {
            scripts.add(script)
        }

        override suspend fun completeStream(
            request: LlmChatRequest,
            runController: AgentRunController,
            onEvent: suspend (ProviderEvent) -> Unit
        ): LlmAssistantTurn {
            requests.add(request)
            val script = scripts.removeAt(0)
            return script(onEvent)
        }
    }

    private class FakeEnv : AgentToolEnv {
        override fun sessionFiles(): List<SessionFileEntry> = emptyList()
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult =
            EnvSubmitResult(payloadJson = """{"ok":true}""", summary = humanSummary, taskIds = emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult(payloadJson = """{"ok":true}""", summary = "done")
    }

    private class EchoTool(private val onExecute: (JsonObject) -> Unit = {}) : AgentTool {
        override val name: String = "echo"
        override val description: String = "echo text"
        var execCount = 0

        override fun parametersSchema(): JsonObject = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("text", buildJsonObject { put("type", "string") })
            })
        }

        override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
            execCount++
            onExecute(arguments)
            val text = arguments["text"]?.jsonPrimitive?.contentOrNull ?: ""
            return ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", true)
                    put("echo", text)
                }.toString(),
                summary = "echo $text"
            )
        }
    }

    private class ConfirmTool : AgentTool {
        override val name: String = "confirm"
        override val description: String = "needs confirmation"
        var execCount = 0

        override fun parametersSchema(): JsonObject = buildJsonObject { put("type", "object") }
        override fun needsApproval(arguments: JsonObject): Boolean = true

        override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
            execCount++
            return ToolOutput(payloadJson = """{"ok":true,"confirmed":true}""", summary = "confirmed")
        }
    }

    private class AskUserTool : AgentTool {
        override val name: String = "ask_user"
        override val description: String = "ask user"
        var execCount = 0

        override fun parametersSchema(): JsonObject = buildJsonObject { put("type", "object") }
        override fun needsApproval(arguments: JsonObject): Boolean = true

        override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
            execCount++
            throw AssertionError("should not run")
        }
    }

    private class CancellingTool : AgentTool {
        override val name: String = "cancel_me"
        override val description: String = "cancels the run"
        var controller: AgentRunController? = null

        override fun parametersSchema(): JsonObject = buildJsonObject { put("type", "object") }

        override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
            controller?.cancel()
            throw AgentCancelledException()
        }
    }

    private fun userMessage(text: String): ChatMessage =
        ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text(text)))

    private fun toolCallTurn(
        vararg calls: AgentToolCall,
        stopReason: StopReason = StopReason.TOOL_USE,
        text: String = ""
    ): LlmAssistantTurn = LlmAssistantTurn(
        text = text,
        reasoning = "",
        toolCalls = calls.toList(),
        stopReason = stopReason
    )

    private fun textTurn(text: String): suspend (onEvent: suspend (ProviderEvent) -> Unit) -> LlmAssistantTurn = {
        LlmAssistantTurn(
            text = text,
            reasoning = "",
            toolCalls = emptyList(),
            stopReason = StopReason.END_TURN
        )
    }

    private fun newLoop(
        provider: LlmProvider,
        tools: List<AgentTool>,
        config: AgentLoopConfig = AgentLoopConfig(),
        pendingInbox: () -> List<String> = { emptyList() }
    ): AgentLoop = AgentLoop(
        provider = provider,
        tools = tools,
        env = FakeEnv(),
        modelConfig = AgentModelConfig(
            baseUrl = "https://example.test/v1",
            apiKey = "test-key",
            model = "test-model"
        ),
        config = config,
        retry = AgentModelRetry(sleep = {}),
        pendingInbox = pendingInbox
    )

    @Test
    fun simpleTextStreamCommitsDraftAndFinalMessage() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue { onEvent ->
            onEvent(ProviderEvent.TextDelta("你"))
            onEvent(ProviderEvent.TextDelta("好"))
            LlmAssistantTurn(
                text = "你好",
                reasoning = "",
                toolCalls = emptyList(),
                stopReason = StopReason.END_TURN
            )
        }
        val events = mutableListOf<AgentLoopEvent>()
        val loop = newLoop(provider, emptyList())

        val outcome = loop.run(
            initialMessages = listOf(userMessage("hi")),
            runController = AgentRunController(),
            onEvent = { events.add(it) }
        )

        assertTrue(events.any { it is AgentLoopEvent.DraftUpdated })
        assertTrue(events.any { it is AgentLoopEvent.DraftCleared })
        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
        val lastAssistant = outcome.messages.last { it.role == MessageRole.ASSISTANT }
        assertEquals("你好", lastAssistant.textContent)
    }

    @Test
    fun twoStepToolCallPairsToolResultsInSecondRequest() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(AgentToolCall(id = "call_echo", name = "echo", argumentsJson = """{"text":"hello"}"""))
        }
        provider.enqueue(textTurn("完成"))
        val echo = EchoTool()
        val loop = newLoop(provider, listOf(echo))

        val outcome = loop.run(
            initialMessages = listOf(userMessage("echo hello")),
            runController = AgentRunController()
        )

        assertEquals(1, echo.execCount)
        assertEquals(2, provider.requests.size)
        val secondMessages = provider.requests[1].messagesJson
        assertTrue(secondMessages.contains("\"role\":\"tool\""))
        assertTrue(secondMessages.contains("\"tool_call_id\":\"call_echo\""))
        assertTrue(secondMessages.contains("hello"))
        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
    }

    @Test
    fun approvalPauseThenResumeExecutesOnlyAfterApproval() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(AgentToolCall(id = "call_confirm", name = "confirm", argumentsJson = "{}"))
        }
        provider.enqueue(textTurn("已确认"))
        val confirm = ConfirmTool()
        val loop = newLoop(provider, listOf(confirm))

        val first = loop.run(
            initialMessages = listOf(userMessage("please confirm")),
            runController = AgentRunController()
        )
        assertEquals(AgentRunStatus.AWAITING_USER, first.status)
        assertEquals(0, confirm.execCount)
        assertEquals(1, provider.requests.size)

        val approvedMessages = first.messages.map { msg ->
            if (msg.role == MessageRole.ASSISTANT && msg.toolParts.isNotEmpty()) {
                var updated = msg
                msg.toolParts.forEach { part ->
                    updated = updated.withToolPartUpdated(
                        part.copy(approvalState = ApprovalState.APPROVED, state = ToolExecState.READY)
                    )
                }
                updated
            } else {
                msg
            }
        }

        val second = loop.run(
            initialMessages = approvedMessages,
            runController = AgentRunController()
        )
        assertEquals(1, confirm.execCount)
        assertEquals(2, provider.requests.size)
        assertEquals(AgentRunStatus.COMPLETED, second.status)
        val lastAssistant = second.messages.last { it.role == MessageRole.ASSISTANT }
        assertEquals("已确认", lastAssistant.textContent)
    }

    @Test
    fun mixedBatchDoesNotReRunAlreadyExecutedToolsOnResume() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(
                AgentToolCall(id = "call_echo", name = "echo", argumentsJson = """{"text":"x"}"""),
                AgentToolCall(id = "call_confirm", name = "confirm", argumentsJson = "{}")
            )
        }
        provider.enqueue(textTurn("全部完成"))
        val echo = EchoTool()
        val confirm = ConfirmTool()
        val loop = newLoop(provider, listOf(echo, confirm))

        val first = loop.run(
            initialMessages = listOf(userMessage("mixed")),
            runController = AgentRunController()
        )
        assertEquals(AgentRunStatus.AWAITING_USER, first.status)
        assertEquals(1, echo.execCount)
        assertEquals(0, confirm.execCount)

        val approvedMessages = first.messages.map { msg ->
            if (msg.role == MessageRole.ASSISTANT && msg.toolParts.isNotEmpty()) {
                var updated = msg
                msg.toolParts.forEach { part ->
                    if (part.approvalState == ApprovalState.PENDING) {
                        updated = updated.withToolPartUpdated(
                            part.copy(approvalState = ApprovalState.APPROVED, state = ToolExecState.READY)
                        )
                    }
                }
                updated
            } else {
                msg
            }
        }

        val second = loop.run(
            initialMessages = approvedMessages,
            runController = AgentRunController()
        )
        assertEquals(1, echo.execCount)
        assertEquals(1, confirm.execCount)
        assertEquals(AgentRunStatus.COMPLETED, second.status)
    }

    @Test
    fun deniedToolProducesUserDeniedResultWithoutExecuting() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(AgentToolCall(id = "call_confirm", name = "confirm", argumentsJson = "{}"))
        }
        provider.enqueue(textTurn("好的，改为 WebP"))
        val confirm = ConfirmTool()
        val loop = newLoop(provider, listOf(confirm))

        val first = loop.run(
            initialMessages = listOf(userMessage("convert")),
            runController = AgentRunController()
        )
        assertEquals(AgentRunStatus.AWAITING_USER, first.status)

        val deniedMessages = first.messages.map { msg ->
            if (msg.role == MessageRole.ASSISTANT && msg.toolParts.isNotEmpty()) {
                var updated = msg
                msg.toolParts.forEach { part ->
                    updated = updated.withToolPartUpdated(
                        part.copy(approvalState = ApprovalState.DENIED, summary = "改成输出 WebP")
                    )
                }
                updated
            } else {
                msg
            }
        }

        val second = loop.run(
            initialMessages = deniedMessages,
            runController = AgentRunController()
        )
        assertEquals(0, confirm.execCount)
        assertEquals(2, provider.requests.size)
        val secondMessages = provider.requests[1].messagesJson
        assertTrue(secondMessages.contains("USER_DENIED"))
        assertTrue(secondMessages.contains("WebP"))
        assertEquals(AgentRunStatus.COMPLETED, second.status)
    }

    @Test
    fun askUserAnswerResumesWithAnswerPayload() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(AgentToolCall(id = "call_ask", name = "ask_user", argumentsJson = """{"question":"格式?"}"""))
        }
        provider.enqueue(textTurn("已按 zip 处理"))
        val askUser = AskUserTool()
        val loop = newLoop(provider, listOf(askUser))

        val first = loop.run(
            initialMessages = listOf(userMessage("ask me")),
            runController = AgentRunController()
        )
        assertEquals(AgentRunStatus.AWAITING_USER, first.status)

        val answeredMessages = first.messages.map { msg ->
            if (msg.role == MessageRole.ASSISTANT && msg.toolParts.isNotEmpty()) {
                var updated = msg
                msg.toolParts.forEach { part ->
                    updated = updated.withToolPartUpdated(
                        part.copy(approvalState = ApprovalState.ANSWERED, summary = "zip")
                    )
                }
                updated
            } else {
                msg
            }
        }

        val second = loop.run(
            initialMessages = answeredMessages,
            runController = AgentRunController()
        )
        assertEquals(0, askUser.execCount)
        assertEquals(2, provider.requests.size)
        val secondMessages = provider.requests[1].messagesJson
        assertTrue(secondMessages.contains("answer"))
        assertTrue(secondMessages.contains("zip"))
        assertEquals(AgentRunStatus.COMPLETED, second.status)
    }

    @Test
    fun maxTokensTruncatedToolCallIsNotExecuted() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(
                AgentToolCall(id = "call_trunc", name = "echo", argumentsJson = """{"a":"""),
                stopReason = StopReason.MAX_TOKENS
            )
        }
        provider.enqueue(textTurn("总结"))
        val echo = EchoTool()
        val loop = newLoop(provider, listOf(echo))

        val outcome = loop.run(
            initialMessages = listOf(userMessage("do it")),
            runController = AgentRunController()
        )

        assertEquals(0, echo.execCount)
        val assistantWithTool = outcome.messages.first { it.role == MessageRole.ASSISTANT && it.toolParts.isNotEmpty() }
        val toolPart = assistantWithTool.toolParts.single()
        assertNotNull(toolPart.outputJson)
        assertTrue(toolPart.outputJson!!.contains("TRUNCATED_TOOL_CALL"))
        assertEquals(2, provider.requests.size)
        val secondMessages = provider.requests[1].messagesJson
        assertTrue(secondMessages.contains("\"role\":\"tool\""))
        assertTrue(secondMessages.contains("TRUNCATED_TOOL_CALL"))
        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
    }

    @Test
    fun repeatedIdenticalToolBatchesTriggerWrapUpWithoutHardCrash() = runBlocking {
        val provider = ScriptedProvider()
        repeat(5) {
            provider.enqueue {
                toolCallTurn(AgentToolCall(id = "call_same", name = "echo", argumentsJson = """{"text":"same"}"""))
            }
        }
        provider.enqueue(textTurn("总结完成"))
        val echo = EchoTool()
        val loop = newLoop(
            provider = provider,
            tools = listOf(echo),
            config = AgentLoopConfig(maxSteps = 10, repeatWarnAt = 2, repeatBreakAt = 3)
        )

        val outcome = loop.run(
            initialMessages = listOf(userMessage("repeat")),
            runController = AgentRunController()
        )

        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
        val allToolParts = outcome.messages.flatMap { it.toolParts }
        assertTrue(allToolParts.isNotEmpty())
        assertTrue(allToolParts.all { it.isSettled })
    }

    @Test
    fun steeringInboxIsInjectedAtTurnBoundary() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(AgentToolCall(id = "call_echo", name = "echo", argumentsJson = """{"text":"hello"}"""))
        }
        provider.enqueue(textTurn("已完成"))
        val inbox = mutableListOf<String>()
        val echo = EchoTool(onExecute = { inbox.add("顺便转成 192k") })
        val loop = newLoop(
            provider = provider,
            tools = listOf(echo),
            pendingInbox = {
                val items = inbox.toList()
                inbox.clear()
                items
            }
        )

        val outcome = loop.run(
            initialMessages = listOf(userMessage("convert")),
            runController = AgentRunController()
        )

        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
        assertEquals(2, provider.requests.size)
        assertTrue(provider.requests[1].messagesJson.contains("顺便转成 192k"))
    }

    @Test
    fun cancellationMidBatchLeavesSettledToolParts() = runBlocking {
        val provider = ScriptedProvider()
        provider.enqueue {
            toolCallTurn(
                AgentToolCall(id = "call_echo", name = "echo", argumentsJson = """{"text":"first"}"""),
                AgentToolCall(id = "call_cancel", name = "cancel_me", argumentsJson = "{}")
            )
        }
        val echo = EchoTool()
        val cancelling = CancellingTool()
        val controller = AgentRunController()
        cancelling.controller = controller
        val loop = newLoop(provider, listOf(echo, cancelling))

        val outcome = loop.run(
            initialMessages = listOf(userMessage("cancel")),
            runController = controller
        )

        assertEquals(AgentRunStatus.CANCELLED, outcome.status)
        val lastAssistant = outcome.messages.last { it.role == MessageRole.ASSISTANT }
        assertTrue(lastAssistant.toolParts.isNotEmpty())
        assertTrue(lastAssistant.toolParts.all { it.isSettled })
    }

    @Test
    fun recoverInterruptedMarksOnlyRunningParts() {
        val running = ChatPart.Tool(
            toolCallId = "call_running",
            toolName = "echo",
            argumentsJson = "{}",
            approvalState = ApprovalState.AUTO,
            state = ToolExecState.RUNNING
        )
        val awaiting = ChatPart.Tool(
            toolCallId = "call_awaiting",
            toolName = "ask_user",
            argumentsJson = "{}",
            approvalState = ApprovalState.PENDING,
            state = ToolExecState.AWAITING_APPROVAL
        )
        val message = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(running, awaiting)
        )

        val (updatedMessages, changed) = AgentLoop.recoverInterruptedToolParts(listOf(message))

        assertTrue(changed)
        val parts = updatedMessages.single().toolParts
        val updatedRunning = parts[0]
        val untouchedAwaiting = parts[1]
        assertNotNull(updatedRunning.outputJson)
        assertTrue(updatedRunning.outputJson!!.contains("TOOL_INTERRUPTED"))
        assertEquals(ToolExecState.ERROR, updatedRunning.state)
        assertEquals("上次运行中断，状态未知", updatedRunning.summary)
        assertFalse(untouchedAwaiting.isSettled)
        assertEquals(ApprovalState.PENDING, untouchedAwaiting.approvalState)
        assertEquals(ToolExecState.AWAITING_APPROVAL, untouchedAwaiting.state)
    }

    @Test
    fun trimContextNeverBreaksToolPairingAndKeepsRecent() {
        val messages = mutableListOf<ChatMessage>()
        for (i in 0 until 29) {
            if (i % 2 == 0) {
                messages.add(userMessage("user-$i " + "x".repeat(500)))
            } else {
                messages.add(
                    ChatMessage(
                        role = MessageRole.ASSISTANT,
                        parts = listOf(
                            ChatPart.Tool(
                                toolCallId = "call_$i",
                                toolName = "echo",
                                argumentsJson = "{}",
                                approvalState = ApprovalState.AUTO,
                                state = ToolExecState.FINISHED,
                                outputJson = """{"ok":true,"data":"${"y".repeat(500)}"}""",
                                summary = "s$i"
                            )
                        )
                    )
                )
            }
        }
        messages.add(
            ChatMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(ChatPart.Text("final answer"))
            )
        )

        val trimmed = AgentLoop.trimContext(messages, 2000)

        assertTrue(trimmed.size < messages.size)
        assertTrue(trimmed.all { msg ->
            msg.role != MessageRole.ASSISTANT || msg.toolParts.isEmpty() || msg.isToolBatchSettled()
        })
        assertEquals("final answer", trimmed.last().textContent)
        assertTrue(trimmed.any { it.role == MessageRole.USER && !it.isInternal })
    }
}
