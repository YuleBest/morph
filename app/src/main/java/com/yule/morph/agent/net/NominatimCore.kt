package com.yule.morph.agent.net

import java.math.BigDecimal
import java.net.URLEncoder
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class GeoSearchHit(
    val placeId: Long,
    val name: String,
    val displayName: String,
    val lat: Double,
    val lon: Double,
    val category: String = "",
    val type: String = ""
)

data class ReverseGeoResult(
    val displayName: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val category: String = "",
    val type: String = "",
    val address: Map<String, String> = emptyMap()
)

interface NominatimGateway {
    suspend fun searchAddress(query: String, limit: Int = 5): List<GeoSearchHit>
    suspend fun reverseGeocode(lat: Double, lon: Double, zoom: Int = 18): ReverseGeoResult
}

/**
 * Serial rate limiter guaranteeing >= minIntervalMs between the START of consecutive executions.
 * Default 1050 ms enforces Nominatim's strict "at most 1 request per second" policy with clock-jitter margin.
 */
class FixedIntervalRateLimiter(
    private val minIntervalMs: Long = 1050L,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
) {
    private val mutex = Mutex()

    @Volatile
    private var lastStartMs: Long = Long.MIN_VALUE

    suspend fun <T> runLimited(block: suspend () -> T): T = mutex.withLock {
        val now = clock()
        if (lastStartMs != Long.MIN_VALUE) {
            val waitMs = lastStartMs + minIntervalMs - now
            if (waitMs > 0L) sleeper(waitMs)
        }
        lastStartMs = clock()
        block()
    }
}

object NominatimUrls {
    const val ORIGIN = "https://nominatim.openstreetmap.org"

    private fun enc(v: String): String = URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")

    private fun plainNum(v: Double): String = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()

    fun validateLatLon(lat: Double, lon: Double) {
        require(lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) {
            "纬度需在 -90~90、经度需在 -180~180 之间"
        }
    }

    fun searchUrl(query: String, limit: Int = 5): String {
        val q = query.trim()
        require(q.isNotEmpty()) { "请输入要查询的地址" }
        return "$ORIGIN/search?format=jsonv2&limit=${limit.coerceIn(1, 10)}&accept-language=zh-CN&q=${enc(q)}"
    }

    fun reverseUrl(lat: Double, lon: Double, zoom: Int = 18): String {
        validateLatLon(lat, lon)
        return "$ORIGIN/reverse?format=jsonv2&lat=${plainNum(lat)}&lon=${plainNum(lon)}&zoom=${zoom.coerceIn(0, 18)}&accept-language=zh-CN"
    }
}

object NominatimParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun parseSearch(body: String): List<GeoSearchHit> {
        val arr = json.parseToJsonElement(body.trim()) as? JsonArray
            ?: throw IllegalArgumentException("地址查询返回格式异常")
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val lat = o.str("lat").toDoubleOrNull() ?: return@mapNotNull null
            val lon = o.str("lon").toDoubleOrNull() ?: return@mapNotNull null
            GeoSearchHit(
                placeId = o.str("place_id").toLongOrNull() ?: 0L,
                name = o.str("name").ifBlank { o.str("display_name").substringBefore(',') },
                displayName = o.str("display_name"),
                lat = lat,
                lon = lon,
                category = o.str("category"),
                type = o.str("type")
            )
        }
    }

    fun parseReverse(body: String): ReverseGeoResult {
        val o = json.parseToJsonElement(body.trim()) as? JsonObject
            ?: throw IllegalArgumentException("逆地理编码返回格式异常")
        val err = o.str("error")
        if (err.isNotBlank()) throw IllegalArgumentException("OpenStreetMap 未找到该坐标的地址：$err")
        val lat = o.str("lat").toDoubleOrNull() ?: throw IllegalArgumentException("逆地理编码未返回有效坐标")
        val lon = o.str("lon").toDoubleOrNull() ?: throw IllegalArgumentException("逆地理编码未返回有效坐标")
        val addressObj = o["address"] as? JsonObject
        val address = linkedMapOf<String, String>()
        addressObj?.forEach { (k, v) ->
            val sv = (v as? JsonPrimitive)?.contentOrNull
            if (!sv.isNullOrBlank() && k !in setOf("ISO3166-2-lvl4", "ISO3166-2-lvl6", "ISO3166-1")) {
                address[k] = sv
            }
        }
        return ReverseGeoResult(
            displayName = o.str("display_name"),
            name = o.str("name"),
            lat = lat,
            lon = lon,
            category = o.str("category"),
            type = o.str("type"),
            address = address
        )
    }
}
