package com.yule.morph.agent.net

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * OkHttp client for OpenStreetMap Nominatim (geocoding & reverse geocoding).
 * - Global shared FixedIntervalRateLimiter (>= 1.05s between request starts, serialized single-flight).
 * - In-memory cache (6h TTL) avoids repeat network calls for identical queries.
 * - Sends only query text or coordinates entered by user, with policy-compliant User-Agent.
 */
class OkHttpNominatimGateway(
    private val limiter: FixedIntervalRateLimiter = sharedLimiter
) : NominatimGateway {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false) // Never auto-retry past our 1 req/s limiter
            .build()
    }

    override suspend fun searchAddress(query: String, limit: Int): List<GeoSearchHit> {
        val q = query.trim()
        val url = NominatimUrls.searchUrl(q, limit)
        val cacheKey = "search|${limit.coerceIn(1, 10)}|$q"
        getCached(cacheKey)?.let { cached ->
            return NominatimParser.parseSearch(cached)
        }
        val body = limiter.runLimited { doGet(url) }
        putCached(cacheKey, body)
        return NominatimParser.parseSearch(body)
    }

    override suspend fun reverseGeocode(lat: Double, lon: Double, zoom: Int): ReverseGeoResult {
        val z = zoom.coerceIn(0, 18)
        val url = NominatimUrls.reverseUrl(lat, lon, z)
        val cacheKey = "reverse|$lat|$lon|$z"
        getCached(cacheKey)?.let { cached ->
            return NominatimParser.parseReverse(cached)
        }
        val body = limiter.runLimited { doGet(url) }
        putCached(cacheKey, body)
        return NominatimParser.parseReverse(body)
    }

    private suspend fun doGet(url: String): String = suspendCancellableCoroutine { cont ->
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Accept", "application/json")
            .build()
        val call = client.newCall(req)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled) return
                cont.resumeWithException(FrankfurterApiException(null, "连接 OpenStreetMap 失败或超时：${e.message ?: "请检查网络"}"))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    if (!resp.isSuccessful) {
                        val msg = when (resp.code) {
                            429 -> "OpenStreetMap 服务触发限流（HTTP 429），请稍等几秒再试"
                            403 -> "OpenStreetMap 拒绝了本次请求（HTTP 403），请检查查询内容"
                            in 500..599 -> "OpenStreetMap 服务暂时不可用（HTTP ${resp.code}），请稍后重试"
                            else -> "OpenStreetMap 返回 HTTP ${resp.code}"
                        }
                        cont.resumeWithException(FrankfurterApiException(resp.code, msg))
                    } else {
                        cont.resume(body)
                    }
                }
            }
        })
    }

    private fun getCached(key: String): String? = synchronized(cacheLock) {
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.first > CACHE_TTL_MS) {
            cache.remove(key)
            null
        } else entry.second
    }

    private fun putCached(key: String, value: String) = synchronized(cacheLock) {
        if (cache.size >= 64) cache.keys.firstOrNull()?.let { cache.remove(it) }
        cache[key] = System.currentTimeMillis() to value
    }

    companion object {
        const val USER_AGENT = "MorphApp/0.1 (https://github.com/YuleBest/morph)"
        private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L
        private val cacheLock = Any()
        private val cache = LinkedHashMap<String, Pair<Long, String>>()
        val sharedLimiter: FixedIntervalRateLimiter by lazy { FixedIntervalRateLimiter(minIntervalMs = 1050L) }
        val shared: NominatimGateway by lazy { OkHttpNominatimGateway(sharedLimiter) }
    }
}
