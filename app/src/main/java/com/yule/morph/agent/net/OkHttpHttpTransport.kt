package com.yule.morph.agent.net

import com.yule.morph.agent.core.AgentRunController
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.provider.HttpTextStream
import com.yule.morph.agent.provider.HttpTransport
import com.yule.morph.agent.provider.ProviderErrorClassifier
import com.yule.morph.agent.provider.ProviderException
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class OkHttpHttpTransport(
    private val isNetworkDisabled: () -> Boolean = { AiSettingsRepository.networkDisabled.value }
) : HttpTransport {
    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    override suspend fun openPost(
        url: String,
        headers: Map<String, String>,
        body: String,
        runController: AgentRunController,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpTextStream = openRequest(url, headers, body, runController, connectTimeoutMs, readTimeoutMs, isGet = false)

    override suspend fun openGet(
        url: String,
        headers: Map<String, String>,
        runController: AgentRunController,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpTextStream = openRequest(url, headers, null, runController, connectTimeoutMs, readTimeoutMs, isGet = true)

    private suspend fun openRequest(
        url: String,
        headers: Map<String, String>,
        body: String?,
        runController: AgentRunController,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        isGet: Boolean
    ): HttpTextStream = withContext(Dispatchers.IO) {
        runController.throwIfCancelled()
        if (isNetworkDisabled()) {
            throw ProviderException(
                code = "NETWORK_DISABLED",
                message = "AI 联网已被设置页中的「禁用 AI 联网」开关关闭。如需使用请前往设置重新开启；本地转换功能不受影响。",
                retryable = false
            )
        }
        val client = baseClient.newBuilder()
            .connectTimeout(connectTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .build()
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        val request = if (isGet) {
            reqBuilder.get().build()
        } else {
            reqBuilder.post((body.orEmpty()).toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        }
        val call = client.newCall(request)
        var stream: OkHttpTextStream? = null
        val unregister = runController.registerResource { call.cancel() }

        try {
            val response = try {
                call.execute()
            } catch (e: IOException) {
                unregister()
                runController.throwIfCancelled()
                throw ProviderErrorClassifier.fromIoError(e)
            } catch (e: Exception) {
                unregister()
                runController.throwIfCancelled()
                throw ProviderException(code = "HTTP_ERROR", message = "网络请求失败：${e.message ?: "未知错误"}", retryable = false, cause = e)
            }

            runController.throwIfCancelled()
            if (!response.isSuccessful) {
                val code = response.code
                val errBody = runCatching { response.body?.string().orEmpty().take(16_384) }.getOrDefault("")
                val retryAfter = response.header("Retry-After")
                response.close()
                unregister()
                throw ProviderErrorClassifier.fromHttpError(code, errBody, retryAfter)
            }

            val rawBody = response.body ?: run {
                response.close()
                unregister()
                throw ProviderException(code = "EMPTY_BODY", message = "接口返回了空响应体", retryable = true)
            }
            val reader = InputStreamReader(rawBody.byteStream(), StandardCharsets.UTF_8)
            val s = OkHttpTextStream(response, reader, runController, unregister)
            stream = s
            s
        } catch (e: Throwable) {
            if (stream == null) unregister()
            runController.throwIfCancelled()
            throw e
        }
    }

    private class OkHttpTextStream(
        private val response: Response,
        private val reader: InputStreamReader,
        private val runController: AgentRunController,
        private val onClose: () -> Unit
    ) : HttpTextStream {
        private val closed = AtomicBoolean(false)
        private val charBuffer = CharArray(8192)

        override suspend fun readChunk(): String? = withContext(Dispatchers.IO) {
            if (closed.get()) return@withContext null
            runController.throwIfCancelled()
            try {
                val n = reader.read(charBuffer, 0, charBuffer.size)
                if (n <= 0) null else String(charBuffer, 0, n)
            } catch (e: Throwable) {
                if (closed.get() || runController.isCancelled) {
                    runController.throwIfCancelled()
                    null
                } else {
                    throw ProviderErrorClassifier.fromIoError(
                        if (e is Exception) e else IOException(e.message)
                    )
                }
            }
        }

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                runCatching { reader.close() }
                runCatching { response.close() }
                onClose()
            }
        }
    }
}
