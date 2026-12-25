package com.yule.morph.agent.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Projects ChatMessage parts to OpenAI Chat Completions messages. Each assistant message's tool_calls
 * are immediately followed by their paired tool results, making dangling tool calls structurally impossible.
 */
object OpenAiMessageProjector {
    private val json = Json { ignoreUnknownKeys = true }

    fun project(messages: List<ChatMessage>, fileLineResolver: (String) -> String): String = buildJsonArray {
        val seenCallIds = mutableSetOf<String>()

        messages.forEach { msg ->
            when (msg.role) {
                MessageRole.USER -> {
                    val text = msg.textContent
                    val fileLines = msg.attachedFileIds.map { fileLineResolver(it) }.filter { it.isNotBlank() }
                    val content = buildString {
                        append(text)
                        if (fileLines.isNotEmpty()) {
                            if (isNotEmpty()) append("\n\n")
                            append("[用户附加文件列表]\n").append(fileLines.joinToString("\n"))
                        }
                        if (!msg.contextNote.isNullOrBlank()) {
                            if (isNotEmpty()) append("\n\n")
                            append("[系统时间提示] ").append(msg.contextNote)
                        }
                    }.trim()
                    if (content.isNotEmpty()) {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", content)
                        })
                    }
                }
                MessageRole.ASSISTANT -> {
                    val tools = msg.toolParts
                    val text = msg.textContent
                    if (tools.isEmpty()) {
                        if (text.isNotEmpty()) {
                            add(buildJsonObject {
                                put("role", "assistant")
                                put("content", text)
                            })
                        }
                    } else {
                        val mappedIds = tools.mapIndexed { idx, t ->
                            val base = t.toolCallId.trim().ifBlank { "call_morph_${msg.createdAt}_$idx" }
                            var candidate = base
                            var n = 1
                            while (candidate in seenCallIds) candidate = "${base}_dup${n++}"
                            seenCallIds.add(candidate)
                            candidate
                        }
                        add(buildJsonObject {
                            put("role", "assistant")
                            put("content", if (text.isNotEmpty()) text else null)
                            put("tool_calls", buildJsonArray {
                                tools.forEachIndexed { i, t ->
                                    val validArgs = runCatching {
                                        val el = json.parseToJsonElement(t.argumentsJson.ifBlank { "{}" })
                                        if (el is JsonObject) el.toString() else "{}"
                                    }.getOrDefault("{}")
                                    add(buildJsonObject {
                                        put("id", mappedIds[i])
                                        put("type", "function")
                                        put("function", buildJsonObject {
                                            put("name", t.toolName)
                                            put("arguments", validArgs)
                                        })
                                    })
                                }
                            })
                        })
                        tools.forEachIndexed { i, t ->
                            val pairedId = mappedIds[i]
                            add(buildJsonObject {
                                put("role", "tool")
                                put("tool_call_id", pairedId)
                                put("content", t.outputJson ?: toolInterruptedJson())
                            })
                        }
                    }
                }
            }
        }
    }.toString()

    fun toolInterruptedJson(): String = buildJsonObject {
        put("ok", false)
        put("code", "TOOL_INTERRUPTED")
        put("message", "工具批次已中断，未取得完整结果；执行状态未知，请先向用户核实，不要自动重放。")
    }.toString()

    fun simpleMessage(role: String, content: String): JsonObject = buildJsonObject {
        put("role", role)
        put("content", content)
    }
}
