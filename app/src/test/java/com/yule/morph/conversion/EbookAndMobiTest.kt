package com.yule.morph.conversion

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EbookAndMobiTest {
    @Test
    fun epubWriterProducesSpecValidArchiveAndRoundTrips() {
        val doc = BookDocument(
            title = "测试书",
            chapters = listOf(
                BookChapter("第一章", "第一段正文。\n\n第二段含 & <符号>。"),
                BookChapter("第二章", "另一章的内容。")
            )
        )
        val epub = EbookTextCodec.toEpubBytes(doc)
        assertEquals(SourceFormat.EPUB, FormatDetector.detect(epub, "book.bin").format)

        ZipInputStream(epub.inputStream()).use { zip ->
            val first = zip.nextEntry
            assertEquals("mimetype", first.name)
            assertEquals(ZipEntry.STORED, first.method)
            assertEquals(EbookTextCodec.EPUB_MIMETYPE, String(zip.readBytes(), StandardCharsets.UTF_8))
        }

        val parsed = EbookTextCodec.readBook(epub, SourceFormat.EPUB, "fallback")
        assertEquals("测试书", parsed.title)
        assertEquals(2, parsed.chapters.size)
        assertTrue(parsed.chapters[0].text.contains("第二段含"))
        assertEquals("第二章", parsed.chapters[1].title)
    }

    @Test
    fun fb2WithDoctypeParsesCorrectly() {
        val fb2 = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE FictionBook PUBLIC "-//FictionBook//DTD FictionBook XML" "http://www.gribuser.ru/xml/fictionbook/2.0/fictionbook_v2.dtd">
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description><title-info><book-title>星海漫游</book-title></title-info></description>
              <body>
                <section><title><p>序章</p></title><p>第一句正文</p><p>第二句正文</p></section>
                <section><title><p>末节</p></title><p>结尾</p></section>
              </body>
            </FictionBook>
        """.trimIndent()
        val doc = EbookTextCodec.readBook(fb2.toByteArray(StandardCharsets.UTF_8), SourceFormat.FB2, "fb")
        assertEquals("星海漫游", doc.title)
        assertEquals(2, doc.chapters.size)
        assertTrue(doc.chapters[0].text.contains("第一句正文"))
    }

    @Test
    fun palmDocLiteralEscapeAndBranchesUnpackCorrectly() {
        // Branch 1: 0x02 followed by 2 literal bytes [0x01, 0x02]
        // Branch 2: literal 'A' (0x41)
        // Branch 3: 0xC2 -> space + 'B'
        val prefix = byteArrayOf(0x02, 0x01, 0x02, 0x41, 0xC2.toByte())
        val expectedPrefix = byteArrayOf(0x01, 0x02, 'A'.code.toByte(), 0x20, 'B'.code.toByte())
        assertTrue(MobiLiteReader.palmDocUnpack(prefix).contentEquals(expectedPrefix))

        // Branch 4: back-reference overlap m=1, n=5 repeats previous 'Z' five times
        // first byte 0x80 | (1 shr 3)=0x80, second ((1 and 7) shl 5) | (5-3) = 34
        val runInput = byteArrayOf('Z'.code.toByte(), 0x80.toByte(), 34)
        assertEquals("ZZZZZZ", String(MobiLiteReader.palmDocUnpack(runInput), StandardCharsets.US_ASCII))
    }

    @Test
    fun syntheticPalmDocMobiExtractsTextAndRejectsDrm() {
        val text = "<p>第一行</p><p>Second line</p>"
        val textBytes = text.toByteArray(StandardCharsets.UTF_8)
        // Literal PalmDOC compression in <=8 byte blocks (valid for all byte values)
        val compressedOut = ByteArrayOutputStream()
        var i = 0
        while (i < textBytes.size) {
            val n = minOf(8, textBytes.size - i)
            compressedOut.write(n)
            compressedOut.write(textBytes, i, n)
            i += n
        }

        // Record 0: PalmDOC header + MOBI marker at 16 with encoding 65001 at 28
        val rec0 = ByteArray(232)
        rec0[0] = 0; rec0[1] = 2 // compression = 2 PalmDOC
        writeBe32(rec0, 4, textBytes.size.toLong())
        rec0[8] = 0; rec0[9] = 1 // textRecordCount = 1
        rec0[10] = 0x10; rec0[11] = 0x00 // recordSize 4096
        rec0[12] = 0; rec0[13] = 0 // no encryption
        "MOBI".toByteArray().copyInto(rec0, 16)
        writeBe32(rec0, 28, 65001L)

        val mobi = buildPalmDb(rec0, compressedOut.toByteArray())
        assertEquals(SourceFormat.MOBI, FormatDetector.detect(mobi, "novel.mobi").format)
        val extracted = MobiLiteReader.extractText(mobi)
        assertTrue(extracted.contains("第一行"))
        assertTrue(extracted.contains("Second line"))

        // Flip encryption flag in record 0 to 2 -> should reject
        val rec0Start = ((mobi[78].toInt() and 0xFF) shl 24) or ((mobi[79].toInt() and 0xFF) shl 16) or ((mobi[80].toInt() and 0xFF) shl 8) or (mobi[81].toInt() and 0xFF)
        val tampered = mobi.copyOf()
        tampered[rec0Start + 12] = 0; tampered[rec0Start + 13] = 2
        try {
            MobiLiteReader.extractText(tampered)
            throw AssertionError("Expected DRM rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("DRM"))
        }
    }

    private fun buildPalmDb(rec0: ByteArray, rec1: ByteArray): ByteArray {
        val headerSize = 78 + 2 * 8
        val out = ByteArray(headerSize + rec0.size + rec1.size)
        "BOOK".toByteArray().copyInto(out, 60)
        "MOBI".toByteArray().copyInto(out, 64)
        out[76] = 0; out[77] = 2 // numRecords = 2
        val off0 = headerSize
        val off1 = headerSize + rec0.size
        writeBe32(out, 78, off0.toLong())
        writeBe32(out, 86, off1.toLong())
        rec0.copyInto(out, off0)
        rec1.copyInto(out, off1)
        return out
    }

    private fun writeBe32(arr: ByteArray, pos: Int, value: Long) {
        arr[pos] = ((value ushr 24) and 0xFF).toByte()
        arr[pos + 1] = ((value ushr 16) and 0xFF).toByte()
        arr[pos + 2] = ((value ushr 8) and 0xFF).toByte()
        arr[pos + 3] = (value and 0xFF).toByte()
    }
}
