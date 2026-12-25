package com.yule.morph.agent

import com.yule.morph.agent.core.AgentLoop
import com.yule.morph.agent.core.AgentModelConfig
import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.AgentRunStatus
import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolCall
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.StopReason
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.agent.provider.AgentModelRetry
import com.yule.morph.agent.provider.LlmAssistantTurn
import com.yule.morph.agent.provider.LlmChatRequest
import com.yule.morph.agent.provider.LlmProvider
import com.yule.morph.agent.provider.ProviderEvent
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkToolGateTest {
    private class FakeOnlineTool : AgentTool {
        override val name: String = "exchange_rate"
        override val isNetworkTool: Boolean = true
        override val description: String = "online fx"
        var execCount = 0
        override fun parametersSchema(): JsonObject = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {})
        }
        override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
            execCount++
            return ToolOutput("""{"ok":true,"rate":"7.2"}""", "rate 7.2")
        }
    }

    private object NoopEnv : AgentToolEnv {
        override fun sessionFiles(): List<com.yule.morph.agent.core.SessionFileEntry> = emptyList()
        override suspend fun inspectFilesJson(fileIds: List<String>) = "{}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String) = EnvSubmitResult("{}", "", emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long) = EnvAwaitResult("{}", "")
    }

    @Test
    fun disablingNetworkToolsStillAllowsChatAndReturnsToolErrorForModelReminder() = runBlocking {
        val tool = FakeOnlineTool()
        var chatCalls = 0
        val provider = object : LlmProvider {
            override suspend fun completeStream(
                request: LlmChatRequest,
                runController: AgentRunController,
                onEvent: suspend (ProviderEvent) -> Unit
            ): LlmAssistantTurn {
                chatCalls++
                return if (chatCalls == 1) {
                    LlmAssistantTurn("", "", listOf(AgentToolCall("c1", "exchange_rate", "{}")), StopReason.TOOL_USE)
                } else {
                    LlmAssistantTurn("当前未开启联网工具，请在设置中关闭「禁用联网工具」后我再帮你查汇率。", "", emptyList(), StopReason.END_TURN)
                }
            }
        }

        val loop = AgentLoop(
            provider = provider,
            tools = listOf(tool),
            env = NoopEnv,
            modelConfig = AgentModelConfig("https://api.example.com/v1", "key", "test-model"),
            retry = AgentModelRetry(maxRetries = 0),
            networkToolDisabledProvider = { true }
        )
        val outcome = loop.run(
            listOf(ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("你好，顺便查下汇率")))),
            AgentRunController()
        )

        // Model chat completed normally (provider was reached for both model rounds), tool NOT executed.
        assertEquals(AgentRunStatus.COMPLETED, outcome.status)
        assertEquals(2, chatCalls)
        assertEquals(0, tool.execCount)
        val toolPart = outcome.messages.flatMap { it.toolParts }.first()
        assertEquals("NETWORK_DISABLED", Json.parseToJsonElement(toolPart.outputJson!!).jsonObject["code"]?.jsonPrimitive?.content)
        assertTrue(outcome.messages.last().textContent.contains("未开启联网工具"))
    }
}
