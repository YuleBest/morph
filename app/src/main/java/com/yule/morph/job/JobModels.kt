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
    IMAGES_TO_GIF("图片序列 → GIF 动图", multiInput = true),
    VIDEO_TO_GIF("视频转 GIF"),
    VIDEO_TO_FRAMES("视频抽帧图片"),
    GIF_TO_APNG("GIF → APNG 动图"),
    APNG_TO_GIF("APNG → GIF 动图"),
    IMAGES_TO_APNG("图片序列 → APNG", multiInput = true),
    IMAGES_TO_PDF("图片合成 PDF", multiInput = true),
    PDF_TO_IMAGES("PDF 转图片"),
    SUBTITLE("字幕与歌词转换"),
    XLSX_TO_CSV("XLSX 转 CSV"),
    CSV_TO_XLSX("CSV 转 XLSX"),
    DOCX_TO_TEXT("Word 提取文字"),
    VECTOR("SVG 矢量转换"),
    EBOOK("电子书与文本转换"),
    CBZ_TO_PDF("漫画 CBZ 转 PDF"),
    PDF_TO_CBZ("PDF 转漫画 CBZ"),
    PDF_MERGE("PDF 合并", multiInput = true),
    PDF_EXTRACT("PDF 提取页面"),
    ARCHIVE_PACK("打包压缩包", multiInput = true),
    ARCHIVE_EXTRACT("解压压缩包"),
    PALETTE("调色板转换"),
    PLAYLIST("播放列表转换"),
    MARKUP_DATA("文本与数据转换"),
    VCF("通讯录转换"),
    ICS("日程转换"),
    GEO("地理数据转换"),
    MESH("3D 网格转换"),
    EML("邮件提取"),
    AUDIO_TOOL("音频处理", multiInput = true),
    PDF_ROTATE("PDF 旋转"),
    PDF_SPLIT("PDF 拆分"),
    OFFICE_EXTRA("办公文档提取"),
    PSD("PSD 合成图导出"),
    QR("二维码工具"),
    FONT_CONVERT("字体格式转换"),
    STRUCTURED_DATA("数据格式转换"),
    LIGHT_MARKUP("标记文本转换"),
    MHTML("网页归档转换")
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
data class VideoMediaParams(
    val fps: Int = 10,
    val maxDimension: Int? = 480,
    val loopForever: Boolean = true,
    val extractFps: String = "1",
    val frameJpeg: Boolean = false,
    val frameQuality: Int = 90
)

@Serializable
data class PdfParams(
    val pageRange: String = "",
    val renderWidthPx: Int = 1440,
    val jpgOutput: Boolean = false,
    val saveAsZip: Boolean = true,
    val a4Page: Boolean = true,
    val marginPreset: Int = 1,
    val rotationDegrees: Int = 90,
    val splitPages: Int = 1
)

@Serializable
data class SubtitleParams(
    val stripTags: Boolean = true,
    val fps: Double = 25.0
)

@Serializable
data class VectorParams(
    val widthPx: Int = 1024,
    val a4Page: Boolean = false
)

@Serializable
data class ArchiveParams(val password: String = "")

@Serializable
data class AudioToolParams(
    val speed: Float = 1.5f,
    val startTime: String = "",
    val endTime: String = "",
    val gainDb: Float = 3f,
    val fadeInSec: Float = 2f,
    val fadeOutSec: Float = 3f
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
    val videoParams: VideoMediaParams? = null,
    val pdfParams: PdfParams? = null,
    val subtitleParams: SubtitleParams? = null,
    val vectorParams: VectorParams? = null,
    val archiveParams: ArchiveParams? = null,
    val audioToolParams: AudioToolParams? = null,
    val qrText: String = "",
    val targetToken: String? = null,
    val forcedSourceFormat: String? = null,
    val status: JobStatus = JobStatus.QUEUED,
    val progress: Float = 0f,
    val indeterminate: Boolean = false,
    val errorMessage: String? = null,
    val outputUri: String? = null,
    val outputDisplayPath: String? = null,
    val outputSizeBytes: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val outputFiles: List<OutputFileEntry> = emptyList()
) {
    val isActive: Boolean
        get() = status == JobStatus.QUEUED || status == JobStatus.RUNNING

    val canRetry: Boolean
        get() = status == JobStatus.FAILED || status == JobStatus.CANCELLED
}

@Serializable
data class OutputFileEntry(
    val uri: String,
    val displayPath: String,
    val name: String,
    val sizeBytes: Long = -1L
)

/** Keeps all active tasks plus at most [maxInactive] most recent finished/cancelled/failed records. */
fun trimTaskHistory(tasks: List<ConversionTask>, maxInactive: Int = 200): List<ConversionTask> {
    val active = tasks.filter { it.isActive }.sortedBy { it.createdAt }
    val inactive = tasks.filter { !it.isActive }.sortedByDescending { it.finishedAt ?: it.createdAt }.take(maxInactive)
    return active + inactive
}

