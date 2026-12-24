package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OfficeAndPsdCodecTest {

    private fun zipOf(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun drawingMlDoc(vararg paragraphs: String): String {
        val body = paragraphs.joinToString("") {
            "<a:p><a:r><a:t>$it</a:t></a:r></a:p>"
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree><p:sp><p:txBody>$body</p:txBody></p:sp></p:spTree></p:cSld>
</p:sld>"""
    }

    @Test
    fun pptxExtractsSlidesInNumericOrderWithNotes() {
        val pptx = zipOf(
            mapOf(
                "ppt/slides/slide10.xml" to drawingMlDoc("第十页内容"),
                "ppt/slides/slide2.xml" to drawingMlDoc("第二页内容"),
                "ppt/slides/slide1.xml" to drawingMlDoc("第一页内容"),
                "ppt/notesSlides/notesSlide1.xml" to drawingMlDoc("第一页备注")
            )
        )

        val markdown = OfficeExtraCodec.pptxToText(pptx, markdown = true)
        val idx1 = markdown.indexOf("## 第 1 页")
        val idx2 = markdown.indexOf("## 第 2 页")
        val idx10 = markdown.indexOf("## 第 10 页")
        assertTrue("应包含第 1 页", idx1 >= 0)
        assertTrue("第 2 页应在第 1 页之后", idx2 > idx1)
        assertTrue("第 10 页应在第 2 页之后（数字排序）", idx10 > idx2)
        assertTrue(markdown.contains("第一页内容"))
        assertTrue(markdown.contains("> 备注："))
        assertTrue(markdown.contains("第一页备注"))

        val plain = OfficeExtraCodec.pptxToText(pptx, markdown = false)
        val p1 = plain.indexOf("【第 1 页】")
        val p2 = plain.indexOf("【第 2 页】")
        val p10 = plain.indexOf("【第 10 页】")
        assertTrue(p1 >= 0 && p2 > p1 && p10 > p2)
        assertTrue(plain.contains("备注：第一页备注"))
    }

    @Test
    fun odtExtractsMarkdownAndPlainText() {
        val content = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0">
  <office:body>
    <office:text>
      <text:h text:outline-level="1">标题</text:h>
      <text:p>正文段落</text:p>
      <text:p>第一行<text:line-break/>第二行</text:p>
    </office:text>
  </office:body>
</office:document-content>"""
        val odt = zipOf(mapOf("content.xml" to content))

        val (markdown, mdExt) = OfficeExtraCodec.odfExtract(odt, isSpreadsheet = false, targetToken = "md")
        assertEquals("md", mdExt)
        assertTrue(markdown.contains("# 标题"))
        assertTrue(markdown.contains("正文段落"))
        assertTrue(markdown.contains("第一行\n第二行"))

        val (txt, txtExt) = OfficeExtraCodec.odfExtract(odt, isSpreadsheet = false, targetToken = "txt")
        assertEquals("txt", txtExt)
        assertTrue(txt.contains("标题"))
        assertTrue(txt.contains("正文段落"))
        assertFalse(txt.contains("# 标题"))

        try {
            OfficeExtraCodec.odfExtract(odt, isSpreadsheet = false, targetToken = "csv")
            fail("文字文档导出 CSV 应抛出 IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("CSV"))
        }
    }

    @Test
    fun odsExtractsRepeatedCellsToCsvAndTxt() {
        val content = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0">
  <office:body>
    <office:spreadsheet>
      <table:table table:name="Sheet1">
        <table:table-row>
          <table:table-cell><text:p>姓名</text:p></table:table-cell>
          <table:table-cell><text:p>A,B</text:p></table:table-cell>
        </table:table-row>
        <table:table-row>
          <table:table-cell table:number-columns-repeated="2"><text:p>重复</text:p></table:table-cell>
          <table:table-cell><text:p>末</text:p></table:table-cell>
        </table:table-row>
        <table:table-row>
          <table:table-cell/>
        </table:table-row>
      </table:table>
    </office:spreadsheet>
  </office:body>
</office:document-content>"""
        val ods = zipOf(mapOf("content.xml" to content))

        val (csv, csvExt) = OfficeExtraCodec.odfExtract(ods, isSpreadsheet = true, targetToken = "csv")
        assertEquals("csv", csvExt)
        assertEquals("姓名,\"A,B\"\n重复,重复,末", csv)
        assertEquals(2, csv.lines().size)

        val (txt, txtExt) = OfficeExtraCodec.odfExtract(ods, isSpreadsheet = true, targetToken = "txt")
        assertEquals("txt", txtExt)
        assertEquals("姓名\tA,B\n重复\t重复\t末", txt)
    }

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun psdHeader(channels: Int, width: Int, height: Int, compression: Int): ByteArrayOutputStream {
        val out = ByteArrayOutputStream()
        out.write("8BPS".toByteArray(Charsets.US_ASCII))
        writeU16(out, 1) // version
        repeat(6) { out.write(0) } // reserved
        writeU16(out, channels)
        writeU32(out, height)
        writeU32(out, width)
        writeU16(out, 8) // depth
        writeU16(out, 3) // color mode: RGB
        writeU32(out, 0) // color mode data length
        writeU32(out, 0) // image resources length
        writeU32(out, 0) // layer and mask info length
        writeU16(out, compression)
        return out
    }

    @Test
    fun psdRawRleAndPngRoundTrip() {
        val red = 0xFFFF0000.toInt()
        val green = 0xFF00FF00.toInt()
        val blue = 0xFF0000FF.toInt()
        val white = 0xFFFFFFFF.toInt()
        val expected = intArrayOf(red, green, blue, white)

        val rPlane = intArrayOf(255, 0, 0, 255)
        val gPlane = intArrayOf(0, 255, 0, 255)
        val bPlane = intArrayOf(0, 0, 255, 255)
        val planes = listOf(rPlane, gPlane, bPlane)

        // Raw PSD
        val rawOut = psdHeader(3, 2, 2, 0)
        for (plane in planes) {
            for (value in plane) rawOut.write(value)
        }
        val rawImage = PsdCodec.parseComposite(rawOut.toByteArray())
        assertEquals(2, rawImage.width)
        assertEquals(2, rawImage.height)
        assertArrayEquals(expected, rawImage.argb)

        // RLE PSD: literal packets, each row = header(1) + 2 bytes = 3 bytes
        val rleOut = psdHeader(3, 2, 2, 1)
        repeat(6) { writeU16(rleOut, 3) } // channels * height row byte counts
        for (plane in planes) {
            for (y in 0 until 2) {
                rleOut.write(1) // literal packet of 2 bytes (n + 1 = 2)
                rleOut.write(plane[y * 2])
                rleOut.write(plane[y * 2 + 1])
            }
        }
        val rleImage = PsdCodec.parseComposite(rleOut.toByteArray())
        assertEquals(2, rleImage.width)
        assertEquals(2, rleImage.height)
        assertArrayEquals(expected, rleImage.argb)

        // PNG round-trip through ImageIO
        val png = PngCodec.encodeRgba(rawImage.width, rawImage.height, rawImage.argb)
        val decoded = ImageIO.read(ByteArrayInputStream(png))
        assertNotNull("PNG 应可被 ImageIO 解码", decoded)
        val img = decoded ?: error("PNG 解码失败")
        assertEquals(2, img.width)
        assertEquals(2, img.height)
        for (y in 0 until 2) {
            for (x in 0 until 2) {
                val expectedPixel = expected[y * 2 + x]
                val actualPixel = img.getRGB(x, y)
                assertEquals(expectedPixel, actualPixel)
            }
        }
    }
}
