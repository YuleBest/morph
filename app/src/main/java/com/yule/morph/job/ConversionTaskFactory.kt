package com.yule.morph.job

import com.yule.morph.conversion.AudioOutputFormat
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.conversion.TargetPreset

/**
 * Shared preset + options -> ConversionTask factory used by both the manual ConvertSetup screen and the BYOK Agent.
 * Keeping one implementation guarantees identical parameter defaults and combineInputs grouping.
 */
data class TaskOptions(
    val bitrate: String = "192k",
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val quality: Int = 90,
    val maxDimension: Int? = null,
    val gifFps: Int = 12,
    val gifMaxDim: Int? = 720,
    val gifLoop: Boolean = true,
    val gifExportJpeg: Boolean = false,
    val gifFrameQuality: Int = 90,
    val vidFps: Int = 10,
    val vidMaxDim: Int? = 480,
    val vidLoop: Boolean = true,
    val vidExtractFps: String = "1",
    val vidFrameJpeg: Boolean = false,
    val vidFrameQuality: Int = 90,
    val pdfPageRange: String = "",
    val pdfRenderW: Int = 1440,
    val pdfSaveAsZip: Boolean = true,
    val pdfA4: Boolean = true,
    val pdfMargin: Int = 1,
    val subtitleStrip: Boolean = true,
    val subtitleFps: Double = 25.0,
    val vectorWidth: Int = 1024,
    val vectorA4: Boolean = false,
    val archivePassword: String = "",
    val audioToolSpeed: Float = 1.5f,
    val audioTrimStart: String = "",
    val audioTrimEnd: String = "",
    val pdfRotateDeg: Int = 90,
    val pdfSplitPages: Int = 1,
    val audioGainDb: Float = 3f,
    val fadeInSec: Float = 2f,
    val fadeOutSec: Float = 3f,
    val qrText: String = ""
)

object ConversionTaskFactory {
    fun buildTaskFor(
        preset: TargetPreset,
        info: InputFileInfo,
        allInputs: List<InputFileInfo>,
        options: TaskOptions,
        forcedSourceFormat: String? = null,
        outputBaseNameOverride: String? = null
    ): ConversionTask {
        val af = runCatching { AudioOutputFormat.valueOf(preset.targetToken) }.getOrDefault(AudioOutputFormat.MP3)
        val imf = if (preset.mode == ConversionMode.GIF_TO_WEBP) ImageOutputFormat.WEBP
        else runCatching { ImageOutputFormat.valueOf(preset.targetToken) }.getOrDefault(ImageOutputFormat.JPG)
        val defaultBase = if (preset.combineInputs) {
            if (preset.mode == ConversionMode.ARCHIVE_PACK) "${allInputs.first().baseName}_打包" else allInputs.first().baseName
        } else info.baseName
        return ConversionTask(
            mode = preset.mode,
            inputs = allInputs,
            outputBaseName = outputBaseNameOverride?.takeIf { it.isNotBlank() } ?: defaultBase,
            audioParams = AudioParams(
                format = af,
                bitrate = options.bitrate.takeIf { it.isNotBlank() },
                sampleRate = options.sampleRate,
                channels = options.channels
            ),
            imageParams = ImageParams(imf, options.quality, options.maxDimension),
            gifParams = GifParams(options.gifMaxDim, options.gifFps, options.gifLoop, options.gifFrameQuality, options.gifExportJpeg),
            videoParams = VideoMediaParams(
                options.vidFps, options.vidMaxDim, options.vidLoop, options.vidExtractFps, options.vidFrameJpeg, options.vidFrameQuality
            ),
            pdfParams = PdfParams(
                pageRange = options.pdfPageRange,
                renderWidthPx = options.pdfRenderW,
                jpgOutput = preset.targetToken == "jpg",
                saveAsZip = options.pdfSaveAsZip,
                a4Page = options.pdfA4,
                marginPreset = options.pdfMargin,
                rotationDegrees = options.pdfRotateDeg,
                splitPages = options.pdfSplitPages
            ),
            subtitleParams = SubtitleParams(options.subtitleStrip, options.subtitleFps),
            vectorParams = VectorParams(options.vectorWidth, options.vectorA4),
            archiveParams = ArchiveParams(options.archivePassword),
            audioToolParams = AudioToolParams(
                speed = options.audioToolSpeed,
                startTime = options.audioTrimStart,
                endTime = options.audioTrimEnd,
                gainDb = options.audioGainDb,
                fadeInSec = options.fadeInSec,
                fadeOutSec = options.fadeOutSec
            ),
            qrText = options.qrText,
            targetToken = preset.targetToken,
            forcedSourceFormat = forcedSourceFormat
        )
    }

    fun createTasks(
        preset: TargetPreset,
        inputs: List<InputFileInfo>,
        options: TaskOptions = TaskOptions(),
        presetForFile: (String) -> TargetPreset = { preset },
        manualOverrides: Map<String, String> = emptyMap(),
        outputBaseNameOverride: String? = null
    ): List<ConversionTask> {
        require(inputs.isNotEmpty()) { "缺少输入文件" }
        return if (preset.combineInputs) {
            listOf(
                buildTaskFor(
                    preset = preset,
                    info = inputs.first(),
                    allInputs = inputs,
                    options = options,
                    forcedSourceFormat = manualOverrides[inputs.first().uri],
                    outputBaseNameOverride = outputBaseNameOverride
                )
            )
        } else {
            inputs.map { info ->
                buildTaskFor(
                    preset = presetForFile(info.uri),
                    info = info,
                    allInputs = listOf(info),
                    options = options,
                    forcedSourceFormat = manualOverrides[info.uri],
                    outputBaseNameOverride = outputBaseNameOverride
                )
            }
        }
    }
}
