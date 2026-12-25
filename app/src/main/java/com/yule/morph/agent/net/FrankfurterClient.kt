package com.yule.morph.agent.net

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * OkHttp gateway for api.frankfurter.dev (anonymous, keyless, user-initiated currency queries only).
 * Lives in agent/net package so all network client implementations stay in the agent networking package.
 */
class OkHttpFrankfurterGateway private constructor() : FrankfurterGateway {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, Pair<Long, String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, String>>?): Boolean = size > 48
    }

    override suspend fun getBody(url: String, format: FxFormat): String {
        val cacheKey = "$format|$url"
        val now = System.currentTimeMillis()
        val ttl = when {
            url.contains("/currencies") || url.contains("/currency/") || url.contains("/providers") && !url.contains("/rates") -> 60 * 60_000L
            else -> 5 * 60_000L
        }
        synchronized(cacheLock) {
            val hit = cache[cacheKey]
            if (hit != null && now - hit.first < ttl) return hit.second
        }

        val text = doGet(url, format)
        synchronized(cacheLock) { cache[cacheKey] = now to text }
        return text
    }

    private suspend fun doGet(url: String, format: FxFormat): String = suspendCancellableCoroutine { cont ->
        val request = Request.Builder()
            .url(url)
            .header("Accept", format.mime)
            .build()
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled) return
                cont.resumeWithException(FrankfurterApiException(null, "汇率网络请求失败或超时：${e.message ?: "请检查网络连接"}"))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val bodyStr = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    if (!resp.isSuccessful) {
                        val detail = runCatching {
                            (Json.parseToJsonElement(bodyStr) as? JsonObject)?.get("message")?.jsonPrimitive?.content
                        }.getOrNull()
                        val msg = "汇率接口返回 HTTP ${resp.code}" + (detail?.let { "：$it" } ?: "")
                        cont.resumeWithException(FrankfurterApiException(resp.code, msg))
                    } else {
                        cont.resume(bodyStr)
                    }
                }
            }
        })
    }

    companion object {
        val shared: FrankfurterGateway by lazy { OkHttpFrankfurterGateway() }
    }
}
