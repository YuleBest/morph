package com.yule.morph.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontOptionTest {
    @Test
    fun fontOptionDefaultsToGoogleSansFlexAndParsesOthers() {
        assertEquals(FontOption.GOOGLE_SANS_FLEX, FontOption.fromValue(null))
        assertEquals(FontOption.GOOGLE_SANS_FLEX, FontOption.fromValue("unknown"))
        assertEquals(FontOption.GOOGLE_SANS_FLEX, FontOption.fromValue("google_sans_flex"))
        assertEquals(FontOption.SYSTEM, FontOption.fromValue("system"))
        assertEquals(FontOption.CUSTOM, FontOption.fromValue("custom"))
    }

    @Test
    fun sfntMagicHeaderValidator() {
        assertTrue(looksLikeTrueTypeFont(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(looksLikeTrueTypeFont("OTTOxxxx".toByteArray(Charsets.ISO_8859_1)))
        assertTrue(looksLikeTrueTypeFont("ttcf0000".toByteArray(Charsets.ISO_8859_1)))
        assertFalse(looksLikeTrueTypeFont("hello world".toByteArray(Charsets.UTF_8)))
        assertFalse(looksLikeTrueTypeFont(byteArrayOf(0x00, 0x01)))
    }
}
