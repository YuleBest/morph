package com.yule.morph.conversion

import com.yule.morph.job.AudioParams
import com.yule.morph.job.GifParams
import com.yule.morph.job.ImageParams

object FfmpegCommandBuilder {
    private fun prefix(binaryPath: String): MutableList<String> = mutableListOf(
        binaryPath,
        "-y",
        "-hide_banner",
        "-loglevel",
        "error",
        "-nostdin",
        "-progress",
        "pipe:1",
        "-nostats"
    )

    fun buildAudio(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        params: AudioParams
    ): List<String> {
        val args = prefix(binaryPath)
        args += listOf(
            "-i", inputPath,
            "-map", "0:a:0",
            "-vn",
            "-map_metadata", "0",
            "-c:a", params.format.codecName
        )
        params.effectiveBitrate?.let { args += listOf("-b:a", it) }
        params.sampleRate?.takeIf { it > 0 }?.let { args += listOf("-ar", it.toString()) }
        params.channels?.takeIf { it > 0 }?.let { args += listOf("-ac", it.toString()) }
        if (params.format == AudioOutputFormat.MP3) {
            args += listOf("-id3v2_version", "3")
        }
        params.format.containerName?.let { args += listOf("-f", it) }
        args += outputPath
        return args
    }

    fun buildStaticImage(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        params: ImageParams,
        targetWidth: Int? = null,
        targetHeight: Int? = null,
        scaleOverride: String? = null
    ): List<String> {
        require(params.format != ImageOutputFormat.ICO) { "ICO 应通过多尺寸渲染器生成" }
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:v:0", "-frames:v", "1")

        val w = targetWidth
        val h = targetHeight
        val scaleFilter: String? = when {
            scaleOverride != null -> scaleOverride
            w != null && h != null && params.format == ImageOutputFormat.JPG ->
                "scale=${ImageMath.evenPositive(w)}:${ImageMath.evenPositive(h)}:flags=lanczos"
            w != null && h != null ->
                "scale=${w.coerceAtLeast(1)}:${h.coerceAtLeast(1)}:flags=lanczos"
            else -> null
        }
        scaleFilter?.let { args += listOf("-vf", it) }

        when (params.format) {
            ImageOutputFormat.JPG -> args += listOf(
                "-c:v", "mjpeg",
                "-q:v", ImageMath.jpegQualityToQscale(params.quality).toString(),
                "-pix_fmt", "yuv420p"
            )
            ImageOutputFormat.PNG -> args += listOf(
                "-c:v", "png",
                "-compression_level", "6"
            )
            ImageOutputFormat.WEBP -> args += listOf(
                "-c:v", "libwebp",
                "-quality", params.quality.coerceIn(1, 100).toString(),
                "-compression_level", "4"
            )
            ImageOutputFormat.BMP -> args += listOf(
                "-c:v", "bmp",
                "-pix_fmt", "bgr24"
            )
            ImageOutputFormat.TIFF -> args += listOf(
                "-c:v", "tiff",
                "-compression_algo", "lzw"
            )
            ImageOutputFormat.ICO -> error("Unreachable")
        }
        args += outputPath
        return args
    }

    fun buildGifToWebp(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        params: ImageParams,
        targetWidth: Int? = null,
        targetHeight: Int? = null
    ): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:v:0")
        if (targetWidth != null && targetHeight != null) {
            args += listOf("-vf", "scale=${targetWidth}:${targetHeight}:flags=lanczos")
        }
        args += listOf(
            "-c:v", "libwebp_anim",
            "-quality", params.quality.coerceIn(1, 100).toString(),
            "-compression_level", "4",
            "-loop", "0",
            "-f", "webp",
            outputPath
        )
        return args
    }

    fun buildGifToPngFrames(
        binaryPath: String,
        inputPath: String,
        framePatternPath: String,
        jpegQuality: Int? = null
    ): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:v:0", "-fps_mode", "passthrough")
        if (jpegQuality != null) {
            args += listOf(
                "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2",
                "-c:v", "mjpeg",
                "-q:v", ImageMath.jpegQualityToQscale(jpegQuality).toString(),
                "-pix_fmt", "yuv420p"
            )
        } else {
            args += listOf("-c:v", "png", "-compression_level", "6")
        }
        args += framePatternPath
        return args
    }

    /**
     * Uses concat demuxer durations + palettegen/paletteuse for high-quality GIF output.
     * Filter chain intentionally avoids commas inside filter function arguments.
     */
    fun buildImagesToGif(
        binaryPath: String,
        concatFilePath: String,
        outputPath: String,
        params: GifParams,
        targetWidth: Int? = null,
        targetHeight: Int? = null
    ): List<String> {
        val fps = params.fps.coerceIn(1, 50)
        val scalePart = if (targetWidth != null && targetHeight != null) {
            "scale=${targetWidth}:${targetHeight}:flags=lanczos,"
        } else {
            ""
        }
        val filterComplex =
            "[0:v]${scalePart}fps=$fps,split[s0][s1];" +
                "[s0]palettegen=max_colors=256:stats_mode=full[p];" +
                "[s1][p]paletteuse[v]"

        val args = prefix(binaryPath)
        args += listOf(
            "-f", "concat",
            "-safe", "0",
            "-i", concatFilePath,
            "-filter_complex", filterComplex,
            "-map", "[v]",
            "-loop", if (params.loopForever) "0" else "-1",
            "-f", "gif",
            outputPath
        )
        return args
    }

    /** Builds concat demuxer list content with per-image duration in seconds. */
    fun buildConcatListFile(imagePaths: List<String>, frameDurationSeconds: Double): String {
        require(imagePaths.isNotEmpty()) { "Concat list must not be empty" }
        require(frameDurationSeconds > 0.0) { "Frame duration must be positive" }
        val sb = StringBuilder()
        for (path in imagePaths) {
            sb.append("file '").append(escapeConcatPath(path)).append("'\n")
            sb.append("duration ").append(frameDurationSeconds).append('\n')
        }
        // Concat demuxer needs the last file repeated to honor its duration.
        sb.append("file '").append(escapeConcatPath(imagePaths.last())).append("'\n")
        return sb.toString()
    }

    private fun escapeConcatPath(path: String): String = path.replace("'", "'\\''")
}
