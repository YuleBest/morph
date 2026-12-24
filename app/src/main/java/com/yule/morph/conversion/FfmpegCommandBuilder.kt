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
        if (params.format.codecName == "pcm_mulaw" || params.format.codecName == "pcm_alaw") {
            args += listOf("-ar", "8000", "-ac", "1")
        } else {
            params.sampleRate?.takeIf { it > 0 }?.let { args += listOf("-ar", it.toString()) }
            params.channels?.takeIf { it > 0 }?.let { args += listOf("-ac", it.toString()) }
        }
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
            ImageOutputFormat.TGA -> args += listOf("-c:v", "targa")
            ImageOutputFormat.PCX -> args += listOf("-c:v", "pcx")
            ImageOutputFormat.QOI -> args += listOf("-c:v", "qoi")
            ImageOutputFormat.SGI -> args += listOf("-c:v", "sgi")
            ImageOutputFormat.PPM -> args += listOf("-c:v", "ppm", "-pix_fmt", "rgb24")
            ImageOutputFormat.PGM -> args += listOf("-c:v", "pgm", "-pix_fmt", "gray")
            ImageOutputFormat.PBM -> args += listOf("-c:v", "pbm", "-pix_fmt", "monow")
            ImageOutputFormat.PAM -> args += listOf("-c:v", "pam", "-pix_fmt", "rgba")
            ImageOutputFormat.JP2 -> args += listOf("-c:v", "jpeg2000", "-pix_fmt", "rgb24")
            ImageOutputFormat.ICO, ImageOutputFormat.ICNS -> error("Icon formats use dedicated multi-size renderer")
        }
        args += outputPath
        return args
    }

    fun buildVideoToGif(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        params: com.yule.morph.job.VideoMediaParams
    ): List<String> {
        val fps = params.fps.coerceIn(1, 50)
        val scalePart = if ((params.maxDimension ?: 0) > 0) {
            "scale='min(${params.maxDimension},iw)':-2,"
        } else {
            ""
        }
        val filterComplex =
            "[0:v]${scalePart}fps=$fps,split[s0][s1];" +
                "[s0]palettegen=max_colors=256:stats_mode=full[p];" +
                "[s1][p]paletteuse[v]"
        val args = prefix(binaryPath)
        args += listOf(
            "-i", inputPath,
            "-filter_complex", filterComplex,
            "-map", "[v]",
            "-loop", if (params.loopForever) "0" else "-1",
            "-f", "gif",
            outputPath
        )
        return args
    }

    fun buildVideoToFrames(
        binaryPath: String,
        inputPath: String,
        framePatternPath: String,
        params: com.yule.morph.job.VideoMediaParams
    ): List<String> {
        val safeRate = params.extractFps.filter { it.isDigit() || it == '.' || it == '/' }.ifBlank { "1" }
        val fpsFilter = if (safeRate == "1") "fps=1" else "fps=$safeRate"
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath)
        if (params.frameJpeg) {
            args += listOf(
                "-vf", "$fpsFilter,scale=trunc(iw/2)*2:trunc(ih/2)*2",
                "-c:v", "mjpeg",
                "-q:v", ImageMath.jpegQualityToQscale(params.frameQuality).toString(),
                "-pix_fmt", "yuv420p"
            )
        } else {
            args += listOf("-vf", fpsFilter, "-c:v", "png", "-compression_level", "6")
        }
        args += listOf("-fps_mode", "passthrough", framePatternPath)
        return args
    }

    fun buildGifToApng(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        maxDimension: Int?,
        loopForever: Boolean = true
    ): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:v:0")
        if ((maxDimension ?: 0) > 0) {
            args += listOf("-vf", "scale='min(${maxDimension},iw)':-2")
        }
        args += listOf(
            "-c:v", "apng",
            "-plays", if (loopForever) "0" else "1",
            "-f", "apng",
            outputPath
        )
        return args
    }

    fun buildImagesToApng(
        binaryPath: String,
        concatFilePath: String,
        outputPath: String,
        params: GifParams,
        targetWidth: Int? = null,
        targetHeight: Int? = null
    ): List<String> {
        val fps = params.fps.coerceIn(1, 50)
        val filters = mutableListOf<String>()
        if (targetWidth != null && targetHeight != null) {
            filters.add("scale=${targetWidth}:${targetHeight}:flags=lanczos")
        }
        filters.add("fps=$fps")
        val args = prefix(binaryPath)
        args += listOf("-f", "concat", "-safe", "0", "-i", concatFilePath, "-vf", filters.joinToString(","))
        args += listOf(
            "-c:v", "apng",
            "-plays", if (params.loopForever) "0" else "1",
            "-f", "apng",
            outputPath
        )
        return args
    }

    fun buildApngToGif(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        maxDimension: Int?,
        loopForever: Boolean = true
    ): List<String> {
        val scalePart = if ((maxDimension ?: 0) > 0) "scale='min(${maxDimension},iw)':-2," else ""
        val filterComplex =
            "[0:v]${scalePart}split[s0][s1];" +
                "[s0]palettegen=max_colors=256:stats_mode=full[p];" +
                "[s1][p]paletteuse[v]"
        val args = prefix(binaryPath)
        args += listOf(
            "-i", inputPath,
            "-filter_complex", filterComplex,
            "-map", "[v]",
            "-loop", if (loopForever) "0" else "-1",
            "-f", "gif",
            outputPath
        )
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

    fun buildAudioToPcmWav(binaryPath: String, inputPath: String, outWavPath: String): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:a:0", "-vn", "-ac", "2", "-ar", "44100", "-c:a", "pcm_s16le", outWavPath)
        return args
    }

    fun buildAudioConcat(binaryPath: String, concatListFile: String, outputPath: String, format: AudioOutputFormat): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-f", "concat", "-safe", "0", "-i", concatListFile, "-vn", "-c:a", format.codecName)
        format.defaultBitrate?.let { args += listOf("-b:a", it) }
        format.containerName?.let { args += listOf("-f", it) }
        args += outputPath
        return args
    }

    fun buildConcatWavListFile(wavPaths: List<String>): String = wavPaths.joinToString("\n") { p ->
        "file '${escapeConcatPath(p)}'"
    } + "\n"

    internal fun atempoChain(speed: Float): String {
        var remaining = speed.coerceIn(0.25f, 4.0f)
        val parts = mutableListOf<String>()
        while (remaining > 2.0f + 1e-4f) {
            parts += "atempo=2.0"
            remaining /= 2.0f
        }
        while (remaining < 0.5f - 1e-4f) {
            parts += "atempo=0.5"
            remaining /= 0.5f
        }
        val formatted = String.format(java.util.Locale.US, "%.3f", remaining).trimEnd('0').trimEnd('.')
        parts += "atempo=$formatted"
        return parts.joinToString(",")
    }

    internal fun parseTimeSeconds(raw: String): Double? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        if (t.contains(':')) {
            val parts = t.split(':')
            val nums = parts.map { it.toDoubleOrNull() ?: return null }
            return when (nums.size) {
                2 -> nums[0] * 60 + nums[1]
                3 -> nums[0] * 3600 + nums[1] * 60 + nums[2]
                else -> null
            }?.takeIf { it >= 0 }
        }
        return t.toDoubleOrNull()?.takeIf { it >= 0 }
    }

    fun buildAudioSpeed(binaryPath: String, inputPath: String, outputPath: String, format: AudioOutputFormat, speed: Float): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:a:0", "-vn", "-af", atempoChain(speed), "-c:a", format.codecName)
        format.defaultBitrate?.let { args += listOf("-b:a", it) }
        format.containerName?.let { args += listOf("-f", it) }
        args += outputPath
        return args
    }

    fun buildAudioTrim(
        binaryPath: String, inputPath: String, outputPath: String, format: AudioOutputFormat,
        startSec: Double, durationSec: Double?
    ): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-ss", String.format(java.util.Locale.US, "%.3f", startSec.coerceAtLeast(0.0)), "-i", inputPath)
        if (durationSec != null && durationSec > 0) {
            args += listOf("-t", String.format(java.util.Locale.US, "%.3f", durationSec))
        }
        args += listOf("-map", "0:a:0", "-vn", "-c:a", format.codecName)
        format.defaultBitrate?.let { args += listOf("-b:a", it) }
        format.containerName?.let { args += listOf("-f", it) }
        args += outputPath
        return args
    }

    fun buildAudioStreamCopyToMp4(binaryPath: String, inputPath: String, outputPath: String): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:a:0", "-vn", "-c:a", "copy", "-f", "ipod", outputPath)
        return args
    }

    fun buildAudioFilterGraph(
        binaryPath: String,
        inputPath: String,
        outputPath: String,
        format: AudioOutputFormat,
        filterGraph: String? = null,
        extraFilters: List<String> = emptyList()
    ): List<String> {
        val args = prefix(binaryPath)
        args += listOf("-i", inputPath, "-map", "0:a:0", "-vn")
        val allFilters = mutableListOf<String>()
        if (!filterGraph.isNullOrBlank()) allFilters.add(filterGraph)
        allFilters.addAll(extraFilters)
        if (allFilters.isNotEmpty()) args += listOf("-af", allFilters.joinToString(","))
        args += listOf("-c:a", format.codecName)
        format.defaultBitrate?.let { args += listOf("-b:a", it) }
        format.containerName?.let { args += listOf("-f", it) }
        args += outputPath
        return args
    }
}
