package com.yule.morph.job

import com.yule.morph.conversion.TargetPreset
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Flat, friendly option keys exposed to the BYOK Agent (and validated locally before any task is enqueued).
 * Pure JVM so option normalization and schema descriptions run in CI unit tests.
 */
data class OptionValidation(
    val options: TaskOptions,
    val adjustments: List<String>,
    val errors: List<String>
)

object PresetOptionsSpec {
    private val knownKeys = setOf(
        "bitrate", "sampleRate", "channels", "quality", "maxDimension",
        "gifFps", "gifMaxDim", "gifLoop", "gifExportJpeg", "gifFrameQuality",
        "vidFps", "vidMaxDim", "vidLoop", "vidExtractFps", "vidFrameJpeg", "vidFrameQuality",
        "pdfPageRange", "pdfRenderW", "pdfSaveAsZip", "pdfA4", "pdfMargin", "pdfRotateDeg", "pdfSplitPages",
        "subtitleStrip", "subtitleFps", "vectorWidth", "vectorA4", "archivePassword",
        "audioToolSpeed", "audioTrimStart", "audioTrimEnd", "audioGainDb", "fadeInSec", "fadeOutSec", "qrText"
    )

    private val sampleRates = setOf(8000, 16000, 22050, 32000, 44100, 48000, 96000)

    fun relevantKeys(preset: TargetPreset): Set<String> = when (preset.mode) {
        ConversionMode.AUDIO -> setOf("bitrate", "sampleRate", "channels")
        ConversionMode.IMAGE -> setOf("quality", "maxDimension")
        ConversionMode.IMAGES_TO_GIF, ConversionMode.IMAGES_TO_APNG -> setOf("gifFps", "gifMaxDim", "gifLoop", "gifFrameQuality", "gifExportJpeg")
        ConversionMode.GIF_TO_WEBP, ConversionMode.GIF_TO_APNG -> setOf("gifMaxDim", "gifFps", "gifFrameQuality", "gifExportJpeg")
        ConversionMode.GIF_TO_FRAMES, ConversionMode.VIDEO_TO_FRAMES -> setOf("gifFrameQuality", "gifExportJpeg")
        ConversionMode.VIDEO_TO_GIF -> setOf("gifMaxDim", "vidFps", "gifLoop")
        ConversionMode.PDF_TO_IMAGES -> setOf("pdfPageRange", "pdfRenderW", "pdfSaveAsZip")
        ConversionMode.IMAGES_TO_PDF -> setOf("pdfA4", "pdfMargin")
        ConversionMode.PDF_EXTRACT, ConversionMode.PDF_ROTATE, ConversionMode.PDF_SPLIT -> when (preset.mode) {
            ConversionMode.PDF_EXTRACT -> setOf("pdfPageRange")
            ConversionMode.PDF_ROTATE -> setOf("pdfRotateDeg")
            else -> setOf("pdfSplitPages")
        }
        ConversionMode.SUBTITLE -> setOf("subtitleStrip", "subtitleFps")
        ConversionMode.VECTOR -> setOf("vectorWidth", "vectorA4")
        ConversionMode.ARCHIVE_PACK -> if (preset.targetToken == "zip") setOf("archivePassword") else emptySet()
        ConversionMode.AUDIO_TOOL -> when (preset.targetToken) {
            "speed_m4a" -> setOf("audioToolSpeed")
            "trim_m4a" -> setOf("audioTrimStart", "audioTrimEnd")
            "gain_m4a" -> setOf("audioGainDb")
            "fade_m4a" -> setOf("fadeInSec", "fadeOutSec")
            else -> emptySet()
        }
        ConversionMode.QR -> if (preset.targetToken == "qr_png") setOf("qrText") else emptySet()
        else -> emptySet()
    }

    private fun JsonObject.str(key: String): String? {
        val el = this[key] ?: return null
        if (el is JsonPrimitive) return el.content.trim()
        return null
    }

