package com.yule.morph.conversion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleAndOfficeTest {
    @Test
    fun srtToAssAndBackPreservesTimesAndText() {
        val srt = """
            1
            00:00:01,500 --> 00:00:03,250
            Hello world

            2
            00:00:04,000 --> 00:00:05,600
            {\pos(10,20)}中文第二行<i>斜体</i>
        """.trimIndent()

        val parsed = SubtitleCodec.parse(srt, SubtitleFormat.SRT)
        assertEquals(2, parsed.size)
        assertEquals(1500L, parsed[0].startMs)
        assertEquals(3250L, parsed[0].endMs)

        val ass = SubtitleCodec.serialize(parsed, SubtitleFormat.ASS, stripTags = true)
        assertTrue(ass.contains("Dialogue: 0,0:00:01.50,0:00:03.25"))
        assertTrue(ass.contains("中文第二行斜体"))

        val reparsed = SubtitleCodec.parse(ass, SubtitleFormat.ASS)
        assertEquals(2, reparsed.size)
        assertEquals(1500L, reparsed[0].startMs)
        assertEquals("中文第二行斜体", reparsed[1].text)
    }

    @Test
    fun webVttPositionSettingsAreIgnored() {
        val vtt = """
            WEBVTT

            cue-1
            00:01.500 --> 00:03.000 position:10% align:left
            Line A
            Line B
        """.trimIndent()
        val cues = SubtitleCodec.parse(vtt, SubtitleFormat.VTT)
        assertEquals(1, cues.size)
        assertEquals(1500L, cues[0].startMs)
        assertEquals("Line A\nLine B", cues[0].text)
        val srt = SubtitleCodec.serialize(cues, SubtitleFormat.SRT)
        assertTrue(srt.contains("00:00:01,500 --> 00:00:03,000"))
    }

    @Test
    fun multiTagLrcExpandsIntoMultipleCues() {
        val lrc = "[00:01.00][00:05.00]副歌第一句\n[00:02.50]第二句"
        val cues = SubtitleCodec.parse(lrc, SubtitleFormat.LRC)
        assertEquals(3, cues.size)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(5000L, cues[1].startMs)
        assertEquals(2500L, cues[2].startMs)
        val out = SubtitleCodec.serialize(cues, SubtitleFormat.LRC)
        assertTrue(out.contains("[00:01.00]副歌第一句"))
    }

    @Test
    fun csvRoundTripsThroughXlsxIncludingQuotesAndChinese() {
        val csv = "姓名,备注,数量\n张三,\"你好, 世界\",42\n李四,\"换行\n测试\",7"
        val xlsx = OfficeTextCodec.csvToXlsx(csv, sheetName = "测试表")
        assertEquals(SourceFormat.XLSX, FormatDetector.detect(xlsx, "out.bin").format)

        val sheets = OfficeTextCodec.xlsxToCsvSheets(xlsx)
        assertEquals(1, sheets.size)
        assertEquals("测试表", sheets[0].first)
        assertEquals(csv + "\n", sheets[0].second)
    }

    @Test
    fun tsvDelimiterAutoDetectedAndCsvOutputHasBom() {
        val tsv = "A\tB\tC\n1\t2\t3"
        assertEquals('\t', OfficeTextCodec.detectDelimiter(tsv))
        val withBom = OfficeTextCodec.toUtf8CsvBytes(tsv)
        assertEquals(0xEF.toByte(), withBom[0])
        assertEquals(0xBB.toByte(), withBom[1])
        assertEquals(0xBF.toByte(), withBom[2])
    }

    @Test
    fun pageRangeParserHandlesRangesAndRejectsOverflow() {
        assertEquals(listOf(0, 1, 2, 4, 7), PageRangeParser.parse("1-3, 5, 8", 10))
        assertEquals(listOf(0, 2, 4), PageRangeParser.parse("5, 3, 1", 10))
        try {
            PageRangeParser.parse("1-11", 10)
            throw AssertionError("Expected out-of-range exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("超出"))
        }
    }
}
