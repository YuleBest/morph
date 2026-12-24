package com.yule.morph.conversion

import com.yule.morph.ui.screens.HOME_TOOL_GROUPS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchFourIntegrationTest {
    @Test
    fun newAudioFormatsBuildCorrectFfmpegFlags() {
        val mulaw = AudioOutputFormat.WAV_MULAW
        val cmdMulaw = FfmpegCommandBuilder.buildAudio("/bin/ff", "in.mp3", "out.wav", com.yule.morph.job.AudioParams(format = mulaw))
        assertTrue(cmdMulaw.contains("pcm_mulaw") && cmdMulaw.contains("8000") && cmdMulaw.contains("-ac"))
        assertEquals("8000", cmdMulaw[cmdMulaw.indexOf("-ar") + 1])
        assertEquals("1", cmdMulaw[cmdMulaw.indexOf("-ac") + 1])

        val caf = AudioOutputFormat.CAF
        val cmdCaf = FfmpegCommandBuilder.buildAudio("/bin/ff", "in.wav", "out.caf", com.yule.morph.job.AudioParams(format = caf))
        assertTrue(cmdCaf.contains("pcm_s16le") && cmdCaf.contains("caf"))

        val au = AudioOutputFormat.AU
        val cmdAu = FfmpegCommandBuilder.buildAudio("/bin/ff", "in.wav", "out.au", com.yule.morph.job.AudioParams(format = au))
        assertTrue(cmdAu.contains("pcm_s16be"))
    }

    @Test
    fun netpbmAndJp2ImageCommandsUseNativeEncoders() {
        val expected = mapOf(
            ImageOutputFormat.PPM to "ppm",
            ImageOutputFormat.PGM to "pgm",
            ImageOutputFormat.PBM to "pbm",
            ImageOutputFormat.PAM to "pam",
            ImageOutputFormat.JP2 to "jpeg2000"
        )
        for ((fmt, codec) in expected) {
            val cmd = FfmpegCommandBuilder.buildStaticImage(
                "/bin/ff", "in.png", "out.${fmt.extension}", com.yule.morph.job.ImageParams(format = fmt)
            )
            assertEquals("codec mismatch for $fmt", codec, cmd[cmd.indexOf("-c:v") + 1])
        }
    }

    @Test
    fun audioFilterGraphCommandIncludesFiltersAndCodec() {
        val cmd = FfmpegCommandBuilder.buildAudioFilterGraph(
            "/bin/ff", "in.wav", "out.mp3", AudioOutputFormat.MP3, filterGraph = "loudnorm=I=-16:TP=-1.5:LRA=11"
        )
        assertTrue(cmd.contains("-af") && cmd.any { it.contains("loudnorm=I=-16") })
        assertEquals("libmp3lame", cmd[cmd.indexOf("-c:a") + 1])
    }

    @Test
    fun microDvdIntegratesIntoSubtitleMatrix() {
        assertEquals(SubtitleFormat.MICRODVD, SubtitleCodec.parseFormatToken("sub"))
        val raw = "{0}{50}Hello|World\n{50}{100}Second\n"
        assertEquals(SourceFormat.MICRODVD, FormatDetector.detect(raw.toByteArray(), "movie.sub").format)

        val cues = SubtitleCodec.parse(raw, SubtitleFormat.MICRODVD, fps = 25.0)
        assertEquals(2, cues.size)
        assertEquals(2000L, cues[0].endMs)
        assertEquals("Hello\nWorld", cues[0].text)

        val srtText = SubtitleCodec.serialize(cues, SubtitleFormat.SRT, true, fps = 25.0)
        assertTrue(srtText.contains("00:00:02,000"))
        val subBack = SubtitleCodec.serialize(cues, SubtitleFormat.MICRODVD, true, fps = 25.0)
        assertTrue(subBack.contains("{0}{50}"))
        assertEquals(cues, SubtitleCodec.parse(subBack, SubtitleFormat.MICRODVD, fps = 25.0))

        val subPreset = TargetCatalog.byId("subtitle_sub")!!
        assertTrue(TargetCatalog.isCompatible(subPreset, SourceFormat.MICRODVD))
        assertTrue(TargetCatalog.isCompatible(subPreset, SourceFormat.SRT))
        val srtPreset = TargetCatalog.byId("subtitle_srt")!!
        assertTrue("MicroDVD must be compatible with existing subtitle presets", TargetCatalog.isCompatible(srtPreset, SourceFormat.MICRODVD))
    }

    @Test
    fun newSourceFormatDetectionRulesWork() {
        // TTF header: 00 01 00 00 numTables=0x0010
        val ttfHead = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x10, 0, 0, 0, 0, 0, 0)
        assertEquals(SourceFormat.TTF, FormatDetector.detect(ttfHead, "font.ttf").format)
        val woffHead = "wOFF".toByteArray(Charsets.US_ASCII) + ByteArray(20)
        assertEquals(SourceFormat.WOFF, FormatDetector.detect(woffHead, "font.woff").format)

        val ini = "[server]\nhost=127.0.0.1\nport=8080\n".toByteArray()
        assertEquals(SourceFormat.INI, FormatDetector.detect(ini, "app.ini").format)

        val mhtml = "MIME-Version: 1.0\r\nContent-Type: multipart/related; boundary=\"abc\"\r\n\r\n--abc--".toByteArray()
        assertEquals(SourceFormat.MHTML, FormatDetector.detect(mhtml, "page.mht").format)

        val rarHead = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0, 0, 0, 0) + ByteArray(16)
        assertEquals(SourceFormat.CBR, FormatDetector.detect(rarHead, "comic.cbr").format)
        assertEquals(SourceFormat.RAR, FormatDetector.detect(rarHead, "normal.rar").format)

        val sevenHead = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C) + ByteArray(16)
        assertEquals(SourceFormat.CB7, FormatDetector.detect(sevenHead, "comic.cb7").format)
        assertEquals(SourceFormat.SEVEN_ZIP, FormatDetector.detect(sevenHead, "normal.7z").format)
    }

    @Test
    fun allPresetsAndHomeEntriesResolveAndHaveUniqueIds() {
        val all = TargetCatalog.all
        assertTrue("Expected >= 150 target presets, got ${all.size}", all.size >= 150)
        assertEquals(all.size, all.distinctBy { it.id }.size)

        val homeEntries = HOME_TOOL_GROUPS.flatMap { it.items }
        assertEquals("Home entry titles must be unique for favorites", homeEntries.size, homeEntries.map { it.title }.toSet().size)
        for (entry in homeEntries) {
            assertTrue("Missing preset ${entry.presetId} for ${entry.title}", TargetCatalog.byId(entry.presetId) != null)
        }
        // Locked layout blocks still work
        assertFalse(TargetCatalog.isCompatible(TargetCatalog.byId("psd_png")!!, SourceFormat.PDF))
        assertTrue(TargetCatalog.isCompatible(TargetCatalog.byId("psd_png")!!, SourceFormat.PSD))
    }
}