    private fun JsonObject.int(key: String): Int? {
        val s = str(key) ?: return null
        return s.toIntOrNull() ?: s.toDoubleOrNull()?.toInt()
    }

    private fun JsonObject.dbl(key: String): Double? = str(key)?.toDoubleOrNull()

    private fun JsonObject.bool(key: String): Boolean? {
        val s = str(key)?.lowercase() ?: return null
        return when (s) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
    }

    fun validate(preset: TargetPreset, raw: JsonObject): OptionValidation {
        val allowed = relevantKeys(preset)
        val adjustments = mutableListOf<String>()
        val errors = mutableListOf<String>()
        var opt = TaskOptions()

        raw.keys.filter { it !in allowed && it in knownKeys }.sorted().forEach { k ->
            adjustments += "预设 ${preset.id} 不使用参数 $k，已忽略"
        }

        fun clampInt(key: String, min: Int, max: Int, current: Int, label: String): Int {
            val v = raw.int(key) ?: run {
                if (raw.containsKey(key)) errors += "$label 必须是整数"
                return current
            }
            if (v !in min..max) {
                val clamped = v.coerceIn(min, max)
                adjustments += "$label 超出范围，已从 $v 调整为 $clamped"
                return clamped
            }
            return v
        }

        opt = opt.copy(
            bitrate = run {
                val b = raw.str("bitrate") ?: return@run opt.bitrate
                if ("bitrate" !in allowed) return@run opt.bitrate
                val normalized = if (b.all { it.isDigit() }) "${b}k" else b.lowercase()
                if (!Regex("""^\d+k$""").matches(normalized)) {
                    errors += "音频码率格式不正确：$b（应为如 128k、192k、320k）"
                    opt.bitrate
                } else {
                    val kbps = normalized.removeSuffix("k").toInt()
                    val clamped = kbps.coerceIn(32, 1024)
                    if (clamped != kbps) adjustments += "码率已调整为 ${clamped}k"
                    "${clamped}k"
                }
            },
            sampleRate = run {
                val sr = raw.int("sampleRate") ?: return@run opt.sampleRate
                if ("sampleRate" !in allowed) return@run null
                if (sr in sampleRates) sr else {
                    adjustments += "采样率 $sr 不在常用档位，已改为保持原采样率"
                    null
                }
            },
            channels = run {
                val ch = raw.int("channels") ?: return@run opt.channels
                if ("channels" !in allowed) return@run null
                if (ch in setOf(1, 2)) ch else { adjustments += "声道数仅支持 1 或 2，已保持默认"; null }
            },
            quality = if ("quality" in allowed) clampInt("quality", 1, 100, opt.quality, "图片质量") else opt.quality,
            maxDimension = if ("maxDimension" in allowed && raw.containsKey("maxDimension")) {
                raw.int("maxDimension")?.let { dim ->
                    if (dim <= 0) null else dim.coerceIn(32, 16384).also { if (it != dim) adjustments += "最长边尺寸已调整为 $it" }
                }
            } else opt.maxDimension,
            gifFps = if ("gifFps" in allowed) clampInt("gifFps", 1, 50, opt.gifFps, "动图帧率") else opt.gifFps,
            gifMaxDim = if ("gifMaxDim" in allowed && raw.containsKey("gifMaxDim")) {
                raw.int("gifMaxDim")?.takeIf { it > 0 }?.coerceIn(32, 4096)
            } else opt.gifMaxDim,
            gifLoop = if ("gifLoop" in allowed) raw.bool("gifLoop") ?: opt.gifLoop else opt.gifLoop,
            gifExportJpeg = if ("gifExportJpeg" in allowed) raw.bool("gifExportJpeg") ?: opt.gifExportJpeg else opt.gifExportJpeg,
            gifFrameQuality = if ("gifFrameQuality" in allowed) clampInt("gifFrameQuality", 1, 100, opt.gifFrameQuality, "帧画质") else opt.gifFrameQuality,
            vidFps = if ("vidFps" in allowed) clampInt("vidFps", 1, 60, opt.vidFps, "视频帧率") else opt.vidFps,
            vidMaxDim = if ("vidMaxDim" in allowed && raw.containsKey("vidMaxDim")) {
                raw.int("vidMaxDim")?.takeIf { it > 0 }?.coerceIn(64, 4096)
            } else opt.vidMaxDim,
            vidLoop = if ("vidLoop" in allowed) raw.bool("vidLoop") ?: opt.vidLoop else opt.vidLoop,
            vidExtractFps = if ("vidExtractFps" in allowed) raw.str("vidExtractFps") ?: opt.vidExtractFps else opt.vidExtractFps,
            vidFrameJpeg = if ("vidFrameJpeg" in allowed) raw.bool("vidFrameJpeg") ?: opt.vidFrameJpeg else opt.vidFrameJpeg,
            vidFrameQuality = if ("vidFrameQuality" in allowed) clampInt("vidFrameQuality", 1, 100, opt.vidFrameQuality, "抽帧画质") else opt.vidFrameQuality,
            pdfPageRange = if ("pdfPageRange" in allowed) {
                val pr = raw.str("pdfPageRange")?.trim().orEmpty()
                if (pr.isNotEmpty() && !Regex("""^\d+(-\d+)?(\s*,\s*\d+(-\d+)?)*$""").matches(pr)) {
                    errors += "PDF 页码范围格式不正确：$pr（示例：1-3,5）"
                }
                pr
            } else opt.pdfPageRange,
            pdfRenderW = if ("pdfRenderW" in allowed) clampInt("pdfRenderW", 320, 6000, opt.pdfRenderW, "渲染宽度") else opt.pdfRenderW,
            pdfSaveAsZip = if ("pdfSaveAsZip" in allowed) raw.bool("pdfSaveAsZip") ?: opt.pdfSaveAsZip else opt.pdfSaveAsZip,
            pdfA4 = if ("pdfA4" in allowed) raw.bool("pdfA4") ?: opt.pdfA4 else opt.pdfA4,
            pdfMargin = if ("pdfMargin" in allowed) clampInt("pdfMargin", 0, 2, opt.pdfMargin, "边距档位") else opt.pdfMargin,
            subtitleStrip = if ("subtitleStrip" in allowed) raw.bool("subtitleStrip") ?: opt.subtitleStrip else opt.subtitleStrip,
            subtitleFps = if ("subtitleFps" in allowed && raw.containsKey("subtitleFps")) {
                val fps = raw.dbl("subtitleFps")
                if (fps == null || fps !in 1.0..120.0) { errors += "字幕帧率必须在 1–120 之间"; opt.subtitleFps } else fps
            } else opt.subtitleFps,
            vectorWidth = if ("vectorWidth" in allowed) clampInt("vectorWidth", 16, 8192, opt.vectorWidth, "SVG 输出宽度") else opt.vectorWidth,
            vectorA4 = if ("vectorA4" in allowed) raw.bool("vectorA4") ?: opt.vectorA4 else opt.vectorA4,
            archivePassword = if ("archivePassword" in allowed) (raw.str("archivePassword") ?: raw.str("password")) ?: opt.archivePassword else opt.archivePassword,
            audioToolSpeed = if ("audioToolSpeed" in allowed && raw.containsKey("audioToolSpeed")) {
                val sp = raw.dbl("audioToolSpeed")
                if (sp == null || sp !in 0.5..4.0) { errors += "变速倍率必须在 0.5–4.0 之间"; opt.audioToolSpeed } else sp.toFloat()
            } else opt.audioToolSpeed,
            audioTrimStart = if ("audioTrimStart" in allowed) raw.str("audioTrimStart") ?: opt.audioTrimStart else opt.audioTrimStart,
            audioTrimEnd = if ("audioTrimEnd" in allowed) raw.str("audioTrimEnd") ?: opt.audioTrimEnd else opt.audioTrimEnd,
            pdfRotateDeg = if ("pdfRotateDeg" in allowed) {
                val deg = raw.int("pdfRotateDeg") ?: 90
                val norm = ((deg % 360) + 360) % 360
                when (norm) {
                    0 -> { if (norm != deg) adjustments += "旋转角度已调整为顺时针 90°"; 90 }
                    90, 180 -> norm
                    270 -> norm
                    else -> {
                        val nearest = listOf(90, 180, 270).minByOrNull { kotlin.math.abs(it - norm) } ?: 90
                        adjustments += "旋转角度仅支持 90/180/270°，已调整为 $nearest°"
                        nearest
                    }
                }
            } else opt.pdfRotateDeg,
            pdfSplitPages = if ("pdfSplitPages" in allowed) clampInt("pdfSplitPages", 1, 9999, opt.pdfSplitPages, "每份页数") else opt.pdfSplitPages,
            audioGainDb = if ("audioGainDb" in allowed && raw.containsKey("audioGainDb")) {
                val db = raw.dbl("audioGainDb")
                if (db == null || db !in -30.0..30.0) { errors += "音量增益需在 -30 到 +30 dB 之间"; opt.audioGainDb } else db.toFloat()
            } else opt.audioGainDb,
            fadeInSec = if ("fadeInSec" in allowed && raw.containsKey("fadeInSec")) {
                val v = raw.dbl("fadeInSec")
                if (v == null || v !in 0.0..60.0) { errors += "淡入秒数需在 0–60 之间"; opt.fadeInSec } else v.toFloat()
            } else opt.fadeInSec,
            fadeOutSec = if ("fadeOutSec" in allowed && raw.containsKey("fadeOutSec")) {
                val v = raw.dbl("fadeOutSec")
                if (v == null || v !in 0.0..60.0) { errors += "淡出秒数需在 0–60 之间"; opt.fadeOutSec } else v.toFloat()
            } else opt.fadeOutSec,
            qrText = if ("qrText" in allowed) raw.str("qrText") ?: opt.qrText else opt.qrText
        )
        if (preset.mode == ConversionMode.ARCHIVE_PACK && preset.targetToken != "zip" &&
            (!raw.str("archivePassword").isNullOrBlank() || !raw.str("password").isNullOrBlank())
        ) {
            errors += "仅「打包 ZIP」（pack_zip）支持密码加密；如需密码请改用 pack_zip，否则请去掉密码参数"
        }
        return OptionValidation(opt, adjustments, errors)
    }

