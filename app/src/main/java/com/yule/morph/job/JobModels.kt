package com.yule.morph.job

import com.yule.morph.conversion.AudioOutputFormat
import com.yule.morph.conversion.ImageOutputFormat
import java.io.File
import java.util.UUID
import kotlinx.serialization.Serializable

enum class ConversionMode(val label: String, val multiInput: Boolean = false) {
    AUDIO("音频转换"),
    IMAGE("图片转换"),
    GIF_TO_WEBP("GIF → 动态 WebP"),
    GIF_TO_FRAMES("GIF → 逐帧图片（ZIP）"),
    IMAGES_TO_GIF("图片序列 → GIF 动图", multiInput = true)
}

enum class JobStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED
}

@Serializable
data class AudioParams(
    val format: AudioOutputFormat = AudioOutputFormat.MP3,
    val bitrate: String? = null,
    val sampleRate: Int? = null,
    val channels: Int? = null
) {
    val effectiveBitrate: String?
        get() = if (format.supportsBitrate) (bitrate ?: format.defaultBitrate) else null
}

@Serializable
data class ImageParams(
    val format: ImageOutputFormat = ImageOutputFormat.JPG,
    val quality: Int = 90,
    val maxDimension: Int? = null
)

@Serializable
data class GifParams(
    val maxDimension: Int? = 720,
    val fps: Int = 12,
    val loopForever: Boolean = true,
    val frameQuality: Int = 90,
    val exportJpeg: Boolean = false
)

@Serializable
data class InputFileInfo(
    val uri: String,
    val displayName: String,
    val mimeType: String? = null,
    val sizeBytes: Long = -1L
) {
    val baseName: String
        get() {
            val raw = displayName.substringAfterLast('/').ifBlank { displayName }
            val dot = raw.lastIndexOf('.')
            return (if (dot > 0) raw.substring(0, dot) else raw).ifBlank { "file" }
        }

    val extension: String
        get() = File(displayName).extension.lowercase()
}

@Serializable
data class ConversionTask(
    val id: String = UUID.randomUUID().toString(),
    val mode: ConversionMode,
    val inputs: List<InputFileInfo>,
    val outputBaseName: String,
    val audioParams: AudioParams? = null,
    val imageParams: ImageParams? = null,
    val gifParams: GifParams? = null,
    val status: JobStatus = JobStatus.QUEUED,
    val progress: Float = 0f,
    val indeterminate: Boolean = false,
    val errorMessage: String? = null,
    val outputUri: String? = null,
    val outputDisplayPath: String? = null,
    val outputSizeBytes: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null
) {
    val isActive: Boolean
        get() = status == JobStatus.QUEUED || status == JobStatus.RUNNING

    val canRetry: Boolean
        get() = status == JobStatus.FAILED || status == JobStatus.CANCELLED
}

/** Keeps all active tasks plus at most [maxInactive] most recent finished/cancelled/failed records. */
fun trimTaskHistory(tasks: List<ConversionTask>, maxInactive: Int = 200): List<ConversionTask> {
    val active = tasks.filter { it.isActive }.sortedBy { it.createdAt }
    val inactive = tasks.filter { !it.isActive }.sortedByDescending { it.finishedAt ?: it.createdAt }.take(maxInactive)
    return active + inactive
}

fun baseNameWithoutExtension(displayName: String): String {
    val raw = displayName.substringAfterLast('/').ifBlank { displayName }
    val dot = raw.lastIndexOf('.')
    return (if (dot > 0) raw.substring(0, dot) else raw).ifBlank { "file" }
}
