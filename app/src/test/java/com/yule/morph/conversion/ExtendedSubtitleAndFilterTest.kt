package com.yule.morph.conversion

import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.PdfParams
import com.yule.morph.job.formatFilterTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtendedSubtitleAndFilterTest {
    @Test
    fun smiRoundTripUsesEmptySyncForEndTiming() {
        val smi = """
            <SAMI><BODY>
            <SYNC Start=1000><P>你好<br>第二行</P>
            <SYNC Start=2500><P>&nbsp;</P>
            <SYNC Start=4000><P>下一句</P>
            </BODY></SAMI>
        """.trimIndent()
        val cues = SubtitleCodec.parse(smi, SubtitleFormat.SMI)
        assertEquals(2, cues.size)
        assertEquals("你好\n第二行", cues[0].text)
        assertEquals(2500L, cues[0].endMs) // cleared by the empty &nbsp; sync block, not next speech

        val back = SubtitleCodec.serialize(cues, SubtitleFormat.SMI, stripTags = true)
        val reparsed = SubtitleCodec.parse(back, SubtitleFormat.SMI)
        assertEquals(2, reparsed.size)
        assertEquals("下一句", reparsed[1].text)
    }

    @Test
    fun ttmlRoundTripPreservesTimesAndBreaks() {
        val ttml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xml:lang="zh"><body><div>
            <p begin="00:00:01.200" end="00:00:03.500">Hello<br/>World</p>
            <p begin="00:00:04.000" dur="2s">Second</p>
            </div></body></tt>
        """.trimIndent()
        assertEquals(SourceFormat.TTML, FormatDetector.detect(ttml.toByteArray(), "sub.xml").format)
        val cues = SubtitleCodec.parse(ttml, SubtitleFormat.TTML)
        val t1 = SubtitleCodec.parseTtmlTime("00:00:01.200")
        val t2 = SubtitleCodec.parseTtmlTime("00:00:04.000")
        val domCount = runCatching {
            val f = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            f.isNamespaceAware = true
            val d = f.newDocumentBuilder().parse(java.io.ByteArrayInputStream(ttml.toByteArray()))
            d.getElementsByTagNameNS("*", "p").length
        }.getOrDefault(-1)
        assertEquals("TTML parsed cues=$cues, t1=$t1, t2=$t2, domNsP=$domCount", 2, cues.size)
        assertEquals(1200L, cues[0].startMs)
        assertEquals(3500L, cues[0].endMs)
        assertEquals(6000L, cues[1].endMs) // begin + dur=2s

        val srt = SubtitleCodec.serialize(cues, SubtitleFormat.SRT)
        assertTrue(srt.contains("00:00:01,200 --> 00:00:03,500"))
        assertEquals(2, SubtitleCodec.parse(srt, SubtitleFormat.SRT).size)
    }

    @Test
    fun taskFormatFilterTagCoversDifferentTargets() {
        val t1 = ConversionTask(
            mode = ConversionMode.AUDIO, inputs = emptyList(), outputBaseName = "a",
            audioParams = com.yule.morph.job.AudioParams(AudioOutputFormat.FLAC)
        )
        assertEquals("FLAC", t1.formatFilterTag())

        val t2 = ConversionTask(
            mode = ConversionMode.PDF_TO_IMAGES, inputs = emptyList(), outputBaseName = "b",
            targetToken = "jpg", pdfParams = PdfParams(saveAsZip = false)
        )
        assertEquals("JPG", t2.formatFilterTag())

        val t3 = ConversionTask(mode = ConversionMode.ARCHIVE_PACK, inputs = emptyList(), outputBaseName = "c", targetToken = "7z")
        assertEquals("7Z", t3.formatFilterTag())

        val t4 = ConversionTask(mode = ConversionMode.PALETTE, inputs = emptyList(), outputBaseName = "d", targetToken = "swatch")
        assertEquals("色卡", t4.formatFilterTag())
    }

    @Test
    fun catalogContainsAndSearchesSecondBatchTools() {
        assertTrue(TargetCatalog.search("压缩").any { it.mode == ConversionMode.ARCHIVE_PACK || it.mode == ConversionMode.ARCHIVE_EXTRACT })
        assertTrue(TargetCatalog.search("epub").any { it.mode == ConversionMode.EBOOK })
        assertTrue(TargetCatalog.search("色卡").any { it.id == "palette_swatch" })
        assertTrue(TargetCatalog.search("yaml").any { it.targetToken == "yaml" || it.targetToken == "json" })
        assertTrue(TargetCatalog.search("smi").any { it.targetToken == "smi" })

        // Per-file whitelist compatibility works independently of mode
        val mdHtml = TargetCatalog.byId("md_html")!!
        assertTrue(TargetCatalog.isCompatible(mdHtml, SourceFormat.MARKDOWN))
        assertTrue(!TargetCatalog.isCompatible(mdHtml, SourceFormat.HTML))
    }
}