    fun minInputCount(preset: TargetPreset): Int = when (preset.id) {
        "img_gif", "img_apng", "pdf_merge", "audio_merge_mp3", "audio_merge_flac" -> 2
        else -> if (preset.mode == ConversionMode.PDF_MERGE || preset.mode == ConversionMode.IMAGES_TO_GIF || preset.mode == ConversionMode.IMAGES_TO_APNG) 2 else 1
    }

    fun schemaNotes(preset: TargetPreset): String {
        val keys = relevantKeys(preset)
        if (keys.isEmpty()) return "该预设无需额外参数，options 传 {} 即可。"
        val lines = mutableListOf("该预设在 options 中支持的参数（不传的用默认值）：")
        if ("bitrate" in keys) lines += "- bitrate: 字符串码率如 \"128k\"/\"192k\"/\"320k\"，默认 \"192k\"（无损格式忽略）"
        if ("sampleRate" in keys) lines += "- sampleRate: 整数采样率，可选 8000/16000/22050/32000/44100/48000/96000，默认原采样率"
        if ("channels" in keys) lines += "- channels: 整数声道 1 或 2，默认原声道"
        if ("quality" in keys) lines += "- quality: 整数图片质量 1–100，默认 90"
        if ("maxDimension" in keys) lines += "- maxDimension: 整数最长边像素（如 1920），不传则不缩放"
        if ("pdfPageRange" in keys) lines += "- pdfPageRange: 字符串页码范围如 \"1-3,5\"，默认全部页"
        if ("pdfRenderW" in keys) lines += "- pdfRenderW: 整数 PDF 渲染宽度像素，默认 1440"
        if ("pdfSaveAsZip" in keys) lines += "- pdfSaveAsZip: 布尔值，多页是否打包 ZIP，默认 true"
        if ("pdfA4" in keys) lines += "- pdfA4: 布尔值，图片合成 PDF 是否用 A4 纸张，默认 true"
        if ("pdfMargin" in keys) lines += "- pdfMargin: 0 无边距 / 1 窄边距 / 2 宽边距，默认 1"
        if ("pdfRotateDeg" in keys) lines += "- pdfRotateDeg: 90 / 180 / 270，默认 90"
        if ("pdfSplitPages" in keys) lines += "- pdfSplitPages: 整数每份页数，默认 1"
        if ("subtitleStrip" in keys) lines += "- subtitleStrip: 布尔值是否清理样式标签，默认 true"
        if ("subtitleFps" in keys) lines += "- subtitleFps: 数字字幕帧率（MicroDVD 用），常用 23.976/24/25/29.97/30，默认 25"
        if ("audioToolSpeed" in keys) lines += "- audioToolSpeed: 数字倍速 0.5–4.0，默认 1.5"
        if ("audioTrimStart" in keys || "audioTrimEnd" in keys) lines += "- audioTrimStart / audioTrimEnd: 字符串时间（秒或 分:秒），如 \"0\"、\"01:30\""
        if ("audioGainDb" in keys) lines += "- audioGainDb: 数字增益 dB（-30 到 30），默认 3"
        if ("fadeInSec" in keys || "fadeOutSec" in keys) lines += "- fadeInSec / fadeOutSec: 数字淡入/淡出秒数 0–60，默认淡入 2 秒、淡出 3 秒"
        if ("vectorWidth" in keys) lines += "- vectorWidth: SVG 转 PNG 宽度像素，默认 1024"
        if ("vectorA4" in keys) lines += "- vectorA4: SVG 转 PDF 是否 A4，默认 false"
        if ("gifFps" in keys) lines += "- gifFps: 动图帧率默认 12；gifMaxDim: 最长边像素默认 720；gifLoop: 是否循环默认 true；gifFrameQuality: 1–100"
        if ("vidExtractFps" in keys || preset.mode == ConversionMode.VIDEO_TO_FRAMES) lines += "- vidExtractFps: 抽帧间隔秒数字符串如 \"1\""
        if ("archivePassword" in keys) lines += "- archivePassword: ZIP 压缩包加密密码字符串（别名 password 也可；仅用户明确提供密码时才填，会生成真正的密码加密 ZIP）"
        if ("qrText" in keys) lines += "- qrText: 二维码文字/链接内容；留空则读取所选文本文件内容"
        return lines.joinToString("\n")
    }

