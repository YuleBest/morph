package com.yule.morph.agent.provider

import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.core.AgentToolCall
import com.yule.morph.agent.core.StopReason
import com.yule.morph.agent.core.TokenUsage
import com.yule.morph.agent.core.ToolSpec
import com.yule.morph.agent.core.newToolCallId
import java.util.TreeMap
import java.util.concurrent.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

object OpenAiRequestBuilder {
    private val json = Json { isLenient = true }

    fun buildChatCompletionsBody(request: LlmChatRequest, stream: Boolean = true): String {
        val messages = buildJsonArray {
            if (request.systemPrompt.isNotBlank()) {
                add(
                    buildJsonObject {
                        put("role", JsonPrimitive("system"))
                        put("content", JsonPrimitive(request.systemPrompt))
                    }
                )
            }
            val parsedMessages = runCatching {
                json.parseToJsonElement(request.messagesJson) as? JsonArray
            }.getOrNull()
            parsedMessages?.forEach { add(it) }
        }
        val root = buildJsonObject {
            put("model", JsonPrimitive(request.model))
            put("messages", messages)
            if (request.tools.isNotEmpty()) {
                put("tools", buildTools(request.tools))
            }
            put("stream", JsonPrimitive(stream))
            request.maxTokens?.takeIf { it > 0 }?.let { tokens ->
                put(maxTokensFieldName(request.model), JsonPrimitive(tokens))
            }
            val effort = request.reasoningEffort?.trim().orEmpty()
            if (effort.isNotEmpty() && effort != "default") {
                put("reasoning_effort", JsonPrimitive(effort))
            }
        }
        return json.encodeToString(JsonElement.serializer(), root)
    }

    /** OpenAI o-series / gpt-5 families expect max_completion_tokens; compatible gateways commonly use max_tokens. */
    fun maxTokensFieldName(model: String): String {
        val m = model.trim().lowercase().substringAfterLast('/')
        return if (m.startsWith("gpt-5") || m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4")) {
            "max_completion_tokens"
        } else {
            "max_tokens"
        }
    }

    private fun buildTools(tools: List<ToolSpec>): JsonArray = buildJsonArray {
        tools.forEach { spec ->
            add(
                buildJsonObject {
                    put("type", JsonPrimitive("function"))
                    put(
                        "function",
                        buildJsonObject {
                            put("name", JsonPrimitive(spec.name))
                            put("description", JsonPrimitive(spec.description))
                            put("parameters", parseParameters(spec.parameters))
                        }
                    )
                }
            )
        }
    }

    private fun parseParameters(raw: String): JsonObject {
        val parsed = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        return parsed ?: buildJsonObject {
            put("type", JsonPrimitive("object"))
            put("properties", buildJsonObject {})
        }
    }
}

private class ToolAcc {
    var id: String = ""
    val name = StringBuilder()
    val args = StringBuilder()
}

class OpenAiCompatibleProvider(private val transport: HttpTransport) : LlmProvider {
    private val json = Json { isLenient = true }

