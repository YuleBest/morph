package com.yule.morph.conversion

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MhtmlAndMicroDvdTest {
    @Test
    fun mhtmlRewritesResourcesDecodesSubjectAndStripsScripts() {
        val html = "<html><head><meta charset=\"utf-8\"></head><body>" +
            "<p>标题内容</p><img src=\"images/logo.png\"/>" +
            "<script>alert(1)</script></body></html>"
        val htmlQp = qpEncodeUtf8(html)
        val subject = "=?UTF-8?B?" + Base64.getEncoder().encodeToString("测试主题".toByteArray(Charsets.UTF_8)) + "?="
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val pngBase64 = Base64.getEncoder().encodeToString(pngBytes)

        val mhtml = buildString {
            append("MIME-Version: 1.0\r\n")
            append("Subject: ").append(subject).append("\r\n")
            append("Content-Type: multipart/related; boundary=\"MIMEBOUND\"; type=\"text/html\"\r\n")
            append("\r\n")
            append("--MIMEBOUND\r\n")
            append("Content-Type: text/html; charset=\"utf-8\"\r\n")
            append("Content-Transfer-Encoding: quoted-printable\r\n")
            append("Content-Location: https://example.com/index.html\r\n")
            append("\r\n")
            append(htmlQp).append("\r\n")
            append("--MIMEBOUND\r\n")
            append("Content-Type: image/png\r\n")
            append("Content-Transfer-Encoding: base64\r\n")
            append("Content-Location: images/logo.png\r\n")
            append("\r\n")
            append(pngBase64).append("\r\n")
            append("--MIMEBOUND--\r\n")
        }
        val bytes = mhtml.toByteArray(Charsets.ISO_8859_1)

        val rendered = MhtmlCodec.mhtmlToHtml(bytes)
        assertTrue(rendered.contains("data:image/png;base64,$pngBase64"))
        assertTrue(rendered.contains("标题内容"))
        assertFalse(rendered.contains("<script"))
        assertTrue(rendered.contains("charset=\"utf-8\""))
        assertTrue(rendered.contains("<title>测试主题</title>"))

        val text = MhtmlCodec.mhtmlToText(bytes)
        assertTrue(text.contains("标题内容"))
        assertTrue(text.startsWith("主题：测试主题\n\n"))
    }

    @Test
    fun microDvdRoundTripsAndStripsAssTags() {
        val source = "{0}{50}你好|世界\n{50}{100}第二行\n"
        val cues = MicroDvdCodec.parse(source, 25.0)
        assertEquals(2, cues.size)
        assertEquals(0L, cues[0].startMs)
        assertEquals(2000L, cues[0].endMs)
        assertEquals("你好\n世界", cues[0].text)

        val serialized = MicroDvdCodec.serialize(cues, 25.0, stripTags = true)
        assertEquals(source, serialized)
        val reparsed = MicroDvdCodec.parse(serialized, 25.0)
        assertEquals(cues, reparsed)

        val tagged = listOf(MicroCue(0L, 2000L, "{y:i}斜体{/y:i}"))
        val cleaned = MicroDvdCodec.serialize(tagged, 25.0, stripTags = true)
        assertEquals("{0}{50}斜体\n", cleaned)
        assertTrue(MicroDvdCodec.serialize(tagged, 25.0, stripTags = false).contains("{y:i}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun microDvdRejectsNonPositiveFps() {
        MicroDvdCodec.parse("{0}{50}text\n", 0.0)
    }

    private fun qpEncodeUtf8(text: String): String {
        val sb = StringBuilder()
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            val value = byte.toInt() and 0xFF
            if (value in 33..126 && value != '='.code) {
                sb.append(value.toChar())
            } else {
                sb.append('=').append("%02X".format(value))
            }
        }
        return sb.toString()
    }
}
