package com.yule.morph.conversion

import com.yule.morph.job.ConversionMode

data class TargetPreset(
    val id: String,
    val shortName: String,
    val label: String,
    val mode: ConversionMode,
    val targetToken: String,
    val keywords: String,
    val description: String,
    val combineInputs: Boolean = false
)

object TargetCatalog {
    private val staticImageTargetsForPdf = setOf(
        SourceFormat.JPG, SourceFormat.PNG, SourceFormat.WEBP, SourceFormat.BMP,
        SourceFormat.HEIC, SourceFormat.AVIF, SourceFormat.GIF
    )

    private val ffmpegImageSources = setOf(
        SourceFormat.JPG, SourceFormat.PNG, SourceFormat.APNG, SourceFormat.GIF,
        SourceFormat.WEBP, SourceFormat.BMP, SourceFormat.TIFF, SourceFormat.HEIC,
        SourceFormat.AVIF, SourceFormat.ICO, SourceFormat.ICNS, SourceFormat.QOI,
        SourceFormat.PCX, SourceFormat.TGA, SourceFormat.SGI, SourceFormat.EXR, SourceFormat.PPM
    )

    val all: List<TargetPreset> by lazy { buildCatalog() }

    private val byIdMap: Map<String, TargetPreset> by lazy { all.associateBy { it.id } }

    fun byId(id: String): TargetPreset? = byIdMap[id]

    fun compatibleTargets(source: SourceFormat): List<TargetPreset> = all.filter { isCompatible(it, source) }

    fun isCompatible(preset: TargetPreset, source: SourceFormat): Boolean = when (preset.mode) {
        ConversionMode.AUDIO -> source.family in setOf(FormatFamily.AUDIO, FormatFamily.VIDEO, FormatFamily.UNKNOWN)
        ConversionMode.IMAGE -> {
            if (preset.targetToken == ImageOutputFormat.ICNS.name) {
                source in ffmpegImageSources || source == SourceFormat.UNKNOWN
            } else {
                source in ffmpegImageSources || source == SourceFormat.UNKNOWN
            }
        }
        ConversionMode.GIF_TO_WEBP, ConversionMode.GIF_TO_FRAMES -> source in setOf(SourceFormat.GIF, SourceFormat.APNG)
        ConversionMode.GIF_TO_APNG -> source == SourceFormat.GIF
        ConversionMode.APNG_TO_GIF -> source == SourceFormat.APNG
        ConversionMode.VIDEO_TO_GIF, ConversionMode.VIDEO_TO_FRAMES -> source.family == FormatFamily.VIDEO
        ConversionMode.IMAGES_TO_GIF, ConversionMode.IMAGES_TO_APNG ->
            source.family == FormatFamily.IMAGE && source in ffmpegImageSources &&
                source !in setOf(SourceFormat.GIF, SourceFormat.APNG)
        ConversionMode.IMAGES_TO_PDF -> source in staticImageTargetsForPdf
        ConversionMode.PDF_TO_IMAGES -> source == SourceFormat.PDF
        ConversionMode.SUBTITLE -> source.family == FormatFamily.SUBTITLE
        ConversionMode.XLSX_TO_CSV -> source == SourceFormat.XLSX
        ConversionMode.CSV_TO_XLSX -> source in setOf(SourceFormat.CSV, SourceFormat.TSV)
        ConversionMode.DOCX_TO_TEXT -> source == SourceFormat.DOCX
        ConversionMode.VECTOR -> source in setOf(SourceFormat.SVG, SourceFormat.SVGZ)
    }

    /**
     * Recommendations for one or more selected files (intersection of compatible targets when multiple).
     * Same-format identity conversions are pushed to the bottom.
     */
    fun recommendedTargets(sources: List<SourceFormat>): List<TargetPreset> {
        if (sources.isEmpty()) return popularPresets()
        val compatible = all.filter { preset -> sources.all { isCompatible(preset, it) } }
        val primary = sources.first()
        return compatible.sortedWith(compareBy<TargetPreset> { recommendationRank(it, primary) }.thenBy { it.label })
            .take(6)
    }

