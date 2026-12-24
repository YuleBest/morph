package com.yule.morph.conversion

import com.yule.morph.job.AudioParams
import com.yule.morph.job.GifParams
import com.yule.morph.job.ImageParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FfmpegCommandBuilderTest {
    private val bin = "/data/app/com.yule.morph/lib/arm64/libffmpeg_exec.so"

    @Test
    fun mp3CommandIncludesLameBitrateMapAndId3() {
        val cmd = FfmpegCommandBuilder.buildAudio(
            binaryPath = bin,
            inputPath = "/tmp/input with space.m4a",
            outputPath = "/tmp/out.mp3",
            params = AudioParams(format = AudioOutputFormat.MP3, bitrate = "320k", sampleRate = 44100, channels = 2)
        )
        assertEquals(bin, cmd.first())
        assertEquals("/tmp/out.mp3", cmd.last())
        assertTrue(cmd.windowed(2).any { it[0] == "-c:a" && it[1] == "libmp3lame" })
        assertTrue(cmd.windowed(2).any { it[0] == "-b:a" && it[1] == "320k" })
        assertTrue(cmd.windowed(2).any { it[0] == "-ar" && it[1] == "44100" })
        assertTrue(cmd.windowed(2).any { it[0] == "-ac" && it[1] == "2" })
        assertTrue(cmd.contains("-vn"))
        assertTrue(cmd.windowed(2).any { it[0] == "-map" && it[1] == "0:a:0" })
        assertEquals("/tmp/input with space.m4a", cmd[cmd.indexOf("-i") + 1])
    }

    @Test
    fun losslessFlacOmitsBitrateEvenIfUserSupplied() {
        val cmd = FfmpegCommandBuilder.buildAudio(
            binaryPath = bin,
            inputPath = "in.mp3",
            outputPath = "out.flac",
            params = AudioParams(format = AudioOutputFormat.FLAC, bitrate = "320k")
        )
        assertFalse(cmd.contains("-b:a"))
        assertTrue(cmd.windowed(2).any { it[0] == "-c:a" && it[1] == "flac" })
    }

    @Test
    fun opusAndM4aPassExplicitContainers() {
        val opus = FfmpegCommandBuilder.buildAudio(
            bin, "a.wav", "a.opus", AudioParams(format = AudioOutputFormat.OPUS)
        )
        assertTrue(opus.windowed(2).any { it[0] == "-f" && it[1] == "opus" })
        val m4a = FfmpegCommandBuilder.buildAudio(
            bin, "a.wav", "a.m4a", AudioParams(format = AudioOutputFormat.M4A)
        )
        assertTrue(m4a.windowed(2).any { it[0] == "-f" && it[1] == "ipod" })
    }

    @Test
    fun jpegUsesEvenDimensionsAndValidQscaleRange() {
        for (q in listOf(1, 50, 100)) {
            val cmd = FfmpegCommandBuilder.buildStaticImage(
                bin, "in.png", "out.jpg",
                params = ImageParams(format = ImageOutputFormat.JPG, quality = q),
                targetWidth = 801,
                targetHeight = 601
            )
            val vfIndex = cmd.indexOf("-vf")
            assertTrue(cmd[vfIndex + 1].startsWith("scale=800:600:"))
            val qscale = cmd[cmd.indexOf("-q:v") + 1].toInt()
            assertTrue(qscale in 2..31)
        }
    }

    @Test
    fun tiffUsesLzwCompressionAndBmpIs24Bit() {
        val tiff = FfmpegCommandBuilder.buildStaticImage(
            bin, "in.png", "out.tiff", ImageParams(format = ImageOutputFormat.TIFF)
        )
        assertTrue(tiff.windowed(2).any { it[0] == "-c:v" && it[1] == "tiff" })
        assertTrue(tiff.windowed(2).any { it[0] == "-compression_algo" && it[1] == "lzw" })

        val bmp = FfmpegCommandBuilder.buildStaticImage(
            bin, "in.png", "out.bmp", ImageParams(format = ImageOutputFormat.BMP)
        )
        assertTrue(bmp.windowed(2).any { it[0] == "-c:v" && it[1] == "bmp" })
        assertTrue(bmp.windowed(2).any { it[0] == "-pix_fmt" && it[1] == "bgr24" })
    }

    @Test
    fun gifFrameExtractionUsesPassthroughFpsMode() {
        val png = FfmpegCommandBuilder.buildGifToPngFrames(bin, "in.gif", "/tmp/frames/frame_%04d.png")
        assertTrue(png.windowed(2).any { it[0] == "-fps_mode" && it[1] == "passthrough" })
        assertFalse(png.contains("-vsync"))
        assertEquals("/tmp/frames/frame_%04d.png", png.last())
    }

    @Test
    fun extraImageEncodersMapToVerifiedFfmpegNames() {
        val cases = mapOf(
            ImageOutputFormat.TGA to "targa",
            ImageOutputFormat.PCX to "pcx",
            ImageOutputFormat.QOI to "qoi",
            ImageOutputFormat.SGI to "sgi"
        )
        for ((format, codec) in cases) {
            val cmd = FfmpegCommandBuilder.buildStaticImage(bin, "in.png", "out.${format.extension}", ImageParams(format = format))
            assertTrue(cmd.windowed(2).any { it[0] == "-c:v" && it[1] == codec })
        }
    }

    @Test
    fun videoToGifAndFramesBuildersUseSafeFilters() {
        val gif = FfmpegCommandBuilder.buildVideoToGif(
            bin, "in.mp4", "out.gif",
            com.yule.morph.job.VideoMediaParams(fps = 10, maxDimension = 480)
        )
        assertTrue(gif[gif.indexOf("-filter_complex") + 1].contains("fps=10"))
        assertTrue(gif.windowed(2).any { it[0] == "-f" && it[1] == "gif" })

        val frames = FfmpegCommandBuilder.buildVideoToFrames(
            bin, "in.mp4", "/tmp/f_%04d.png",
            com.yule.morph.job.VideoMediaParams(extractFps = "1/2", frameJpeg = false)
        )
        assertTrue(frames.contains("fps=1/2"))
        assertTrue(frames.windowed(2).any { it[0] == "-c:v" && it[1] == "png" })
    }

    @Test
    fun apngCommandsUseApngCodecAndPlaysOption() {
        val apng = FfmpegCommandBuilder.buildGifToApng(bin, "in.gif", "out.png", 720, true)
        assertTrue(apng.windowed(2).any { it[0] == "-c:v" && it[1] == "apng" })
        assertTrue(apng.windowed(2).any { it[0] == "-plays" && it[1] == "0" })
        assertTrue(apng.windowed(2).any { it[0] == "-f" && it[1] == "apng" })
    }

    @Test
    fun gifToWebpUsesAnimatedEncoderAndWebpContainer() {
        val cmd = FfmpegCommandBuilder.buildGifToWebp(bin, "in.gif", "out.webp", ImageParams(quality = 80))
        assertTrue(cmd.windowed(2).any { it[0] == "-c:v" && it[1] == "libwebp_anim" })
        assertTrue(cmd.windowed(2).any { it[0] == "-f" && it[1] == "webp" })
    }

    @Test
    fun imagesToGifFilterHasNoUnescapedCommasInsideExpressions() {
        val cmd = FfmpegCommandBuilder.buildImagesToGif(
            binaryPath = bin,
            concatFilePath = "/tmp/list.txt",
            outputPath = "/tmp/out.gif",
            params = GifParams(fps = 15, loopForever = true),
            targetWidth = 640,
            targetHeight = 360
        )
        val filter = cmd[cmd.indexOf("-filter_complex") + 1]
        assertTrue(filter.contains("palettegen"))
        assertTrue(filter.contains("paletteuse"))
        assertTrue(cmd.contains("[v]"))
        assertTrue(cmd.windowed(2).any { it[0] == "-loop" && it[1] == "0" })
        // fps=15 has no commas inside arguments; only separators exist
        assertTrue(filter.contains("fps=15,split"))
    }

    @Test
    fun concatListEscapesSingleQuotesAndRepeatsLastFile() {
        val text = FfmpegCommandBuilder.buildConcatListFile(listOf("/tmp/a.png", "/tmp/it's.png"), 0.5)
        val lines = text.lines().filter { it.isNotBlank() }
        assertEquals(5, lines.size)
        assertEquals("file '/tmp/it'\\''s.png'", lines[2])
        assertEquals("file '/tmp/it'\\''s.png'", lines.last())
    }
}
