package com.yule.morph.conversion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class GeoCoordSystem(val label: String, val shortLabel: String, val hint: String) {
    WGS84("WGS84", "WGS", "GPS 原始坐标 / OpenStreetMap / 谷歌地图境外"),
    CGCS2000("CGCS2000", "2000", "2000 国家大地坐标系（与 WGS84 数值差在厘米级内）"),
    GCJ02("GCJ-02（火星）", "火星", "国测局加密坐标：高德、腾讯、谷歌中国地图"),
    BD09("BD-09（百度）", "百度", "百度坐标（在 GCJ-02 基础上二次加密）：百度地图")
}

data class LngLat(val lng: Double, val lat: Double) {
    fun format(scale: Int = 6): String {
        val factor = Math.pow(10.0, scale.toDouble())
        val rl = kotlin.math.round(lng * factor) / factor
        val rt = kotlin.math.round(lat * factor) / factor
        return "${java.math.BigDecimal.valueOf(rl).stripTrailingZeros().toPlainString()}, ${java.math.BigDecimal.valueOf(rt).stripTrailingZeros().toPlainString()}"
    }
}

/**
 * Pure offline coordinate conversion for WGS84 / CGCS2000 / GCJ-02 / BD-09.
 * Uses widely published community formulas (standard Mars coordinate delta functions & Baidu polar transform).
 * Inverse GCJ-02 uses fixed-point iteration for sub-millimeter convergence instead of rough approximation.
 */
object GeoCoordTransform {
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323
    private const val X_PI = PI * 3000.0 / 180.0

    fun isOutOfChina(lng: Double, lat: Double): Boolean =
        lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271

    fun convert(lng: Double, lat: Double, from: GeoCoordSystem, to: GeoCoordSystem): LngLat {
        require(lng.isFinite() && lat.isFinite() && lng in -180.0..180.0 && lat in -90.0..90.0) {
            "经度需在 -180~180、纬度需在 -90~90 之间"
        }
        if (from == to) return LngLat(lng, lat)
        // Step 1: normalize source to WGS84
        val wgs = when (from) {
            GeoCoordSystem.WGS84, GeoCoordSystem.CGCS2000 -> LngLat(lng, lat)
            GeoCoordSystem.GCJ02 -> gcj02ToWgs84(lng, lat)
            GeoCoordSystem.BD09 -> {
                val g = bd09ToGcj02(lng, lat)
                gcj02ToWgs84(g.lng, g.lat)
            }
        }
        // Step 2: WGS84 to target
        return when (to) {
            GeoCoordSystem.WGS84, GeoCoordSystem.CGCS2000 -> wgs
            GeoCoordSystem.GCJ02 -> wgs84ToGcj02(wgs.lng, wgs.lat)
            GeoCoordSystem.BD09 -> {
                val g = wgs84ToGcj02(wgs.lng, wgs.lat)
                gcj02ToBd09(g.lng, g.lat)
            }
        }
    }

    fun convertAll(lng: Double, lat: Double, from: GeoCoordSystem): Map<GeoCoordSystem, LngLat> =
        GeoCoordSystem.values().associateWith { convert(lng, lat, from, it) }

    fun wgs84ToGcj02(lng: Double, lat: Double): LngLat {
        if (isOutOfChina(lng, lat)) return LngLat(lng, lat)
        val dLat = transformLat(lng - 105.0, lat - 35.0)
        val dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        val finalLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        val finalLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return LngLat(lng + finalLng, lat + finalLat)
    }

    fun gcj02ToWgs84(gLng: Double, gLat: Double): LngLat {
        if (isOutOfChina(gLng, gLat)) return LngLat(gLng, gLat)
        var wLng = gLng
        var wLat = gLat
        repeat(10) {
            val cur = wgs84ToGcj02(wLng, wLat)
            val dx = gLng - cur.lng
            val dy = gLat - cur.lat
            wLng += dx
            wLat += dy
            if (abs(dx) < 1e-12 && abs(dy) < 1e-12) return LngLat(wLng, wLat)
        }
        return LngLat(wLng, wLat)
    }

    fun gcj02ToBd09(gLng: Double, gLat: Double): LngLat {
        val z = sqrt(gLng * gLng + gLat * gLat) + 0.00002 * sin(gLat * X_PI)
        val theta = atan2(gLat, gLng) + 0.000003 * cos(gLng * X_PI)
        return LngLat(z * cos(theta) + 0.0065, z * sin(theta) + 0.006)
    }

    fun bd09ToGcj02(bLng: Double, bLat: Double): LngLat {
        val x = bLng - 0.0065
        val y = bLat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * X_PI)
        val theta = atan2(y, x) - 0.000003 * cos(x * X_PI)
        return LngLat(z * cos(theta), z * sin(theta))
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }
}
