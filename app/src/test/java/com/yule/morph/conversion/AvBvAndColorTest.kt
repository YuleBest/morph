package com.yule.morph.conversion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class AvBvAndColorTest {
    @Test
    fun avBvKnownVectorsRoundTripAndUrlExtraction() {
        assertEquals("BV17x411w7KC", BilibiliAvBv.avToBv(170001L))
        assertEquals(170001L, BilibiliAvBv.bvToAv("BV17x411w7KC"))
        assertEquals("BV1Czc4zeEQq", BilibiliAvBv.avToBv(116051358519475L))
        assertEquals(116051358519475L, BilibiliAvBv.bvToAv("BV1Czc4zeEQq"))
        assertEquals("BV1xx411c7Mo", BilibiliAvBv.avToBv(2200L))
        assertEquals(2200L, BilibiliAvBv.bvToAv("bv1xx411c7Mo"))

        val fromUrl = BilibiliAvBv.convertAny("【热门视频】 https://www.bilibili.com/video/BV17x411w7KC/?spm_id=1")
        assertEquals(170001L, fromUrl.avNumber)
        assertEquals("BV17x411w7KC", fromUrl.bvCode)

        val fromAvText = BilibiliAvBv.convertAny("av2200")
        assertEquals("BV1xx411c7Mo", fromAvText.bvCode)
        val fromDigits = BilibiliAvBv.convertAny("170001")
        assertEquals("BV17x411w7KC", fromDigits.bvCode)

        // Near 51-bit boundary
        val maxAv = BilibiliAvBv.MAX_AV
        assertEquals(maxAv, BilibiliAvBv.bvToAv(BilibiliAvBv.avToBv(maxAv)))

        try {
            BilibiliAvBv.convertAny("hello world")
            fail("Expected invalid input failure")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun colorConversionsMatchReferenceValues() {
        val red = ColorCodeConverter.parseHex("#FF0000")!!
        assertEquals(RgbColor(255, 0, 0), red)
        assertEquals(RgbColor(255, 0, 0), ColorCodeConverter.parseHex("f00"))
        assertEquals("#FF0000", ColorCodeConverter.toHex(red))

        val hsl = ColorCodeConverter.rgbToHsl(red)
        assertEquals(0.0, hsl.h, 1e-6)
        assertEquals(100.0, hsl.s, 1e-6)
        assertEquals(50.0, hsl.l, 1e-6)
        assertEquals(red, ColorCodeConverter.hslToRgb(hsl.h, hsl.s, hsl.l))

        val hsv = ColorCodeConverter.rgbToHsv(red)
        assertEquals(red, ColorCodeConverter.hsvToRgb(hsv.h, hsv.s, hsv.v))

        val cmyk = ColorCodeConverter.rgbToCmyk(red)
        assertEquals(0.0, cmyk.c, 1e-6)
        assertEquals(100.0, cmyk.m, 1e-6)
        assertEquals(100.0, cmyk.y, 1e-6)
        assertEquals(0.0, cmyk.k, 1e-6)
        assertEquals(red, ColorCodeConverter.cmykToRgb(cmyk.c, cmyk.m, cmyk.y, cmyk.k))

        // Pure black & white CMYK edge cases
        assertEquals(CmykColor(0.0, 0.0, 0.0, 100.0), ColorCodeConverter.rgbToCmyk(RgbColor(0, 0, 0)))
        assertEquals(CmykColor(0.0, 0.0, 0.0, 0.0), ColorCodeConverter.rgbToCmyk(RgbColor(255, 255, 255)))

        // #FF8800 cross-checks (HSL 30,100,50; HSV 30,100,100; CMYK 0,46.7,100,0)
        val orange = ColorCodeConverter.parseHex("#FF8800")!!
        val ohsl = ColorCodeConverter.rgbToHsl(orange)
        assertEquals(32.0, ohsl.h, 1e-6)
        assertEquals(100.0, ohsl.s, 1e-6)
        assertEquals(50.0, ohsl.l, 1e-6)
        val ocmyk = ColorCodeConverter.rgbToCmyk(orange)
        assertEquals(46.666666, ocmyk.m, 1e-4)

        assertNull(ColorCodeConverter.parseHex("#GGGGGG"))
        assertEquals(RgbColor(10, 20, 30), ColorCodeConverter.parseRgb("rgb(10, 20, 30)"))
    }
}
