package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatDetectorTest {
    @Test
    fun pngWithAcTLIsDetectedAsAnimatedApng() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            "0000acTL".toByteArray()
        val result = FormatDetector.detect(pngHeader, "image.png")
        assertEquals(SourceFormat.APNG, result.format)
        assertTrue(result.byContent)

        val plainPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)
        assertEquals(SourceFormat.PNG, FormatDetector.detect(plainPng, "renamed.mp4").format)
    }

    @Test
    fun mismatchExtensionDoesNotFoolMagicDetection() {
        val gifHeader = "GIF89a".toByteArray() + byteArrayOf(1, 2, 3, 4, 5)
        val result = FormatDetector.detect(gifHeader, "fake.jpg")
        assertEquals(SourceFormat.GIF, result.format)
        assertTrue(result.byContent)
    }

    @Test
    fun zipBasedFormatsDetectedByInternalEntries() {
        val docx = makeZip(mapOf("[Content_Types].xml" to "<Types/>", "word/document.xml" to "<doc/>"))
        assertEquals(SourceFormat.DOCX, FormatDetector.detect(docx, "sample.bin").format)

        val xlsx = makeZip(mapOf("[Content_Types].xml" to "<Types/>", "xl/workbook.xml" to "<wb/>"))
        assertEquals(SourceFormat.XLSX, FormatDetector.detect(xlsx, "sheet").format)

        val apk = makeZip(mapOf("AndroidManifest.xml" to "binary", "classes.dex" to "dex"))
        assertEquals(SourceFormat.APK, FormatDetector.detect(apk, "app.zip").format)
    }

    @Test
    fun audioAndVideoContainerHeadersDetected() {
        assertEquals(SourceFormat.WAV, FormatDetector.detect("RIFF\u0000\u0000\u0000\u0000WAVEfmt ".toByteArray(), "a.mp3").format)
        assertEquals(SourceFormat.FLAC, FormatDetector.detect("fLaC....".toByteArray(), "x.bin").format)
        assertEquals(SourceFormat.APE, FormatDetector.detect("MAC 0123456".toByteArray(), "x").format)
        assertEquals(SourceFormat.AIFF, FormatDetector.detect("FORM....AIFF".toByteArray(), "y").format)
        assertEquals(SourceFormat.MKV, FormatDetector.detect(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 1, 2), "x.mp4").format)
        val mp4 = "....ftypisom....".toByteArray()
        assertEquals(SourceFormat.MP4, FormatDetector.detect(mp4, "clip.bin").format)
    }

    @Test
    fun subtitleAndSvgAndHeicDetected() {
        val srt = "1\n00:00:01,000 --> 00:00:03,000\n你好".toByteArray()
        assertEquals(SourceFormat.SRT, FormatDetector.detect(srt, "subtitle.txt").format)

        val gbkSrt = "1\n00:00:01,000 --> 00:00:02,000\n中文字幕".toByteArray(charset("GB18030"))
        val detected = FormatDetector.detect(gbkSrt, "video_sub.srt")
        assertEquals(SourceFormat.SRT, detected.format)

        val heic = "....ftypheic....".toByteArray()
        assertEquals(SourceFormat.HEIC, FormatDetector.detect(heic, "photo.jpg").format)
        val avif = "....ftypavif....".toByteArray()
        assertEquals(SourceFormat.AVIF, FormatDetector.detect(avif, "photo.bin").format)
    }

    @Test
    fun typescriptTsExtensionIsNotMisdetectedAsTransportStream() {
        val tsCode = "export const hello: string = 'world';\nconsole.log(hello);\n".toByteArray()
        assertFalse(FormatDetector.detect(tsCode, "main.ts").format == SourceFormat.MPEG_TS)
    }

    @Test
    fun gbkDecodingFallsBackCorrectly() {
        val bytes = "歌词测试".toByteArray(charset("GB18030"))
        assertEquals("歌词测试", FormatDetector.decodeTextWithFallback(bytes))
    }

    private fun makeZip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
