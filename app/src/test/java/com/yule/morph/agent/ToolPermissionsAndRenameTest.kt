package com.yule.morph.agent

import com.yule.morph.agent.core.AgentLoop
import com.yule.morph.agent.core.AgentLoopConfig
import com.yule.morph.agent.core.AgentModelConfig
import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.AgentRunStatus
import com.yule.morph.agent.core.AgentSystemPrompt
import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolCall
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ApprovalState
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.isToolBatchSettled
import com.yule.morph.agent.core.RenameFileResult
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.core.StopReason
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.agent.core.ToolPermissionMode
import com.yule.morph.agent.provider.AgentModelRetry
import com.yule.morph.agent.provider.LlmAssistantTurn
import com.yule.morph.agent.provider.LlmChatRequest
import com.yule.morph.agent.provider.LlmProvider
import com.yule.morph.agent.provider.OpenAiRequestBuilder
import com.yule.morph.agent.provider.ProviderEvent
import com.yule.morph.agent.tools.RenameDeliveredFileTool
import com.yule.morph.agent.tools.applyDeliveryRenames
import com.yule.morph.agent.tools.findLatestDelivery
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPermissionsAndRenameTest {
    private val json = Json { ignoreUnknownKeys = true }

    private class ScriptedProvider : LlmProvider {
        val requests = mutableListOf<LlmChatRequest>()
        private val turns = ArrayDeque<LlmAssistantTurn>()

        fun enqueue(t: LlmAssistantTurn) { turns.addLast(t) }

        override suspend fun completeStream(
            request: LlmChatRequest,
            runController: AgentRunController,
            onEvent: suspend (ProviderEvent) -> Unit
        ): LlmAssistantTurn {
            requests.add(request)
            return turns.removeFirst()
        }
    }

    private open class FakeEnv : AgentToolEnv {
        override fun sessionFiles(): List<SessionFileEntry> = emptyList()
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult =
            EnvSubmitResult("""{"ok":true}""", humanSummary, emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult("""{"ok":true}""", "done")
    }

    private class DummyTool(
        override val name: String = "guarded_tool",
        private val builtInApproval: Boolean = false,
        override val alwaysRequiresUserInteraction: Boolean = false
    ) : AgentTool {
        var execCount = 0
        override val description: String = "dummy"
        override fun parametersSchema(): JsonObject = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {})
        }
        override fun needsApproval(arguments: JsonObject): Boolean = builtInApproval
        override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
            execCount++
            return ToolOutput("""{"ok":true}""", "executed")
        }
    }

    private fun toolTurn(name: String) = LlmAssistantTurn(
        text = "", reasoning = "",
        toolCalls = listOf(AgentToolCall("call_1", name, "{}")),
        stopReason = StopReason.TOOL_USE
    )

    private fun finalTurn() = LlmAssistantTurn("好的", "", emptyList(), StopReason.END_TURN)

    @Test
    fun allowBypassesBuiltInApprovalAndRunsImmediately() = runBlocking {
        val provider = ScriptedProvider().apply { enqueue(toolTurn("guarded_tool")); enqueue(finalTurn()) }
        val tool = DummyTool(builtInApproval = true)
        val loop = AgentLoop(
            provider = provider, tools = listOf(tool), env = FakeEnv(),
            modelConfig = AgentModelConfig("https://a.b/v1", "k", "m"),
            config = AgentLoopConfig(maxSteps = 5),
            retry = AgentModelRetry(maxRetries = 0),
            toolPermissionProvider = { ToolPermissionMode.ALLOW }
        )
        val outcome = loop.run(listOf(ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("hi")))), AgentRunController())
        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
        assertEquals(1, tool.execCount)
        assertTrue(outcome.messages.flatMap { it.toolParts }.all { it.approvalState == ApprovalState.AUTO })
    }

    @Test
    fun askPausesForApprovalEvenIfToolDefaultIsAllow() = runBlocking {
        val provider = ScriptedProvider().apply { enqueue(toolTurn("guarded_tool")) }
        val tool = DummyTool(builtInApproval = false)
        val loop = AgentLoop(
            provider = provider, tools = listOf(tool), env = FakeEnv(),
            modelConfig = AgentModelConfig("https://a.b/v1", "k", "m"),
            retry = AgentModelRetry(maxRetries = 0),
            toolPermissionProvider = { ToolPermissionMode.ASK }
        )
        val outcome = loop.run(listOf(ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("hi")))), AgentRunController())
        assertEquals(AgentRunStatus.AWAITING_USER, outcome.status)
        assertEquals(0, tool.execCount)
        assertEquals(ApprovalState.PENDING, outcome.messages.last().toolParts.first().approvalState)
    }

    @Test
    fun denyHidesToolFromSchemaAndReturnsPolicyErrorWithoutPrompting() = runBlocking {
        val provider = ScriptedProvider().apply { enqueue(toolTurn("guarded_tool")); enqueue(finalTurn()) }
        val tool = DummyTool()
        val loop = AgentLoop(
            provider = provider, tools = listOf(tool), env = FakeEnv(),
            modelConfig = AgentModelConfig("https://a.b/v1", "k", "m", reasoningEffort = "high"),
            retry = AgentModelRetry(maxRetries = 0),
            toolPermissionProvider = { ToolPermissionMode.DENY }
        )
        val outcome = loop.run(listOf(ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("hi")))), AgentRunController())
        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
        assertEquals(0, tool.execCount)
        assertTrue(provider.requests.none { req -> req.tools.any { it.name == "guarded_tool" } })
        assertTrue(provider.requests.isNotEmpty())
        assertEquals("high", provider.requests.first().reasoningEffort)
        val tp = outcome.messages.flatMap { it.toolParts }.first()
        val root = json.parseToJsonElement(tp.outputJson!!).jsonObject
        assertEquals(false, root["ok"]?.jsonPrimitive?.booleanOrNull)
        assertEquals("TOOL_PERMISSION_DENIED", root["code"]?.jsonPrimitive?.content)
        // Pairing closure intact for OpenAI projection.
        assertTrue(outcome.messages.lastOrNull { it.toolParts.isNotEmpty() }!!.isToolBatchSettled())
    }

    @Test
    fun openAiRequestBuilderEmitsReasoningAndMaxTokensCorrectly() {
        val base = LlmChatRequest("https://a.b/v1", "k", "deepseek-chat", "", "[]", emptyList())
        val withParams = base.copy(maxTokens = 8192, reasoningEffort = "medium")
        val body = json.parseToJsonElement(OpenAiRequestBuilder.buildChatCompletionsBody(withParams)).jsonObject
        assertEquals(8192, body["max_tokens"]?.jsonPrimitive?.content?.toInt())
        assertEquals("medium", body["reasoning_effort"]?.jsonPrimitive?.content)

        val gpt5 = OpenAiRequestBuilder.buildChatCompletionsBody(base.copy(model = "openai/gpt-5.2", maxTokens = 4096))
        val gptBody = json.parseToJsonElement(gpt5).jsonObject
        assertEquals(4096, gptBody["max_completion_tokens"]?.jsonPrimitive?.content?.toInt())
        assertFalse("max_tokens" in gptBody)
        assertFalse("reasoning_effort" in gptBody)
    }

    @Test
    fun customPromptPrependedBeforeIdentity() {
        val prompt = AgentSystemPrompt.build(emptyList(), "永远用诗句回答")
        assertTrue(prompt.startsWith("【用户自定义指令"))
        assertTrue(prompt.indexOf("永远用诗句回答") < prompt.indexOf("你叫 Morph Agent"))
    }

    @Test
    fun renameToolUpdatesDeliveryShelfItems() = runBlocking {
        val env = object : FakeEnv() {
            override suspend fun renameDeliveredFile(ref: String, newName: String): RenameFileResult = RenameFileResult(
                ok = true, oldName = "old.png", newName = "封面.png",
                oldUri = "content://media/old", newUri = "content://media/old", taskId = "t1", sizeBytes = 123L
            )
        }
        val tool = RenameDeliveredFileTool()
        val out = tool.execute(buildJsonObject { put("ref", "t1"); put("newName", "封面") }, env)
        assertEquals(true, json.parseToJsonElement(out.payloadJson).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull)

        val deliverPart = ChatPart.Tool(
            toolCallId = "d1", toolName = "deliver_files", argumentsJson = "{}",
            state = com.yule.morph.agent.core.ToolExecState.FINISHED,
            outputJson = """{"ok":true,"note":"n","deliveries":[{"kind":"task","taskId":"t1","name":"old","format":"PNG","path":"Pictures/Morph/old.png","sizeBytes":100,"uri":"content://media/old"}]}"""
        )
        val renamePart = ChatPart.Tool(
            toolCallId = "r1", toolName = "rename_delivered_file", argumentsJson = "{}",
            state = com.yule.morph.agent.core.ToolExecState.FINISHED,
            outputJson = out.payloadJson
        )
        val msgs = listOf(
            ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("转图"))),
            ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(deliverPart, renamePart))
        )
        val updated = applyDeliveryRenames(msgs)
        val delivery = findLatestDelivery(updated)
        assertNotNull(delivery)
        assertEquals("封面.png", delivery!!.items.first().name)
        assertEquals("Pictures/Morph/封面.png", delivery.items.first().path)
        assertEquals("old", findLatestDelivery(msgs)!!.items.first().name)
    }
}
