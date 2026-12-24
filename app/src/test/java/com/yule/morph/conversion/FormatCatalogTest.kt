package com.yule.morph.conversion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatCatalogTest {
    @Test
    fun audioFormatsHaveUniqueNamesAndLabels() {
        val formats = AudioOutputFormat.entries
        assertEquals(formats.size, formats.map { it.name }.toSet().size)
        assertEquals(formats.size, formats.map { it.label }.toSet().size)
    }

    @Test
    fun losslessFormatsDoNotRequestBitrate() {
        assertFalse(AudioOutputFormat.FLAC.supportsBitrate)
        assertFalse(AudioOutputFormat.WAV.supportsBitrate)
        assertFalse(AudioOutputFormat.WAV24.supportsBitrate)
        assertFalse(AudioOutputFormat.ALAC.supportsBitrate)
        assertFalse(AudioOutputFormat.AIFF.supportsBitrate)
        assertTrue(AudioOutputFormat.MP3.supportsBitrate)
        assertTrue(AudioOutputFormat.WMA.supportsBitrate)
        assertNotNull(AudioOutputFormat.OPUS.defaultBitrate)
    }

    @Test
    fun extensionLookupHandlesUppercaseAndDots() {
        assertEquals(AudioOutputFormat.MP3, findAudioOutputFormat(".MP3"))
        assertEquals(AudioOutputFormat.M4A, findAudioOutputFormat("M4A"))
        assertEquals("flac", fileExtensionOf("/storage/emulated/0/a.b.flac"))
        assertEquals("mp3", fileExtensionOf(".MP3"))
        assertNull(findAudioOutputFormat("unknown_ext"))
    }

    @Test
    fun galleryFlagsAreReasonable() {
        assertTrue(ImageOutputFormat.ICNS.supportsAlpha)
        assertFalse(ImageOutputFormat.JPG.supportsAlpha)
        assertFalse(ImageOutputFormat.QOI.inSystemGallery)
        assertTrue(ImageOutputFormat.JPG.inSystemGallery)
    }
}