/** Short target format label used for Tasks tab format filtering (e.g. MP3, PDF, CSV, ZIP). */
fun ConversionTask.formatFilterTag(): String = when (mode) {
    ConversionMode.AUDIO -> audioParams?.format?.shortName ?: "MP3"
    ConversionMode.IMAGE -> imageParams?.format?.shortName ?: "JPG"
    ConversionMode.GIF_TO_WEBP -> "动态 WebP"
    ConversionMode.GIF_TO_FRAMES, ConversionMode.VIDEO_TO_FRAMES -> "ZIP"
    ConversionMode.IMAGES_TO_GIF, ConversionMode.VIDEO_TO_GIF, ConversionMode.APNG_TO_GIF -> "GIF"
    ConversionMode.GIF_TO_APNG, ConversionMode.IMAGES_TO_APNG -> "APNG"
    ConversionMode.IMAGES_TO_PDF, ConversionMode.CBZ_TO_PDF, ConversionMode.PDF_MERGE, ConversionMode.PDF_EXTRACT -> "PDF"
    ConversionMode.PDF_TO_CBZ -> "CBZ"
    ConversionMode.PDF_TO_IMAGES -> if (pdfParams?.saveAsZip != false) "ZIP" else (if (targetToken == "jpg" || pdfParams?.jpgOutput == true) "JPG" else "PNG")
    ConversionMode.SUBTITLE -> (targetToken ?: "srt").uppercase()
    ConversionMode.XLSX_TO_CSV -> "CSV"
    ConversionMode.CSV_TO_XLSX -> "XLSX"
    ConversionMode.DOCX_TO_TEXT -> if (targetToken == "md") "MD" else "TXT"
    ConversionMode.VECTOR -> (targetToken ?: "png").uppercase()
    ConversionMode.EBOOK -> (targetToken ?: "epub").uppercase()
    ConversionMode.ARCHIVE_PACK -> (targetToken ?: "zip").uppercase()
    ConversionMode.ARCHIVE_EXTRACT -> "解压"
    ConversionMode.PALETTE -> if (targetToken == "swatch") "色卡" else (targetToken ?: "gpl").uppercase()
    ConversionMode.PLAYLIST -> (targetToken ?: "m3u").uppercase()
    ConversionMode.MARKUP_DATA -> (targetToken ?: "txt").uppercase()
    ConversionMode.VCF, ConversionMode.ICS -> (targetToken ?: "csv").uppercase()
    ConversionMode.GEO -> (targetToken ?: "geojson").uppercase()
    ConversionMode.MESH -> (targetToken ?: "obj").uppercase()
    ConversionMode.EML -> if (targetToken == "zip") "ZIP" else (targetToken ?: "html").uppercase()
    ConversionMode.AUDIO_TOOL -> when {
        targetToken == "merge_flac" -> "FLAC"
        targetToken?.endsWith("_mp3") == true || targetToken?.endsWith("_flac") == true -> targetToken.removePrefix("merge_").uppercase()
        else -> "M4A"
    }
    ConversionMode.PDF_ROTATE -> "PDF"
    ConversionMode.PDF_SPLIT -> "ZIP"
    ConversionMode.OFFICE_EXTRA -> (targetToken ?: "txt").uppercase()
    ConversionMode.PSD -> (targetToken ?: "png").uppercase()
    ConversionMode.QR -> if (targetToken == "qr_txt") "TXT" else "二维码"
    ConversionMode.FONT_CONVERT -> (targetToken ?: "woff").uppercase()
    ConversionMode.STRUCTURED_DATA -> (targetToken ?: "json").uppercase()
    ConversionMode.LIGHT_MARKUP -> (targetToken ?: "md").uppercase()
    ConversionMode.MHTML -> (targetToken ?: "html").uppercase()
}

fun baseNameWithoutExtension(displayName: String): String {
    val raw = displayName.substringAfterLast('/').ifBlank { displayName }
    val dot = raw.lastIndexOf('.')
    return (if (dot > 0) raw.substring(0, dot) else raw).ifBlank { "file" }
}

/** Builds a readable failure message from Throwable cause chains (e.g. ExceptionInInitializerError wraps root cause). */
fun Throwable.describeRootFailure(): String {
    val chain = mutableListOf<String>()
    var cur: Throwable? = this
    var guard = 0
    while (cur != null && guard < 6) {
        val simpleName = cur.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "异常"
        val m = cur.message?.trim().orEmpty()
        // Skip noisy generic wrapper headers when a deeper cause has a concrete message
        val noisyWrapper = cur is ExceptionInInitializerError && m.isBlank()
        if (!noisyWrapper) {
            chain += if (m.isNotEmpty() && m != simpleName) "$simpleName: $m" else simpleName
        }
        cur = cur.cause
        guard++
    }
    val useful = chain.filter { line ->
        line.contains(": ") || !Regex("""^[a-zA-Z]{1,5}\d+$""").matches(line)
    }
    val joined = (useful.ifEmpty { chain }).joinToString(" ← ").ifBlank { "转换失败" }
    return joined.take(500)
}
