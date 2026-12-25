package com.yule.morph.conversion

import com.yule.morph.agent.net.FixedIntervalRateLimiter
import com.yule.morph.agent.net.NominatimParser
import com.yule.morph.agent.net.NominatimUrls
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeoCoordAndNominatimTest {
    private fun assertClose(expected: Double, actual: Double, eps: Double = 1e-6, msg: String = "") {
        assertTrue("$msg expected=$expected actual=$actual", kotlin.math.abs(expected - actual) <= eps)
    }

    @Test
    fun chinaReferenceCoordinatesMatchMatureAlgorithmAndRoundTrip() {
        val lng = 116.391
        val lat = 39.907
        val gcj = GeoCoordTransform.convert(lng, lat, GeoCoordSystem.WGS84, GeoCoordSystem.GCJ02)
        assertClose(116.39724096, gcj.lng, 1e-6, "GCJ lng")
        assertClose(39.90840111, gcj.lat, 1e-6, "GCJ lat")

        val bd = GeoCoordTransform.convert(lng, lat, GeoCoordSystem.WGS84, GeoCoordSystem.BD09)
        assertClose(116.40361442, bd.lng, 1e-6, "BD lng")
        assertClose(39.91474390, bd.lat, 1e-6, "BD lat")

        // Round-trip across all systems back to WGS84
        for (sys in GeoCoordSystem.values()) {
            val fwd = GeoCoordTransform.convert(lng, lat, GeoCoordSystem.WGS84, sys)
            val back = GeoCoordTransform.convert(fwd.lng, fwd.lat, sys, GeoCoordSystem.WGS84)
            assertClose(lng, back.lng, 1e-6, "roundtrip lng $sys")
            assertClose(lat, back.lat, 1e-6, "roundtrip lat $sys")
        }

        // CGCS2000 treated as identical values to WGS84
        val cg = GeoCoordTransform.convert(lng, lat, GeoCoordSystem.CGCS2000, GeoCoordSystem.GCJ02)
        assertEquals(gcj.lng, cg.lng, 0.0)
    }

    @Test
    fun outsideChinaHasNoGcjShiftAndInvalidCoordinatesRejected() {
        val nyLng = -73.9857
        val nyLat = 40.7484
        val gcj = GeoCoordTransform.convert(nyLng, nyLat, GeoCoordSystem.WGS84, GeoCoordSystem.GCJ02)
        assertEquals(nyLng, gcj.lng, 0.0)
        assertEquals(nyLat, gcj.lat, 0.0)

        try {
            GeoCoordTransform.convert(116.0, 95.0, GeoCoordSystem.WGS84, GeoCoordSystem.GCJ02)
            fail("Expected invalid latitude rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun nominatimUrlsEncodeQueryAndAvoidScientificNotation() {
        val search = NominatimUrls.searchUrl("北京市 天安门", 5)
        assertTrue(search.startsWith("https://nominatim.openstreetmap.org/search?format=jsonv2"))
        assertTrue(!search.contains("北京市 天安门"))
        assertTrue(search.contains("accept-language=zh-CN"))

        val rev = NominatimUrls.reverseUrl(0.000001, 116.4, zoom = 25)
        assertTrue(rev.contains("lat=0.000001") && !rev.contains("E-"))
        assertTrue(rev.contains("zoom=18"))

        try {
            NominatimUrls.reverseUrl(91.0, 116.0)
            fail("Expected out-of-range latitude rejection")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun nominatimParsersHandleRealShapesAndErrorPayload() {
        val searchJson = """[{"place_id":429519203,"lat":"39.9073590","lon":"116.3912630","category":"historic","type":"city_gate","name":"天安门","display_name":"天安门, 西长安街, 北京市, 中国"}]"""
        val list = NominatimParser.parseSearch(searchJson)
        assertEquals(1, list.size)
        assertEquals("天安门", list[0].name)
        assertEquals(39.9073590, list[0].lat, 1e-9)

        val revJson = """{"place_id":219835780,"lat":"39.9086745","lon":"116.3969846","display_name":"南池子大街, 东城区, 北京市, 中国","address":{"road":"南池子大街","city":"东城区","postcode":"100010","country":"中国"}}"""
        val rev = NominatimParser.parseReverse(revJson)
        assertEquals("东城区", rev.address["city"])
        assertEquals("南池子大街", rev.address["road"])

        try {
            NominatimParser.parseReverse("""{"error":"Unable to geocode"}""")
            fail("Expected error json to throw")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun rateLimiterSpacesRequestStartsAtLeastInterval() = runBlocking {
        var fakeNow = 100_000L
        val starts = mutableListOf<Long>()
        val waits = mutableListOf<Long>()
        val limiter = FixedIntervalRateLimiter(
            minIntervalMs = 1050L,
            clock = { fakeNow },
            sleeper = { ms ->
                waits.add(ms)
                fakeNow += ms
            }
        )
        // Call 1 starts at 100_000 immediately
        limiter.runLimited { starts.add(fakeNow) }
        // Call 2 sleeps 1050ms (starts at 101_050), then simulates a slow 3s HTTP response
        limiter.runLimited {
            starts.add(fakeNow)
            fakeNow += 3000L
        }
        // Call 3 starts immediately after slow call because >= 3s (> 1.05s) already elapsed since start of Call 2
        limiter.runLimited { starts.add(fakeNow) }

        assertEquals(listOf(100_000L, 101_050L, 104_050L), starts)
        assertEquals(listOf(1050L), waits)
    }
}
