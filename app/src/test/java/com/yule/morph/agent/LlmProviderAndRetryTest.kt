package com.yule.morph.agent

import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.StopReason
import com.yule.morph.agent.core.TokenUsage
import com.yule.morph.agent.core.ToolSpec
import com.yule.morph.agent.provider.AgentModelRetry
import com.yule.morph.agent.provider.HttpTextStream
import com.yule.morph.agent.provider.HttpTransport
import com.yule.morph.agent.provider.LlmAssistantTurn
import com.yule.morph.agent.provider.LlmChatRequest
import com.yule.morph.agent.provider.OpenAiCompatibleProvider
import com.yule.morph.agent.provider.OpenAiRequestBuilder
import com.yule.morph.agent.provider.ProviderErrorClassifier
import com.yule.morph.agent.provider.ProviderEvent
import com.yule.morph.agent.provider.ProviderException
import com.yule.morph.agent.provider.ProviderUrls
import com.yule.morph.agent.provider.SseEventParser
import com.yule.morph.agent.provider.SseFrame
import java.util.concurrent.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeStream(private val chunks: List<String>) : HttpTextStream {
    var closed = false
    var readCalls = 0
    private var index = 0

    override suspend fun readChunk(): String? {
        readCalls++
        return if (index < chunks.size) chunks[index++] else null
    }

    override fun close() {
        closed = true
    }
}

