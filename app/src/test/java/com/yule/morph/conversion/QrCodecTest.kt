package com.yule.morph.conversion

import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodecTest {
    @Test
    fun qrGenerateAndDecodeRoundTripsOnJvm() {
        val text = "https://example.com/morph?lang=中文#1"
        val png = QrCodec.generateQrPng(text, 512)
        assertTrue(png.size > 200)
        val buffered = ImageIO.read(png.inputStream())
        assertNotNull(buffered)
        val w = buffered.width
        val h = buffered.height
        val argb = buffered.getRGB(0, 0, w, h, null, 0, w)
        assertEquals(text, QrCodec.decodeFromArgb(w, h, argb))
    }
}