    fun search(query: String): List<TargetPreset> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return popularPresets()
        val tokens = trimmed.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val matched = all.filter { preset ->
            val haystack = compact(preset.label + " " + preset.shortName + " " + preset.keywords + " " + preset.targetToken + " " + preset.mode.label)
            tokens.all { compact(it) in haystack }
        }
        val sourceMatches = SourceFormat.entries.filter { source ->
            source != SourceFormat.UNKNOWN && (
                source.label.lowercase().contains(trimmed.lowercase()) ||
                    trimmed.lowercase() in source.extensions ||
                    source.name.lowercase() == trimmed.lowercase()
                )
        }
        val boostIds = sourceMatches.flatMap { src ->
            recommendedTargets(listOf(src)).take(3).map { it.id }
        }.toSet()
        return matched.sortedWith(
            compareBy<TargetPreset> { if (it.id in boostIds) 0 else 1 }.thenBy { it.label }
        )
    }

    fun popularPresets(): List<TargetPreset> = listOfNotNull(
        byId("audio_mp3"), byId("audio_m4a"), byId("audio_flac"), byId("image_jpg"), byId("image_png"),
        byId("image_webp"), byId("img_pdf"), byId("pdf_to_jpg"), byId("image_ico"), byId("video_gif")
    )

    private fun recommendationRank(preset: TargetPreset, source: SourceFormat): Int {
        val preferred = when {
            source.family == FormatFamily.VIDEO -> listOf("audio_mp3", "video_gif", "video_frames", "audio_flac", "audio_m4a")
            source == SourceFormat.GIF -> listOf("gif_webp", "gif_frames", "gif_apng", "image_png", "image_webp")
            source == SourceFormat.APNG -> listOf("apng_gif", "gif_webp", "gif_frames")
            source.family == FormatFamily.IMAGE -> listOf("image_jpg", "image_png", "image_webp", "img_pdf", "image_ico", "img_gif")
            source == SourceFormat.PDF -> listOf("pdf_to_jpg", "pdf_to_png")
            source.family == FormatFamily.SUBTITLE -> subtitlePeerOrder(source)
            source == SourceFormat.XLSX -> listOf("xlsx_csv")
            source in setOf(SourceFormat.CSV, SourceFormat.TSV) -> listOf("csv_xlsx")
            source == SourceFormat.DOCX -> listOf("docx_txt", "docx_md")
            source == SourceFormat.SVG -> listOf("svg_png", "svg_pdf", "svg_svgz")
            source == SourceFormat.SVGZ -> listOf("svgz_svg", "svg_png", "svg_pdf")
            source.family == FormatFamily.AUDIO -> listOf("audio_mp3", "audio_flac", "audio_m4a", "audio_wav", "audio_ogg", "audio_alac")
            else -> emptyList()
        }
        val base = preferred.indexOf(preset.id).let { if (it >= 0) it else 1000 }
        val identityPenalty = if (isIdentityTarget(preset, source)) 5000 else 0
        return base + identityPenalty
    }

    private fun subtitlePeerOrder(source: SourceFormat): List<String> = when (source) {
        SourceFormat.SRT -> listOf("subtitle_vtt", "subtitle_ass", "subtitle_lrc")
        SourceFormat.VTT -> listOf("subtitle_srt", "subtitle_ass", "subtitle_lrc")
        SourceFormat.ASS -> listOf("subtitle_srt", "subtitle_vtt", "subtitle_lrc")
        SourceFormat.LRC -> listOf("subtitle_srt", "subtitle_vtt")
        else -> listOf("subtitle_srt", "subtitle_vtt")
    }

    private fun isIdentityTarget(preset: TargetPreset, source: SourceFormat): Boolean = when (preset.mode) {
        ConversionMode.AUDIO -> when (source) {
            SourceFormat.MP3 -> preset.targetToken == "MP3"
            SourceFormat.FLAC -> preset.targetToken == "FLAC"
            SourceFormat.WAV -> preset.targetToken == "WAV"
            SourceFormat.M4A -> preset.targetToken == "M4A"
            SourceFormat.OGG -> preset.targetToken == "OGG"
            SourceFormat.OPUS -> preset.targetToken == "OPUS"
            SourceFormat.WMA -> preset.targetToken == "WMA"
            SourceFormat.AIFF -> preset.targetToken == "AIFF"
            SourceFormat.AC3 -> preset.targetToken == "AC3"
            else -> false
        }
        ConversionMode.IMAGE -> preset.targetToken == source.name ||
            (preset.targetToken == "JPG" && source == SourceFormat.JPG)
        ConversionMode.SUBTITLE -> preset.targetToken == source.extensionName()
        ConversionMode.XLSX_TO_CSV -> false
        ConversionMode.CSV_TO_XLSX -> false
        ConversionMode.DOCX_TO_TEXT -> false
        ConversionMode.VECTOR -> (preset.targetToken == "svgz" && source == SourceFormat.SVGZ) ||
            (preset.targetToken == "svg" && source == SourceFormat.SVG)
        else -> false
    }

    private fun SourceFormat.extensionName(): String = name.lowercase()

    private fun compact(value: String): String =
        value.lowercase().replace(Regex("""[\s_\-()./]+"""), "")

    private fun buildCatalog(): List<TargetPreset> {
        val list = mutableListOf<TargetPreset>()

        for (fmt in AudioOutputFormat.entries) {
            val key = fmt.name.lowercase()
            val extra = when (fmt.name) {
                "MP3", "FLAC", "M4A", "WAV" -> "提取音频 视频转音频"
                else -> ""
            }
            list.add(
                TargetPreset(
                    id = "audio_$key",
                    shortName = fmt.shortName,
                    label = fmt.label,
                    mode = ConversionMode.AUDIO,
                    targetToken = fmt.name,
                    keywords = "${fmt.label} ${fmt.extension} 音频 音乐 $extra",
                    description = "音频编码为 ${fmt.label}"
                )
            )
        }

        for (fmt in ImageOutputFormat.entries) {
            val key = fmt.name.lowercase()
            val extra = when (fmt.name) {
                "ICO" -> "windows 图标 徽标 icon"
                "ICNS" -> "mac 苹果 图标 macos icon"
                "WEBP" -> "webp 动图 静态 压缩"
                else -> ""
            }
            list.add(
                TargetPreset(
                    id = "image_$key",
                    shortName = fmt.shortName,
                    label = if (fmt.name == "ICNS" || fmt.name == "ICO") fmt.label else "图片转 ${fmt.label}",
                    mode = ConversionMode.IMAGE,
                    targetToken = fmt.name,
                    keywords = "${fmt.label} ${fmt.extension} 图片 图像 $extra",
                    description = "输出 ${fmt.label}"
                )
            )
        }

        list += listOf(
            TargetPreset("video_gif", "GIF 动图", "视频转 GIF 动图", ConversionMode.VIDEO_TO_GIF, "gif", "gif 视频转gif 动图 视频转gif动图", "从视频截取动图并调色板优化"),
            TargetPreset("video_frames", "抽帧 ZIP", "视频抽帧为图片", ConversionMode.VIDEO_TO_FRAMES, "zip", "视频抽帧 截帧 提取画面 逐帧 视频转图片", "按时间间隔抽取视频帧并打包 ZIP"),
            TargetPreset("gif_webp", "动态 WebP", "GIF 转动态 WebP", ConversionMode.GIF_TO_WEBP, "webp", "gif webp 动图 压缩", "保留动画与循环，减小体积"),
            TargetPreset("gif_frames", "逐帧 ZIP", "GIF 逐帧导出", ConversionMode.GIF_TO_FRAMES, "zip", "gif 逐帧 抽帧 分解图片 png zip", "导出 GIF 每一帧图片并打包"),
            TargetPreset("gif_apng", "APNG", "GIF 转 APNG 无损动图", ConversionMode.GIF_TO_APNG, "apng", "apng gif 动态png 无损动图", "无损动态 PNG（.png 格式）"),
            TargetPreset("apng_gif", "GIF", "APNG 转 GIF 动图", ConversionMode.APNG_TO_GIF, "gif", "apng gif 动图转换", "把动态 PNG 转为通用 GIF"),
            TargetPreset("img_gif", "合成 GIF", "图片序列合成 GIF", ConversionMode.IMAGES_TO_GIF, "gif", "图片合成gif 多张图片做gif 动图", "按顺序把多张图片合成 GIF", combineInputs = true),
            TargetPreset("img_apng", "合成 APNG", "图片序列合成 APNG", ConversionMode.IMAGES_TO_APNG, "apng", "图片合成apng 动态png 无损动图", "把多张图片合成无损动态 PNG", combineInputs = true),
            TargetPreset("img_pdf", "PDF 文档", "多张图片合成 PDF", ConversionMode.IMAGES_TO_PDF, "pdf", "图片转pdf 合并pdf 合成pdf 扫描件 照片转pdf", "多张图片排版生成多页 PDF", combineInputs = true),
            TargetPreset("pdf_to_jpg", "JPG 页面", "PDF 页面转 JPG 图片", ConversionMode.PDF_TO_IMAGES, "jpg", "pdf转图片 pdf转jpg 页面导出 提取pdf图片", "渲染 PDF 指定页为 JPG"),
            TargetPreset("pdf_to_png", "PNG 页面", "PDF 页面转 PNG 图片", ConversionMode.PDF_TO_IMAGES, "png", "pdf转图片 pdf转png 页面导出 无损", "渲染 PDF 指定页为无损 PNG"),
            TargetPreset("subtitle_srt", "SRT", "字幕转 SRT", ConversionMode.SUBTITLE, "srt", "srt 字幕 subtitle 文本字幕", "通用文本字幕格式"),
            TargetPreset("subtitle_vtt", "WebVTT", "字幕转 WebVTT (VTT)", ConversionMode.SUBTITLE, "vtt", "vtt webvtt 字幕 网页字幕", "网页播放器标准字幕格式"),
            TargetPreset("subtitle_ass", "ASS", "字幕转 ASS / SSA", ConversionMode.SUBTITLE, "ass", "ass ssa 字幕 特效字幕", "常见样式字幕文本格式"),
            TargetPreset("subtitle_lrc", "LRC", "歌词/字幕转 LRC", ConversionMode.SUBTITLE, "lrc", "lrc 歌词 滚动歌词", "音乐播放器逐行歌词格式"),
            TargetPreset("xlsx_csv", "CSV 表格", "Excel 表格转 CSV", ConversionMode.XLSX_TO_CSV, "csv", "xlsx csv excel 表格 数据导出", "导出 UTF-8 带 BOM CSV，Excel 直接打开不乱码"),
            TargetPreset("csv_xlsx", "XLSX 表格", "CSV 转 Excel 表格 (XLSX)", ConversionMode.CSV_TO_XLSX, "xlsx", "csv xlsx excel 表格 转换 tsv", "生成标准 Excel 工作簿"),
            TargetPreset("docx_txt", "TXT 文本", "Word 文档提取纯文本 (TXT)", ConversionMode.DOCX_TO_TEXT, "txt", "docx word 转txt 提取文字 文档提取", "提取正文与表格文字，不含复杂排版"),
            TargetPreset("docx_md", "Markdown", "Word 文档提取为 Markdown", ConversionMode.DOCX_TO_TEXT, "md", "docx word markdown md 转md 提取文字", "标题转 # 层级、表格转 Markdown 表格"),
            TargetPreset("svg_png", "PNG 高清图", "SVG 渲染为高清 PNG", ConversionMode.VECTOR, "png", "svg png 矢量转位图 图标渲染", "按指定宽度渲染矢量图"),
            TargetPreset("svg_pdf", "矢量 PDF", "SVG 转矢量 PDF", ConversionMode.VECTOR, "pdf", "svg pdf 矢量图转pdf 矢量pdf", "保留矢量线条的 PDF 文档"),
            TargetPreset("svg_svgz", "SVGZ", "SVG 压缩为 SVGZ", ConversionMode.VECTOR, "svgz", "svg svgz 压缩矢量", "GZip 压缩 SVG 文件"),
            TargetPreset("svgz_svg", "SVG", "SVGZ 解压为 SVG", ConversionMode.VECTOR, "svg", "svgz svg 解压矢量", "还原 SVGZ 为普通 SVG 文本")
        )

        return list.distinctBy { it.id }
    }
}