    fun exampleOptions(preset: TargetPreset): JsonObject = buildJsonObject {
        val keys = relevantKeys(preset)
        if ("quality" in keys) put("quality", 85)
        if ("maxDimension" in keys) put("maxDimension", 1920)
        if ("bitrate" in keys) put("bitrate", "192k")
        if ("pdfPageRange" in keys) put("pdfPageRange", "1-3")
        if ("pdfRotateDeg" in keys) put("pdfRotateDeg", 90)
        if ("pdfSplitPages" in keys) put("pdfSplitPages", 10)
        if ("subtitleFps" in keys && preset.targetToken == "sub") put("subtitleFps", 25.0)
        if ("audioToolSpeed" in keys) put("audioToolSpeed", 1.25)
        if ("audioGainDb" in keys) put("audioGainDb", 3.0)
        if ("fadeInSec" in keys) { put("fadeInSec", 2.0); put("fadeOutSec", 3.0) }
        if ("qrText" in keys) put("qrText", "https://example.com")
    }

    fun rawStringArray(el: JsonElement?): List<String> {
        if (el !is JsonArray) return emptyList()
        return el.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotBlank) }
    }

    fun stringsToJsonArray(items: List<String>): JsonArray = buildJsonArray { items.forEach { add(JsonPrimitive(it)) } }
}