private class FakeTransport(
    private val handler: (String) -> List<String>
) : HttpTransport {
    var lastUrl: String? = null
    var lastHeaders: Map<String, String>? = null
    var lastBody: String? = null
    var lastStream: FakeStream? = null

    override suspend fun openPost(
        url: String,
        headers: Map<String, String>,
        body: String,
        runController: AgentRunController,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpTextStream {
        lastUrl = url
        lastHeaders = headers
        lastBody = body
        val stream = FakeStream(handler(body))
        lastStream = stream
        return stream
    }
}

private fun chatRequest(
    messagesJson: String = """[{"role":"user","content":"hi"}]""",
    tools: List<ToolSpec> = emptyList(),
    systemPrompt: String = ""
) = LlmChatRequest(
    baseUrl = "https://api.example.com/v1",
    apiKey = "sk-test",
    model = "test-model",
    systemPrompt = systemPrompt,
    messagesJson = messagesJson,
    tools = tools
)

private fun okTurn(text: String = "ok") =
    LlmAssistantTurn(text = text, reasoning = "", toolCalls = emptyList(), stopReason = StopReason.END_TURN)

private fun sseData(json: String): String = "data: $json\n\n"

class LlmProviderAndRetryTest {

    @Test
    fun sseParserHandlesSplitLinesCrlfAndMultiDataLines() {
        val parser = SseEventParser()
        val frames = mutableListOf<SseFrame>()
        frames += parser.feed(": keepalive\r\n\r\nevent: delta\r\nda")
        frames += parser.feed("ta: hel")
        frames += parser.feed("lo\r\ndata:  world\r\n\r\ndata: tail")
        frames += parser.finish()

        assertEquals(2, frames.size)
        assertEquals(SseFrame("delta", "hello\n world"), frames[0])
        assertEquals(SseFrame("message", "tail"), frames[1])
    }

    @Test
    fun doneStopsReadingAndIgnoresTrailingChunks() = runBlocking {
        val transport = FakeTransport { _ ->
            listOf(
                sseData("""{"choices":[{"delta":{"content":"hi"}}]}"""),
                "data: [DONE]\n\n",
                sseData("""{"choices":[{"delta":{"content":"BAD"}}]}""")
            )
        }
        val provider = OpenAiCompatibleProvider(transport)
        val events = mutableListOf<ProviderEvent>()
        val turn = provider.completeStream(chatRequest(), AgentRunController()) { events.add(it) }

        assertEquals("hi", turn.text)
        assertFalse(turn.text.contains("BAD"))
        assertEquals(2, transport.lastStream?.readCalls ?: -1)
        assertTrue(transport.lastStream?.closed == true)
    }

    @Test
    fun toolCallsAreMergedAcrossShardsByIndex() = runBlocking {
        val transport = FakeTransport { _ ->
            listOf(
                sseData("""{"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_b","function":{"name":"beta","arguments":"{\"x\":"}}]}}]}"""),
                sseData("""{"choices":[{"delta":{"tool_calls":[{"index":1,"function":{"arguments":"1}"}}]}}]}"""),
                sseData("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_a","function":{"name":"alpha","arguments":"{\"y\":"}}]}}]}"""),
                sseData("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"2}"}}]}}]}"""),
                sseData("""{"choices":[{"delta":{"tool_calls":[{"index":2,"function":{"name":"gamma"}}]}}]}"""),
                sseData("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}"""),
                "data: [DONE]\n\n"
            )
        }
        val provider = OpenAiCompatibleProvider(transport)
        val turn = provider.completeStream(chatRequest(), AgentRunController()) {}

        assertEquals(StopReason.TOOL_USE, turn.stopReason)
        assertEquals(3, turn.toolCalls.size)
        assertEquals(listOf("alpha", "beta", "gamma"), turn.toolCalls.map { it.name })
        assertEquals("call_a", turn.toolCalls[0].id)
        assertEquals("call_b", turn.toolCalls[1].id)
        assertTrue(turn.toolCalls[2].id.isNotBlank())
        assertEquals("""{"y":2}""", turn.toolCalls[0].argumentsJson)
        assertEquals("""{"x":1}""", turn.toolCalls[1].argumentsJson)
        assertEquals("{}", turn.toolCalls[2].argumentsJson)
    }

    @Test
    fun reasoningContentTextDeltasAndUsageAreEmitted() = runBlocking {
        val transport = FakeTransport { _ ->
            listOf(
                sseData("""{"choices":[{"delta":{"reasoning_content":"think ","content":"Hel"}}]}"""),
                sseData("""{"choices":[{"delta":{"reasoning_content":"more","content":"lo"}}]}"""),
                sseData("""{"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}"""),
                sseData("""{"choices":[{"delta":{},"finish_reason":"stop"}]}"""),
                "data: [DONE]\n\n"
            )
        }
        val provider = OpenAiCompatibleProvider(transport)
        val events = mutableListOf<ProviderEvent>()
        val turn = provider.completeStream(chatRequest(), AgentRunController()) { events.add(it) }

        assertEquals("Hello", turn.text)
        assertEquals("think more", turn.reasoning)
        assertEquals(StopReason.END_TURN, turn.stopReason)
        assertEquals(TokenUsage(10, 5, 15), turn.usage)
        assertEquals(
            listOf("think ", "more"),
            events.filterIsInstance<ProviderEvent.ReasoningDelta>().map { it.text }
        )
        assertEquals(
            listOf("Hel", "lo"),
            events.filterIsInstance<ProviderEvent.TextDelta>().map { it.text }
        )
        assertEquals(
            listOf(TokenUsage(10, 5, 15)),
            events.filterIsInstance<ProviderEvent.Usage>().map { it.usage }
        )
    }

    @Test
    fun lengthFinishReasonWinsOverToolCalls() = runBlocking {
        val transport = FakeTransport { _ ->
            listOf(
                sseData("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"foo","arguments":"{}"}}]}}]}"""),
                sseData("""{"choices":[{"delta":{},"finish_reason":"length"}]}"""),
                "data: [DONE]\n\n"
            )
        }
        val provider = OpenAiCompatibleProvider(transport)
        val turn = provider.completeStream(chatRequest(), AgentRunController()) {}

        assertEquals(StopReason.MAX_TOKENS, turn.stopReason)
        assertEquals(1, turn.toolCalls.size)
    }

    @Test
    fun heartbeatsAndMissingDoneAreTolerated() = runBlocking {
        val transport = FakeTransport { _ ->
            listOf(
                ": ping\n\n",
                "data: not-json\n\n",
                sseData("""{"choices":[{"delta":{"content":"ok"}}]}""")
            )
        }
        val provider = OpenAiCompatibleProvider(transport)
        val turn = provider.completeStream(chatRequest(), AgentRunController()) {}

        assertEquals("ok", turn.text)
        assertEquals(StopReason.END_TURN, turn.stopReason)
        assertTrue(transport.lastStream?.closed == true)
    }

    @Test
    fun urlNormalizationAndValidation() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            ProviderUrls.normalizeChatCompletionsUrl("https://api.deepseek.com/v1/")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            ProviderUrls.normalizeChatCompletionsUrl("https://api.deepseek.com/v1/chat/completions")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            ProviderUrls.normalizeChatCompletionsUrl(" https://api.openai.com/v1 ")
        )
        assertEquals(
            "https://api.example.com/chat/completions",
            ProviderUrls.normalizeChatCompletionsUrl("https://api.example.com")
        )

        assertNotNull(ProviderUrls.validateByokUrl("http://api.example.com/v1"))
        assertNull(ProviderUrls.validateByokUrl("https://api.example.com/v1"))
        assertNotNull(ProviderUrls.validateByokUrl("  "))
    }

    @Test
    fun errorClassifierMapsStatusAndRetryAfter() {
        val unauthorized = ProviderErrorClassifier.fromHttpError(
            401,
            """{"error":{"message":"invalid key"}}"""
        )
        assertEquals("HTTP_401", unauthorized.code)
        assertFalse(unauthorized.retryable)
        assertTrue(unauthorized.message.contains("401"))
        assertTrue(unauthorized.message.contains("invalid key"))

        val rateLimited = ProviderErrorClassifier.fromHttpError(
            429,
            """{"error":{"message":"too many requests"}}""",
            retryAfterHeader = "3"
        )
        assertTrue(rateLimited.retryable)
        assertEquals(3000L, rateLimited.retryAfterMs)
        assertEquals("HTTP_429", rateLimited.code)

        val unavailable = ProviderErrorClassifier.fromHttpError(503, """{"message":"busy"}""")
        assertTrue(unavailable.retryable)

        val badRequest = ProviderErrorClassifier.fromHttpError(400, """{"message":"tools unsupported"}""")
        assertFalse(badRequest.retryable)
        assertTrue(badRequest.message.contains("tools"))
    }

    @Test
    fun retrySucceedsAfterRetryableFailures() = runBlocking {
        val controller = AgentRunController()
        var calls = 0
        val retries = mutableListOf<ProviderEvent.Retrying>()
        val retry = AgentModelRetry(maxRetries = 3, sleep = {})

        val turn = retry.execute(controller, onRetry = { retries.add(it) }) {
            calls++
            if (calls < 3) {
                throw ProviderException(
                    code = "HTTP_429",
                    message = "rate limited",
                    httpCode = 429,
                    retryable = true,
                    retryAfterMs = 1L
                )
            }
            okTurn("done")
        }

        assertEquals(3, calls)
        assertEquals("done", turn.text)
        assertEquals(listOf(1, 2), retries.map { it.attempt })
        assertTrue(retries.all { it.maxRetries == 3 })
    }

    @Test
    fun retryDoesNotRetryNonRetryableError() = runBlocking {
        val controller = AgentRunController()
        var calls = 0
        val retries = mutableListOf<ProviderEvent.Retrying>()
        val retry = AgentModelRetry(maxRetries = 3, sleep = {})

        var thrown: ProviderException? = null
        try {
            retry.execute(controller, onRetry = { retries.add(it) }) {
                calls++
                throw ProviderException(
                    code = "HTTP_400",
                    message = "bad request",
                    httpCode = 400,
                    retryable = false
                )
            }
        } catch (e: ProviderException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertEquals(1, calls)
        assertTrue(retries.isEmpty())
    }

    @Test
    fun retryStopsAtMaxRetries() = runBlocking {
        val controller = AgentRunController()
        var calls = 0
        val retries = mutableListOf<ProviderEvent.Retrying>()
        val retry = AgentModelRetry(maxRetries = 2, sleep = {})

        var thrown: ProviderException? = null
        try {
            retry.execute(controller, onRetry = { retries.add(it) }) {
                calls++
                throw ProviderException(
                    code = "HTTP_503",
                    message = "unavailable",
                    httpCode = 503,
                    retryable = true
                )
            }
        } catch (e: ProviderException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertEquals(3, calls)
        assertEquals(listOf(1, 2), retries.map { it.attempt })
    }

    @Test
    fun retryNeverRetriesCancellation() = runBlocking {
        val controller = AgentRunController()
        var calls = 0
        val retries = mutableListOf<ProviderEvent.Retrying>()
        val retry = AgentModelRetry(maxRetries = 4, sleep = {})

        var cancelled = false
        try {
            retry.execute(controller, onRetry = { retries.add(it) }) {
                calls++
                throw CancellationException("cancelled")
            }
        } catch (e: CancellationException) {
            cancelled = true
        }

        assertTrue(cancelled)
        assertEquals(1, calls)
        assertTrue(retries.isEmpty())
    }

    @Test
    fun requestBuilderIncludesSystemAndToolsWithoutUnsupportedFields() {
        val body = OpenAiRequestBuilder.buildChatCompletionsBody(
            chatRequest(
                systemPrompt = "You are helpful",
                tools = listOf(
                    ToolSpec(
                        name = "calc",
                        description = "calculator",
                        parameters = """{"type":"object","properties":{"x":{"type":"number"}}}"""
                    )
                )
            ),
            stream = true
        )
        val obj = Json.parseToJsonElement(body).jsonObject
        val messages = obj["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("You are helpful", messages[0].jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject["role"]!!.jsonPrimitive.content)

        val tools = obj["tools"]!!.jsonArray
        assertEquals(1, tools.size)
        val function = tools[0].jsonObject["function"]!!.jsonObject
        assertEquals("calc", function["name"]!!.jsonPrimitive.content)
        assertEquals("calculator", function["description"]!!.jsonPrimitive.content)
        val params = function["parameters"]!!.jsonObject
        assertEquals("object", params["type"]!!.jsonPrimitive.content)
        assertTrue(params.containsKey("properties"))
        assertEquals(true, obj["stream"]!!.jsonPrimitive.booleanOrNull)
        assertFalse(body.contains("\"strict\""))
        assertFalse(body.contains("\"parallel_tool_calls\""))
        assertFalse(body.contains("\"response_format\""))
        assertFalse(body.contains("\"temperature\""))
        assertFalse(body.contains("\"max_tokens\""))
    }

    @Test
    fun requestBuilderFallsBackForInvalidJson() {
        val body = OpenAiRequestBuilder.buildChatCompletionsBody(
            LlmChatRequest(
                baseUrl = "https://api.example.com/v1",
                apiKey = "sk-test",
                model = "m",
                systemPrompt = "",
                messagesJson = "not-json",
                tools = listOf(ToolSpec("t", "d", "not-json")),
                maxTokens = 32
            ),
            stream = false
        )
        val obj = Json.parseToJsonElement(body).jsonObject
        assertEquals(0, obj["messages"]!!.jsonArray.size)
        val params = obj["tools"]!!.jsonArray[0].jsonObject["function"]!!.jsonObject["parameters"]!!.jsonObject
        assertEquals("object", params["type"]!!.jsonPrimitive.content)
        assertEquals(0, params["properties"]!!.jsonObject.size)
        assertEquals(32, obj["max_tokens"]!!.jsonPrimitive.content.toInt())
        assertEquals(false, obj["stream"]!!.jsonPrimitive.booleanOrNull)
    }

    @Test
    fun testConnectionHandlesNonStreamingJsonResponse() = runBlocking {
        val transport = FakeTransport { body ->
            if (body.contains("\"stream\":true")) {
                listOf(
                    sseData("""{"choices":[{"delta":{"content":"hi"}}]}"""),
                    "data: [DONE]\n\n"
                )
            } else {
                listOf("""{"choices":[{"message":{"content":"OK"}}]}""")
            }
        }
        val provider = OpenAiCompatibleProvider(transport)

        val result = provider.testConnection(
            baseUrl = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "test-model"
        )

        assertTrue(result.ok)
        assertTrue(result.message.contains("连接成功"))
        assertTrue(result.latencyMs >= 0L)
        val sentBody = transport.lastBody
        assertNotNull(sentBody)
        val body = sentBody!!
        assertTrue(body.contains("\"stream\":false"))
        assertTrue(body.contains("\"max_tokens\":16"))
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            transport.lastUrl
        )
    }

    @Test
    fun testConnectionRejectsBlankApiKeyWithoutRequest() = runBlocking {
        val transport = FakeTransport { listOf("""{"choices":[{"message":{"content":"OK"}}]}""") }
        val provider = OpenAiCompatibleProvider(transport)

        val result = provider.testConnection(
            baseUrl = "https://api.example.com/v1",
            apiKey = "   ",
            model = "test-model"
        )

        assertFalse(result.ok)
        assertEquals("请先填写 API Key", result.message)
        assertNull(transport.lastBody)
    }
}