    override suspend fun completeStream(
        request: LlmChatRequest,
        runController: AgentRunController,
        onEvent: suspend (ProviderEvent) -> Unit
    ): LlmAssistantTurn {
        runController.throwIfCancelled()
        onEvent(ProviderEvent.RequestStarted)

        val url = ProviderUrls.normalizeChatCompletionsUrl(request.baseUrl)
        val headers = mapOf(
            "Authorization" to "Bearer ${request.apiKey}",
            "Content-Type" to "application/json",
            "Accept" to "text/event-stream"
        )
        val body = OpenAiRequestBuilder.buildChatCompletionsBody(request, stream = true)

        val stream = try {
            transport.openPost(
                url = url,
                headers = headers,
                body = body,
                runController = runController
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            runController.throwIfCancelled()
            throw ProviderErrorClassifier.fromIoError(e)
        }

        val unregister = runController.registerResource { stream.close() }
        val parser = SseEventParser()
        val textBuilder = StringBuilder()
        val reasoningBuilder = StringBuilder()
        val toolAccs = TreeMap<Int, ToolAcc>()
        var lastUsage: TokenUsage? = null
        var finishReason: StopReason? = null
        var doneReached = false

        suspend fun handleData(raw: String) {
            if (raw.isBlank()) return
            val obj = runCatching {
                json.parseToJsonElement(raw) as? JsonObject
            }.getOrNull() ?: return

            val errorEl = obj["error"]
            if (errorEl is JsonObject && errorEl.isNotEmpty()) {
                val msg = (errorEl["message"] as? JsonPrimitive)?.contentOrNull
                    ?: (errorEl["code"] as? JsonPrimitive)?.contentOrNull
                    ?: errorEl.toString().take(300)
                throw ProviderException(
                    code = "PROVIDER_ERROR",
                    message = "模型接口返回错误：$msg",
                    retryable = false
                )
            }

            val usageEl = obj["usage"] as? JsonObject
            if (usageEl != null) {
                val prompt = usageEl.intField("prompt_tokens") ?: 0
                val completion = usageEl.intField("completion_tokens") ?: 0
                val total = usageEl.intField("total_tokens") ?: 0
                val hasKey = usageEl.containsKey("prompt_tokens") || usageEl.containsKey("completion_tokens")
                if (hasKey || prompt != 0 || completion != 0 || total != 0) {
                    val usage = TokenUsage(
                        promptTokens = prompt,
                        completionTokens = completion,
                        totalTokens = total
                    )
                    lastUsage = usage
                    onEvent(ProviderEvent.Usage(usage))
                }
            }

            val choices = obj["choices"] as? JsonArray ?: return
            val first = choices.firstOrNull() as? JsonObject ?: return

            val rawFinish = (first["finish_reason"] as? JsonPrimitive)?.contentOrNull
            if (!rawFinish.isNullOrBlank()) {
                finishReason = mapFinishReason(rawFinish)
            }

            val delta = first["delta"] as? JsonObject ?: return

            val contentText = extractContent(delta["content"])
            if (!contentText.isNullOrEmpty()) {
                textBuilder.append(contentText)
                onEvent(ProviderEvent.TextDelta(contentText))
            }

            val reasoningText = REASONING_KEYS
                .asSequence()
                .mapNotNull { key ->
                    val el = delta[key] as? JsonPrimitive
                    if (el == null || el is JsonNull) null else el.contentOrNull?.takeIf { it.isNotEmpty() }
                }
                .firstOrNull()
            if (reasoningText != null) {
                reasoningBuilder.append(reasoningText)
                onEvent(ProviderEvent.ReasoningDelta(reasoningText))
            }

            val toolCallsEl = delta["tool_calls"] as? JsonArray
            if (toolCallsEl != null) {
                toolCallsEl.forEachIndexed { position, element ->
                    val item = element as? JsonObject ?: return@forEachIndexed
                    val index = (item["index"] as? JsonPrimitive)?.intOrNull ?: position
                    val acc = toolAccs.getOrPut(index) { ToolAcc() }
                    val id = (item["id"] as? JsonPrimitive)?.contentOrNull
                    if (!id.isNullOrEmpty() && acc.id.isEmpty()) acc.id = id
                    val fn = item["function"] as? JsonObject
                    if (fn != null) {
                        val name = (fn["name"] as? JsonPrimitive)?.contentOrNull
                        if (name != null) acc.name.append(name)
                        val args = (fn["arguments"] as? JsonPrimitive)?.contentOrNull
                        if (args != null) acc.args.append(args)
                    }
                }
            }
        }

        try {
            runController.throwIfCancelled()
            while (!doneReached) {
                runController.throwIfCancelled()
                val chunk = try {
                    stream.readChunk()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    runController.throwIfCancelled()
                    throw ProviderErrorClassifier.fromIoError(e)
                } ?: break
                if (chunk.isEmpty()) continue
                for (frame in parser.feed(chunk)) {
                    if (frame.data.trim() == "[DONE]") {
                        doneReached = true
                        break
                    }
                    handleData(frame.data)
                }
            }
            if (!doneReached) {
                for (frame in parser.finish()) {
                    if (frame.data.trim() == "[DONE]") {
                        doneReached = true
                        break
                    }
                    handleData(frame.data)
                }
            }
        } finally {
            unregister()
            runCatching { stream.close() }
        }

        val toolCalls = toolAccs.entries
            .sortedBy { it.key }
            .mapNotNull { (_, acc) ->
                val name = acc.name.toString()
                if (name.isEmpty()) {
                    null
                } else {
                    AgentToolCall(
                        id = acc.id.ifEmpty { newToolCallId() },
                        name = name,
                        argumentsJson = acc.args.toString().trim().ifEmpty { "{}" }
                    )
                }
            }

        val finalFinish = finishReason
        val resolvedStopReason = if (finalFinish == StopReason.MAX_TOKENS || finalFinish == StopReason.CONTENT_FILTER) {
            finalFinish ?: StopReason.END_TURN
        } else if (toolCalls.isNotEmpty()) {
            StopReason.TOOL_USE
        } else {
            finalFinish ?: StopReason.END_TURN
        }

        return LlmAssistantTurn(
            text = textBuilder.toString(),
            reasoning = reasoningBuilder.toString(),
            toolCalls = toolCalls,
            stopReason = resolvedStopReason,
            usage = lastUsage
        )
    }

    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String
    ): ConnectionTestResult {
        if (apiKey.isBlank()) {
            return ConnectionTestResult(false, "请先填写 API Key")
        }
        val startNs = System.nanoTime()
        val runController = AgentRunController()
        val request = LlmChatRequest(
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = model,
            systemPrompt = "",
            messagesJson = """[{"role":"user","content":"ping"}]""",
            tools = emptyList(),
            maxTokens = 16
        )
        return try {
            val url = ProviderUrls.normalizeChatCompletionsUrl(baseUrl)
            val headers = mapOf(
                "Authorization" to "Bearer $apiKey",
                "Content-Type" to "application/json",
                "Accept" to "application/json"
            )
            val body = OpenAiRequestBuilder.buildChatCompletionsBody(request, stream = false)
            val stream = transport.openPost(
                url = url,
                headers = headers,
                body = body,
                runController = runController
            )
            val raw = try {
                val sb = StringBuilder()
                while (true) {
                    val chunk = stream.readChunk() ?: break
                    sb.append(chunk)
                }
                sb.toString()
            } finally {
                runCatching { stream.close() }
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val obj = runCatching {
                json.parseToJsonElement(raw) as? JsonObject
            }.getOrNull()
            val choices = obj?.get("choices") as? JsonArray
            if (choices != null && choices.isNotEmpty()) {
                ConnectionTestResult(true, "连接成功（耗时 $elapsedMs ms）", elapsedMs)
            } else {
                ConnectionTestResult(false, "连接失败：接口未返回有效的 choices")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message.ifBlank { "连接失败" })
        } catch (e: Throwable) {
            ConnectionTestResult(false, ProviderErrorClassifier.fromIoError(e).message.ifBlank { "连接失败" })
        }
    }

    private fun extractContent(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> if (element is JsonNull) null else element.contentOrNull
        is JsonArray -> element.mapNotNull { part ->
            val textEl = (part as? JsonObject)?.get("text") as? JsonPrimitive
            if (textEl == null || textEl is JsonNull) null else textEl.contentOrNull
        }.joinToString("")
        else -> null
    }

    private fun JsonObject.intField(name: String): Int? =
        (this[name] as? JsonPrimitive)?.intOrNull

    private fun mapFinishReason(raw: String): StopReason = when (raw.trim().lowercase()) {
        "tool_calls", "function_call" -> StopReason.TOOL_USE
        "length", "max_tokens" -> StopReason.MAX_TOKENS
        "content_filter" -> StopReason.CONTENT_FILTER
        "stop" -> StopReason.END_TURN
        else -> StopReason.OTHER
    }

    private companion object {
        val REASONING_KEYS = listOf("reasoning_content", "reasoning", "reasoning_text")
    }
}
