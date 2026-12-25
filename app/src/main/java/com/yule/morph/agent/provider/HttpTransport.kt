package com.yule.morph.agent.provider

import com.yule.morph.agent.core.AgentRunController
import java.util.concurrent.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A streaming HTTP response body delivering UTF-8 text chunks (not line aligned). */
interface HttpTextStream {
    suspend fun readChunk(): String?

    fun close()
}

/** Minimal HTTP transport abstraction so the provider stays pure JVM and testable. */
interface HttpTransport {
    suspend fun openPost(
        url: String,
        headers: Map<String, String>,
        body: String,
        runController: AgentRunController,
        connectTimeoutMs: Int = 20_000,
        readTimeoutMs: Int = 120_000
    ): HttpTextStream

    /** Optional GET support (used for user-initiated /models listing and public metadata catalogs). */
    suspend fun openGet(
        url: String,
        headers: Map<String, String>,
        runController: AgentRunController,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 30_000
    ): HttpTextStream = throw ProviderException(
        code = "GET_UNSUPPORTED",
        message = "当前网络实现不支持 GET 请求",
        retryable = false
    )
}

object ProviderUrls {
    private const val CHAT_COMPLETIONS_SUFFIX = "/chat/completions"
    private const val MODELS_SUFFIX = "/models"

    fun normalizeChatCompletionsUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.endsWith(CHAT_COMPLETIONS_SUFFIX)) {
            trimmed
        } else {
            trimmed + CHAT_COMPLETIONS_SUFFIX
        }
    }

    fun normalizeModelsUrl(raw: String): String {
        var trimmed = raw.trim().trimEnd('/')
        if (trimmed.endsWith(CHAT_COMPLETIONS_SUFFIX)) {
            trimmed = trimmed.removeSuffix(CHAT_COMPLETIONS_SUFFIX).trimEnd('/')
        }
        return if (trimmed.endsWith(MODELS_SUFFIX)) trimmed else trimmed + MODELS_SUFFIX
    }

    fun validateByokUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "请填写接口 Base URL"
        if (!trimmed.startsWith("https://")) {
            return "请使用 https:// 加密接口地址（Android 默认拦截明文 HTTP 流量）"
        }
        return null
    }
}

object ProviderErrorClassifier {
    private val json = Json { isLenient = true }
    private const val MAX_DETAIL_LENGTH = 300
    private const val MAX_RETRY_AFTER_MS = 60_000L

    fun fromHttpError(
        httpCode: Int,
        errorBody: String,
        retryAfterHeader: String? = null
    ): ProviderException {
        val detail = extractErrorDetail(errorBody)
        val base = when (httpCode) {
            401 -> "API Key 无效或已过期（401）"
            403 -> "当前密钥无权限访问该模型或接口（403）"
            404 -> "接口地址或模型名称不存在（404），请检查 Base URL 与模型名"
            429 -> "请求频率或额度受限（429）"
            400 -> "请求被接口拒绝（400），请检查请求参数与模型名，并确认模型支持工具调用（tools）"
            else -> "接口返回 HTTP $httpCode"
        }
        val message = if (detail.isEmpty()) base else "$base：$detail"
        val retryable = httpCode == 408 || httpCode == 409 || httpCode == 429 || httpCode in 500..599
        return ProviderException(
            code = "HTTP_$httpCode",
            message = message,
            httpCode = httpCode,
            retryable = retryable,
            retryAfterMs = parseRetryAfterMs(retryAfterHeader)
        )
    }

    fun fromIoError(e: Throwable): ProviderException {
        if (e is ProviderException) return e
        if (e is CancellationException) throw e
        val isIo = e is java.io.IOException
        return ProviderException(
            code = "NETWORK_ERROR",
            message = "网络连接失败或超时：${e.message ?: e.javaClass.simpleName}",
            retryable = isIo,
            cause = e
        )
    }

    private fun extractErrorDetail(errorBody: String): String {
        if (errorBody.isBlank()) return ""
        val root = runCatching { json.parseToJsonElement(errorBody) as? JsonObject }.getOrNull()
        val raw = root?.let { obj ->
            val errorObj = obj["error"] as? JsonObject
            val fromError = (errorObj?.get("message") as? JsonPrimitive)?.contentOrNull
            val fromTop = (obj["message"] as? JsonPrimitive)?.contentOrNull
            val errorString = (obj["error"] as? JsonPrimitive)?.contentOrNull
            fromError ?: fromTop ?: errorString
        } ?: errorBody.trim()
        return raw.trim().take(MAX_DETAIL_LENGTH)
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val raw = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val value = raw.toLongOrNull() ?: return null
        if (value <= 0L) return null
        // Small values are seconds; very large values are already milliseconds.
        val ms = if (value > 1_000L) value else value * 1_000L
        return ms.coerceAtMost(MAX_RETRY_AFTER_MS)
    }
}
