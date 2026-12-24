package com.yule.morph.conversion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecAndMathTest {
    @Test
    fun fitWithinNeverUpscalesByDefaultAndPreservesAspect() {
        assertEquals(1000 to 500, ImageMath.fitWithin(2000, 1000, 1000))
        assertEquals(2000 to 1000, ImageMath.fitWithin(2000, 1000, 4000))
        val (w, h) = ImageMath.fitWithin(3000, 2000, 1000)
        assertEquals(1000, w)
        assertEquals(667, h)
    }

    @Test
    fun icoPacksHeadersOffsetsAnd256Sentinel() {
        val png1 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2)
        val png2 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 3, 4, 5)
        val packed = IcoCodec.pack(listOf(png1, png2), listOf(16, 256))

        // Header: reserved 0, type 1, count 2
        assertEquals(0x00.toByte(), packed[0])
        assertEquals(1, packed[2].toInt())
        assertEquals(2, packed[4].toInt())

        val e0 = IcoCodec.readDirectoryEntry(packed, 0)
        val e1 = IcoCodec.readDirectoryEntry(packed, 1)
        assertEquals(16, e0[0])
        assertEquals(png1.size, e0[2])
        assertEquals(38, e0[3]) // 6 + 32
        assertEquals(0, e1[0])  // 256 encoded as 0 byte
        assertEquals(png2.size, e1[2])
        assertEquals(38 + png1.size, e1[3])

        assertEquals(png2.last(), packed[packed.size - 1])
    }

    @Test
    fun ffmpegProgressParsesMicrosecondsAndEndMarker() {
        var p = FfmpegProgress()
        val lines = listOf(
            "frame= 10",
            "out_time_us=1250000",
            "out_time_ms=1250000",
            "speed= 2.5x",
            "progress=continue"
        )
        lines.forEach { p = FfmpegProgressParser.parseLine(it, p) }
        assertEquals(1250000L, p.outTimeUs)
        assertEquals(2.5, p.speed ?: 0.0, 0.0001)
        assertTrue(!p.isEnd)
        assertEquals(0.5f, FfmpegProgressParser.fraction(2_500_000L, p.outTimeUs) ?: 0f, 0.001f)
        assertNull(FfmpegProgressParser.fraction(null, p.outTimeUs))
        assertEquals(0.99f, FfmpegProgressParser.fraction(1_000_000L, 5_000_000L) ?: 0f, 0.0001f)

        p = FfmpegProgressParser.parseLine("progress=end", p)
        assertTrue(p.isEnd)
    }

    @Test
    fun negativeInitialOutTimeIsClampedToZero() {
        val p = FfmpegProgressParser.parseLine("out_time_ms=-1048576")
        assertEquals(0L, p.outTimeUs)
    }

    @Test
    fun outputNamingSanitizesIllegalCharsAndNumbersCollisions() {
        assertEquals("my_song", OutputNaming.sanitizeBaseName("my/song"))
        assertEquals("morph_output", OutputNaming.sanitizeBaseName("..."))
        assertEquals("song.mp3", OutputNaming.candidateName("song", "mp3", 0))
        assertEquals("song (1).mp3", OutputNaming.candidateName("song", "mp3", 1))
        assertEquals("song (1).MP3", OutputNaming.candidateName("song", ".MP3", 1))
    }

    @Test
    fun trimTaskHistoryKeepsAllActiveAndCapsInactive() {
        val active = (1..3).map { idx ->
            com.yule.morph.job.ConversionTask(
                id = "active_$idx",
                mode = com.yule.morph.job.ConversionMode.AUDIO,
                inputs = emptyList(),
                outputBaseName = "a$idx",
                status = com.yule.morph.job.JobStatus.QUEUED
            )
        }
        val finished = (1..20).map { idx ->
            com.yule.morph.job.ConversionTask(
                id = "done_$idx",
                mode = com.yule.morph.job.ConversionMode.AUDIO,
                inputs = emptyList(),
                outputBaseName = "f$idx",
                status = com.yule.morph.job.JobStatus.SUCCEEDED,
                finishedAt = idx.toLong()
            )
        }
        val trimmed = com.yule.morph.job.trimTaskHistory(active + finished, maxInactive = 5)
        assertEquals(8, trimmed.size)
        assertTrue(trimmed.take(3).all { it.isActive })
        assertEquals("done_20", trimmed[3].id)
    }
}
