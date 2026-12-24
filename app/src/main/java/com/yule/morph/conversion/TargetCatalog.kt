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
    val combineInputs: Boolean = false,
    val sourceWhitelist: Set<SourceFormat>? = null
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

    fun isCompatible(preset: TargetPreset, source: SourceFormat): Boolean {
        if (preset.sourceWhitelist != null) return source in preset.sourceWhitelist
        return when (preset.mode) {
            ConversionMode.AUDIO -> source.family in setOf(FormatFamily.AUDIO, FormatFamily.VIDEO, FormatFamily.UNKNOWN)
            ConversionMode.IMAGE -> source in ffmpegImageSources || source == SourceFormat.UNKNOWN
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
        ConversionMode.EBOOK -> source in setOf(SourceFormat.EPUB, SourceFormat.FB2, SourceFormat.MOBI, SourceFormat.TXT, SourceFormat.MARKDOWN, SourceFormat.HTML)
        ConversionMode.CBZ_TO_PDF -> source in setOf(SourceFormat.CBZ, SourceFormat.ZIP)
        ConversionMode.PDF_TO_CBZ, ConversionMode.PDF_EXTRACT, ConversionMode.PDF_MERGE -> source == SourceFormat.PDF
        ConversionMode.ARCHIVE_PACK -> true
        ConversionMode.ARCHIVE_EXTRACT -> source in setOf(SourceFormat.ZIP, SourceFormat.APK, SourceFormat.RAR, SourceFormat.SEVEN_ZIP, SourceFormat.TAR, SourceFormat.GZ, SourceFormat.CBZ, SourceFormat.BZ2, SourceFormat.XZ, SourceFormat.CBR, SourceFormat.CB7)
        ConversionMode.PALETTE -> source in setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)
        ConversionMode.PLAYLIST -> source in setOf(SourceFormat.M3U, SourceFormat.PLS, SourceFormat.XSPF)
        ConversionMode.MARKUP_DATA -> false
        ConversionMode.VCF, ConversionMode.ICS, ConversionMode.GEO, ConversionMode.MESH, ConversionMode.EML,
        ConversionMode.AUDIO_TOOL, ConversionMode.PDF_ROTATE, ConversionMode.PDF_SPLIT,
        ConversionMode.OFFICE_EXTRA, ConversionMode.PSD, ConversionMode.QR, ConversionMode.FONT_CONVERT,
        ConversionMode.STRUCTURED_DATA, ConversionMode.LIGHT_MARKUP, ConversionMode.MHTML -> false // presets carry sourceWhitelist
        }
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
            source == SourceFormat.PSD -> listOf("psd_jpg", "psd_png")
            source.family == FormatFamily.IMAGE -> listOf("image_jpg", "image_png", "image_webp", "img_pdf", "image_ico", "img_gif")
            source == SourceFormat.PDF -> listOf("pdf_to_jpg", "pdf_to_png", "pdf_merge", "pdf_extract", "pdf_rotate", "pdf_cbz")
            source == SourceFormat.EPUB -> listOf("ebook_txt", "ebook_md", "ebook_html")
            source in setOf(SourceFormat.FB2, SourceFormat.MOBI) -> listOf("ebook_epub", "ebook_txt", "ebook_html", "ebook_md")
            source in setOf(SourceFormat.TXT, SourceFormat.MARKDOWN, SourceFormat.HTML) -> listOf("ebook_epub", "ebook_txt", "ebook_html")
            source == SourceFormat.JSON -> listOf("json_csv", "json_yaml")
            source == SourceFormat.YAML -> listOf("yaml_json")
            source == SourceFormat.ZIP || source == SourceFormat.CBZ || source == SourceFormat.SEVEN_ZIP ||
                source == SourceFormat.RAR || source == SourceFormat.TAR || source == SourceFormat.GZ ->
                listOf("archive_extract", "pack_zip")
            source.family == FormatFamily.PALETTE -> listOf("palette_swatch", "palette_gpl", "palette_json", "palette_hex")
            source in setOf(SourceFormat.M3U, SourceFormat.PLS, SourceFormat.XSPF) ->
                listOf("playlist_m3u", "playlist_pls", "playlist_xspf")
            source in setOf(SourceFormat.JPG, SourceFormat.PNG, SourceFormat.WEBP) -> emptyList()
            source.family == FormatFamily.SUBTITLE -> subtitlePeerOrder(source)
            source == SourceFormat.XLSX -> listOf("xlsx_csv")
            source in setOf(SourceFormat.CSV, SourceFormat.TSV) -> listOf("csv_xlsx", "csv_json", "csv_vcf", "csv_ics")
            source == SourceFormat.VCF -> listOf("vcf_csv")
            source == SourceFormat.ICS -> listOf("ics_csv")
            source == SourceFormat.GEOJSON -> listOf("geojson_kml", "geojson_gpx", "geojson_csv")
            source == SourceFormat.KML -> listOf("kml_geojson", "kml_gpx", "kml_csv")
            source == SourceFormat.GPX -> listOf("gpx_geojson", "gpx_kml", "gpx_csv")
            source == SourceFormat.STL -> listOf("stl_obj")
            source == SourceFormat.OBJ -> listOf("obj_stl")
            source == SourceFormat.EML -> listOf("eml_html", "eml_txt", "eml_zip")
            source == SourceFormat.BZ2 || source == SourceFormat.XZ -> listOf("archive_extract")
            source == SourceFormat.CBR -> listOf("cbr_pdf", "archive_extract")
            source == SourceFormat.CB7 -> listOf("cb7_pdf", "archive_extract")
            source == SourceFormat.PPTX -> listOf("pptx_txt", "pptx_md")
            source == SourceFormat.ODF -> listOf("odf_md", "odf_txt", "odf_csv")
            source == SourceFormat.MHTML -> listOf("mhtml_html", "mhtml_txt")
            source == SourceFormat.TTF -> listOf("ttf_woff")
            source == SourceFormat.WOFF -> listOf("woff_ttf")
            source == SourceFormat.INI -> listOf("ini_json")
            source == SourceFormat.PROPERTIES -> listOf("prop_json")
            source == SourceFormat.TOML -> listOf("toml_json")
            source == SourceFormat.XML -> listOf("xml_json")
            source == SourceFormat.RST -> listOf("rst_md", "rst_html")
            source == SourceFormat.ADOC -> listOf("adoc_md", "adoc_html")
            source == SourceFormat.ORG -> listOf("org_md", "org_html")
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
        SourceFormat.SMI, SourceFormat.TTML -> listOf("subtitle_srt", "subtitle_vtt", "subtitle_ass")
        SourceFormat.MICRODVD -> listOf("subtitle_srt", "subtitle_vtt", "subtitle_ass")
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
            SourceFormat.CAF -> preset.targetToken == "CAF"
            SourceFormat.AU -> preset.targetToken == "AU"
            SourceFormat.AC3 -> preset.targetToken == "AC3"
            else -> false
        }
        ConversionMode.IMAGE -> preset.targetToken == source.name ||
            (preset.targetToken == "JPG" && source == SourceFormat.JPG)
        ConversionMode.SUBTITLE -> preset.targetToken == source.extensionName() || (source == SourceFormat.MICRODVD && preset.targetToken == "sub")
        ConversionMode.XLSX_TO_CSV -> false
        ConversionMode.CSV_TO_XLSX -> false
        ConversionMode.DOCX_TO_TEXT -> false
        ConversionMode.VECTOR -> (preset.targetToken == "svgz" && source == SourceFormat.SVGZ) ||
            (preset.targetToken == "svg" && source == SourceFormat.SVG)
        ConversionMode.PLAYLIST -> preset.targetToken == source.name.lowercase()
        ConversionMode.PALETTE -> when (source) {
            SourceFormat.PAL_GPL -> preset.targetToken == "gpl"
            SourceFormat.PAL_RIFF -> preset.targetToken == "pal"
            SourceFormat.PAL_ACT -> preset.targetToken == "act"
            else -> false
        }
        ConversionMode.EBOOK -> preset.targetToken == source.name.lowercase() ||
            (source == SourceFormat.MARKDOWN && preset.targetToken == "md")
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
            TargetPreset("svgz_svg", "SVG", "SVGZ 解压为 SVG", ConversionMode.VECTOR, "svg", "svgz svg 解压矢量", "还原 SVGZ 为普通 SVG 文本"),
            TargetPreset("subtitle_smi", "SAMI", "字幕转 SAMI (.smi)", ConversionMode.SUBTITLE, "smi", "smi sami 字幕 韩语字幕", "SAMI 文本字幕"),
            TargetPreset("subtitle_ttml", "TTML", "字幕转 TTML (.ttml)", ConversionMode.SUBTITLE, "ttml", "ttml dfxp 字幕 xml字幕", "TTML XML 字幕"),

            TargetPreset("ebook_epub", "EPUB", "电子书/文本合成 EPUB", ConversionMode.EBOOK, "epub", "epub 电子书 epub生成 txt转epub mobi fb2", "标准 EPUB 电子书",
                sourceWhitelist = setOf(SourceFormat.EPUB, SourceFormat.FB2, SourceFormat.MOBI, SourceFormat.TXT, SourceFormat.MARKDOWN, SourceFormat.HTML)),
            TargetPreset("ebook_txt", "TXT", "电子书提取 TXT 文本", ConversionMode.EBOOK, "txt", "epub fb2 mobi txt 电子书提取 小说", "按章节提取纯文本",
                sourceWhitelist = setOf(SourceFormat.EPUB, SourceFormat.FB2, SourceFormat.MOBI, SourceFormat.TXT, SourceFormat.MARKDOWN, SourceFormat.HTML)),
            TargetPreset("ebook_html", "HTML", "电子书转 HTML 网页", ConversionMode.EBOOK, "html", "epub fb2 mobi html 网页电子书", "带章节排版的 HTML",
                sourceWhitelist = setOf(SourceFormat.EPUB, SourceFormat.FB2, SourceFormat.MOBI, SourceFormat.TXT, SourceFormat.MARKDOWN, SourceFormat.HTML)),
            TargetPreset("ebook_md", "Markdown", "电子书转 Markdown", ConversionMode.EBOOK, "md", "epub fb2 mobi markdown md 笔记", "带标题层级的 Markdown",
                sourceWhitelist = setOf(SourceFormat.EPUB, SourceFormat.FB2, SourceFormat.MOBI, SourceFormat.TXT, SourceFormat.MARKDOWN, SourceFormat.HTML)),
            TargetPreset("cbz_pdf", "PDF", "漫画 CBZ 转 PDF", ConversionMode.CBZ_TO_PDF, "pdf", "cbz 漫画转pdf cbz pdf 漫画", "漫画页按序合成 PDF", sourceWhitelist = setOf(SourceFormat.CBZ, SourceFormat.ZIP)),
            TargetPreset("pdf_cbz", "CBZ", "PDF 转漫画 CBZ", ConversionMode.PDF_TO_CBZ, "cbz", "pdf cbz 漫画 cbz压缩包", "PDF 页面打包为 CBZ", sourceWhitelist = setOf(SourceFormat.PDF)),
            TargetPreset("pdf_merge", "合并 PDF", "合并多个 PDF", ConversionMode.PDF_MERGE, "pdf", "pdf合并 合并pdf merge 拼接pdf", "保留原页面矢量质量", combineInputs = true, sourceWhitelist = setOf(SourceFormat.PDF)),
            TargetPreset("pdf_extract", "提取页", "PDF 按页码范围提取", ConversionMode.PDF_EXTRACT, "pdf", "pdf拆分 提取页面 删页 页码范围 pdf提取", "只保留指定页，清晰不失真", sourceWhitelist = setOf(SourceFormat.PDF)),
            TargetPreset("pack_zip", "打包 ZIP", "打包为 ZIP 压缩包", ConversionMode.ARCHIVE_PACK, "zip", "打包 zip 压缩包 压缩文件", "任意文件打包 ZIP", combineInputs = true),
            TargetPreset("pack_7z", "打包 7Z", "打包为 7Z 压缩包", ConversionMode.ARCHIVE_PACK, "7z", "打包 7z 压缩包 7zip", "LZMA2 高压缩比", combineInputs = true),
            TargetPreset("pack_tar", "打包 TAR", "打包为 TAR 归档", ConversionMode.ARCHIVE_PACK, "tar", "tar 打包 归档", "不压缩仅归档", combineInputs = true),
            TargetPreset("pack_targz", "打包 TAR.GZ", "打包为 TAR.GZ 压缩包", ConversionMode.ARCHIVE_PACK, "tar.gz", "tar.gz tgz 打包 压缩 linux", "TAR + GZip 压缩", combineInputs = true),
            TargetPreset("archive_extract", "解压", "解压压缩包", ConversionMode.ARCHIVE_EXTRACT, "extract", "解压 zip 7z rar tar gz tgz 解压缩", "ZIP / 7Z / RAR / TAR / GZ 解压"),
            TargetPreset("palette_gpl", "GPL 色板", "调色板转 GIMP GPL", ConversionMode.PALETTE, "gpl", "gpl gimp 调色板 色板", "GIMP 调色板文本", sourceWhitelist = setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)),
            TargetPreset("palette_pal", "PAL 色板", "调色板转 Windows PAL", ConversionMode.PALETTE, "pal", "pal riff jasc 调色板 色板", "RIFF PAL 二进制色板", sourceWhitelist = setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)),
            TargetPreset("palette_act", "ACT 色表", "调色板转 Adobe ACT", ConversionMode.PALETTE, "act", "act adobe 色表 photoshop 调色板", "Adobe ACT（最多 256 色）", sourceWhitelist = setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)),
            TargetPreset("palette_hex", "HEX 列表", "调色板转 HEX 列表", ConversionMode.PALETTE, "hex", "hex 颜色代码 色值 txt 色卡", "#RRGGBB 列表文本", sourceWhitelist = setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)),
            TargetPreset("palette_json", "JSON 色值", "调色板转 JSON", ConversionMode.PALETTE, "json", "json 调色板 色值 颜色", "颜色数组 JSON", sourceWhitelist = setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)),
            TargetPreset("palette_swatch", "色卡 PNG", "生成调色板色卡图片", ConversionMode.PALETTE, "swatch", "色卡 色板图片 色块 png swatch", "生成彩色色卡图片存相册", sourceWhitelist = setOf(SourceFormat.PAL_GPL, SourceFormat.PAL_RIFF, SourceFormat.PAL_ACT)),
            TargetPreset("playlist_m3u", "M3U", "播放列表转 M3U", ConversionMode.PLAYLIST, "m3u", "m3u m3u8 播放列表 playlist", "UTF-8 M3U", sourceWhitelist = setOf(SourceFormat.M3U, SourceFormat.PLS, SourceFormat.XSPF)),
            TargetPreset("playlist_pls", "PLS", "播放列表转 PLS", ConversionMode.PLAYLIST, "pls", "pls 播放列表 playlist", "INI 结构 PLS 列表", sourceWhitelist = setOf(SourceFormat.M3U, SourceFormat.PLS, SourceFormat.XSPF)),
            TargetPreset("playlist_xspf", "XSPF", "播放列表转 XSPF", ConversionMode.PLAYLIST, "xspf", "xspf xml 播放列表", "XML 标准播放列表", sourceWhitelist = setOf(SourceFormat.M3U, SourceFormat.PLS, SourceFormat.XSPF)),
            TargetPreset("md_html", "HTML", "Markdown 转 HTML", ConversionMode.MARKUP_DATA, "html", "markdown md 转html 网页", "带基础样式的 HTML 文档", sourceWhitelist = setOf(SourceFormat.MARKDOWN)),
            TargetPreset("md_txt", "纯文本", "Markdown 转纯文本", ConversionMode.MARKUP_DATA, "txt", "markdown md 纯文本 去标记", "去除 Markdown 标记", sourceWhitelist = setOf(SourceFormat.MARKDOWN)),
            TargetPreset("html_md", "Markdown", "HTML 网页转 Markdown", ConversionMode.MARKUP_DATA, "md", "html htm 网页转markdown md 提取正文", "保留标题/链接/列表", sourceWhitelist = setOf(SourceFormat.HTML)),
            TargetPreset("html_txt", "纯文本", "HTML 网页提取纯文本", ConversionMode.MARKUP_DATA, "txt", "html htm 网页提取文字 去标签", "去除脚本样式与标签", sourceWhitelist = setOf(SourceFormat.HTML)),
            TargetPreset("csv_json", "JSON", "CSV 表格转 JSON", ConversionMode.MARKUP_DATA, "json", "csv json 表格转json 数据", "表头作为字段名的对象数组", sourceWhitelist = setOf(SourceFormat.CSV, SourceFormat.TSV)),
            TargetPreset("json_csv", "CSV", "JSON 数据转 CSV 表格", ConversionMode.MARKUP_DATA, "csv", "json csv 表格 转换 excel", "对象数组展开成表格列", sourceWhitelist = setOf(SourceFormat.JSON)),
            TargetPreset("json_yaml", "YAML", "JSON 转 YAML", ConversionMode.MARKUP_DATA, "yaml", "json yaml yml 配置转换", "结构化 YAML 输出", sourceWhitelist = setOf(SourceFormat.JSON)),
            TargetPreset("yaml_json", "JSON", "YAML 转 JSON", ConversionMode.MARKUP_DATA, "json", "yaml yml json 配置转换", "安全解析并转 JSON", sourceWhitelist = setOf(SourceFormat.YAML))
        )

        val audioSources = SourceFormat.entries.filter { it.family == FormatFamily.AUDIO }.toSet()
        val vcfCsvSources = setOf(SourceFormat.CSV, SourceFormat.TSV)
        list += listOf(
            // vCard / iCalendar
            TargetPreset("vcf_csv", "CSV 表格", "vCard 通讯录转 CSV 表格", ConversionMode.VCF, "csv", "vcf vcard 通讯录 联系人 csv 导出 表格", "导出姓名/电话/邮箱/公司等字段", sourceWhitelist = setOf(SourceFormat.VCF)),
            TargetPreset("csv_vcf", "VCF 通讯录", "CSV 表格转 vCard 通讯录", ConversionMode.VCF, "vcf", "csv 转 vcf vcard 通讯录 联系人 导入手机 表格转通讯录", "识别姓名/电话/手机/邮箱/公司等表头", sourceWhitelist = vcfCsvSources),
            TargetPreset("ics_csv", "CSV 表格", "iCalendar 日程转 CSV 表格", ConversionMode.ICS, "csv", "ics icalendar 日历 日程 转 csv 表格 导出", "导出标题/起止时间/地点/描述", sourceWhitelist = setOf(SourceFormat.ICS)),
            TargetPreset("csv_ics", "ICS 日历", "CSV 表格转 iCalendar 日程", ConversionMode.ICS, "ics", "csv 转 ics icalendar 日历 日程 批量生成日程", "识别标题/开始/结束/地点/描述表头", sourceWhitelist = vcfCsvSources),

            // GeoJSON / KML / GPX / CSV
            TargetPreset("geojson_kml", "KML", "GeoJSON 转 KML", ConversionMode.GEO, "kml", "geojson json 转 kml 谷歌地球 地理 地图 点线面", "生成标准 KML 2.2 Placemark", sourceWhitelist = setOf(SourceFormat.GEOJSON)),
            TargetPreset("geojson_gpx", "GPX", "GeoJSON 转 GPX", ConversionMode.GEO, "gpx", "geojson 转 gpx 轨迹 航点 户外 gps", "航点输出 wpt，线面输出轨迹", sourceWhitelist = setOf(SourceFormat.GEOJSON)),
            TargetPreset("geojson_csv", "CSV 坐标", "GeoJSON 转经纬度 CSV", ConversionMode.GEO, "csv", "geojson 提取经纬度 csv 坐标点表 地图", "展开每个坐标为经纬度行", sourceWhitelist = setOf(SourceFormat.GEOJSON)),
            TargetPreset("kml_geojson", "GeoJSON", "KML 转 GeoJSON", ConversionMode.GEO, "geojson", "kml 谷歌地球 转 geojson json 地图 坐标", "解析 Placemark 点/线/多边形", sourceWhitelist = setOf(SourceFormat.KML)),
            TargetPreset("kml_gpx", "GPX", "KML 转 GPX", ConversionMode.GEO, "gpx", "kml 转 gpx 轨迹 航点", "转换轨迹与航点", sourceWhitelist = setOf(SourceFormat.KML)),
            TargetPreset("kml_csv", "CSV 坐标", "KML 转经纬度 CSV", ConversionMode.GEO, "csv", "kml 提取经纬度 csv 坐标点 导出坐标", "提取 Placemark 坐标", sourceWhitelist = setOf(SourceFormat.KML)),
            TargetPreset("gpx_geojson", "GeoJSON", "GPX 轨迹转 GeoJSON", ConversionMode.GEO, "geojson", "gpx 轨迹 转 geojson 航点 户外", "航点转 Point，轨迹转 LineString", sourceWhitelist = setOf(SourceFormat.GPX)),
            TargetPreset("gpx_kml", "KML", "GPX 轨迹转 KML", ConversionMode.GEO, "kml", "gpx 轨迹 转 kml 谷歌地球", "轨迹与航点转 KML", sourceWhitelist = setOf(SourceFormat.GPX)),
            TargetPreset("gpx_csv", "CSV 坐标", "GPX 轨迹导出 CSV 坐标表", ConversionMode.GEO, "csv", "gpx 轨迹 提取经纬度 csv 航点表", "导出每个轨迹点经纬度与高程", sourceWhitelist = setOf(SourceFormat.GPX)),

            // 3D mesh models
            TargetPreset("stl_obj", "OBJ 模型", "STL 模型转 OBJ", ConversionMode.MESH, "obj", "stl 3d 模型 转 obj 三角面 mesh 建模 切片 3d打印", "支持二进制与 ASCII STL", sourceWhitelist = setOf(SourceFormat.STL)),
            TargetPreset("obj_stl", "STL 模型", "OBJ 模型转 STL（3D 打印）", ConversionMode.MESH, "stl", "obj 模型 转 stl 3d打印 三角面 切片 mesh", "输出二进制 STL 并计算面法线", sourceWhitelist = setOf(SourceFormat.OBJ)),

            // EML mail extraction
            TargetPreset("eml_html", "HTML 网页", "EML 邮件转 HTML 网页", ConversionMode.EML, "html", "eml 邮件 mail 转 html 网页 查看 正文", "解码 MIME 编码，保留正文排版", sourceWhitelist = setOf(SourceFormat.EML)),
            TargetPreset("eml_txt", "TXT 正文", "EML 邮件提取纯文本正文", ConversionMode.EML, "txt", "eml 邮件 提取文字 txt 正文 纯文本", "提取邮件头与纯文本正文", sourceWhitelist = setOf(SourceFormat.EML)),
            TargetPreset("eml_zip", "附件 ZIP", "EML 邮件提取全部附件打包 ZIP", ConversionMode.EML, "zip", "eml 提取附件 邮件附件 zip 打包 导出附件", "自动解析多段 MIME 附件与文件名编码", sourceWhitelist = setOf(SourceFormat.EML)),

            // Audio tools (merge / speed / trim / stream copy)
            TargetPreset("audio_merge_mp3", "拼接 MP3", "音频拼接合并为 MP3", ConversionMode.AUDIO_TOOL, "merge_mp3", "音频拼接 合并音频 拼接音乐 连接mp3 concat merge 多段合一", "统一采样率后无缝拼接成一个 MP3", combineInputs = true, sourceWhitelist = audioSources),
            TargetPreset("audio_merge_m4a", "拼接 M4A", "音频拼接合并为 M4A", ConversionMode.AUDIO_TOOL, "merge_m4a", "音频拼接 合并 m4a 语音 录音 连接", "多段录音按顺序拼接为一个 M4A", combineInputs = true, sourceWhitelist = audioSources),
            TargetPreset("audio_merge_flac", "拼接 FLAC", "音频拼接合并为 FLAC 无损", ConversionMode.AUDIO_TOOL, "merge_flac", "音频拼接 flac 无损 合并", "多段音频无损拼接为 FLAC", combineInputs = true, sourceWhitelist = audioSources),
            TargetPreset("audio_speed", "M4A", "音频变速不变调", ConversionMode.AUDIO_TOOL, "speed_m4a", "音频变速 倍速 变调 不变调 0.75 1.5 2.0 语速 播客 倍速播放 speed", "用 atempo 滤镜改变播放速度不改变音调", sourceWhitelist = audioSources),
            TargetPreset("audio_trim", "M4A", "音频裁剪时间段", ConversionMode.AUDIO_TOOL, "trim_m4a", "音频裁剪 剪切 截取 铃声 片段 掐头去尾 trim cut", "按开始/结束时间截取音频片段", sourceWhitelist = audioSources),
            TargetPreset("audio_copy", "直拷 M4A", "原音轨无损直拷为 M4A", ConversionMode.AUDIO_TOOL, "copy_m4a", "音轨直拷 不重编码 秒提取 m4a copy 原音质 提取音轨", "AAC/MP3/ALAC/AC3 原编码直接封装不重编码", sourceWhitelist = audioSources),

            // PDF tools
            TargetPreset("pdf_rotate", "PDF 旋转", "PDF 页面旋转方向", ConversionMode.PDF_ROTATE, "pdf", "pdf 旋转 rotate 方向 90 180 270 横竖 倒置", "按页码范围旋转，保留矢量清晰度", sourceWhitelist = setOf(SourceFormat.PDF)),
            TargetPreset("pdf_split_zip", "拆分 ZIP", "PDF 按 N 页拆分成多个 PDF 打包", ConversionMode.PDF_SPLIT, "zip", "pdf 拆分 split 切割 每n页 分成多个 打包 zip", "按每份页数拆分为独立 PDF 并打包 ZIP", sourceWhitelist = setOf(SourceFormat.PDF)),

            // TAR.XZ packing
            TargetPreset("pack_tarxz", "打包 TAR.XZ", "打包为 TAR.XZ 高压缩归档", ConversionMode.ARCHIVE_PACK, "tar.xz", "tar.xz txz 打包 归档 xz 高压缩率 linux", "比 TAR.GZ 更小的归档体积", combineInputs = true)
        )

        list += listOf(
            // Office text extraction (PPTX / ODF)
            TargetPreset("pptx_txt", "TXT 文本", "PPTX 幻灯片提取文本与备注", ConversionMode.OFFICE_EXTRA, "txt", "pptx powerpoint 提取文字 文本 备注 txt 演示文稿", "按页提取正文与演讲者备注", sourceWhitelist = setOf(SourceFormat.PPTX)),
            TargetPreset("pptx_md", "Markdown", "PPTX 提取为 Markdown", ConversionMode.OFFICE_EXTRA, "md", "pptx 转 markdown md 幻灯片文字提取", "分页标题 + 正文 + 备注", sourceWhitelist = setOf(SourceFormat.PPTX)),
            TargetPreset("odf_md", "Markdown", "ODT 文字文档转 Markdown", ConversionMode.OFFICE_EXTRA, "md", "odf odt openoffice libreoffice 转 markdown md 文字", "保留标题层级", sourceWhitelist = setOf(SourceFormat.ODF)),
            TargetPreset("odf_txt", "TXT 文本", "ODF 文档提取 TXT 文本", ConversionMode.OFFICE_EXTRA, "txt", "odf odt ods 提取文本 txt 纯文本", "提取正文或单元格文本", sourceWhitelist = setOf(SourceFormat.ODF)),
            TargetPreset("odf_csv", "CSV 表格", "ODS 表格导出 CSV", ConversionMode.OFFICE_EXTRA, "csv", "ods odf 表格 csv excel 导出 电子表格", "适用于 ODS 电子表格（ODT 文字请选 Markdown/TXT）", sourceWhitelist = setOf(SourceFormat.ODF)),

            // PSD composite preview image
            TargetPreset("psd_png", "PNG 图片", "PSD 导出合成预览 PNG", ConversionMode.PSD, "png", "psd photoshop 合成图 预览 导出 png 无损", "读取 PSD 内嵌合成图（不拆图层）", sourceWhitelist = setOf(SourceFormat.PSD)),
            TargetPreset("psd_jpg", "JPG 图片", "PSD 导出合成预览 JPG", ConversionMode.PSD, "jpg", "psd photoshop 转 jpg 预览图 导出", "读取 PSD 内嵌合成预览导出 JPG", sourceWhitelist = setOf(SourceFormat.PSD)),

            // CBR / CB7 comics to PDF
            TargetPreset("cbr_pdf", "PDF 漫画", "CBR 漫画转 PDF", ConversionMode.CBZ_TO_PDF, "pdf", "cbr 漫画 转 pdf rar 漫画 压缩包", "按文件名自然排序合成 PDF", sourceWhitelist = setOf(SourceFormat.CBR)),
            TargetPreset("cb7_pdf", "PDF 漫画", "CB7 漫画转 PDF", ConversionMode.CBZ_TO_PDF, "pdf", "cb7 漫画 转 pdf 7z 漫画 压缩包", "7Z 漫画包按序转 PDF", sourceWhitelist = setOf(SourceFormat.CB7)),

            // Audio filters (loudnorm / denoise / fade / gain / voice clean)
            TargetPreset("audio_loudnorm_mp3", "响度 MP3", "音频响度标准化为 MP3", ConversionMode.AUDIO_TOOL, "loudnorm_mp3", "响度标准化 loudnorm 音量统一 -16 lufs 播客 音量均衡", "EBU R128 响度标准化到 -16 LUFS", sourceWhitelist = audioSources),
            TargetPreset("audio_loudnorm_m4a", "响度 M4A", "音频响度标准化为 M4A", ConversionMode.AUDIO_TOOL, "loudnorm_m4a", "响度标准化 音量统一 loudnorm m4a", "统一音量避免忽大忽小", sourceWhitelist = audioSources),
            TargetPreset("audio_denoise", "M4A", "音频 FFT 降噪去底噪", ConversionMode.AUDIO_TOOL, "denoise_m4a", "降噪 去底噪 录音降噪 fft afftdn denoise 杂音", "FFT 频域降噪抑制环境底噪", sourceWhitelist = audioSources),
            TargetPreset("audio_fade", "M4A", "音频淡入淡出效果", ConversionMode.AUDIO_TOOL, "fade_m4a", "淡入 淡出 渐强 渐弱 fade 音频开头结尾", "自定义开头淡入与结尾淡出秒数", sourceWhitelist = audioSources),
            TargetPreset("audio_gain", "M4A", "音频音量增益调整", ConversionMode.AUDIO_TOOL, "gain_m4a", "音量增益 调大音量 放大音量 减小音量 volume gain 分贝", "按 dB 调整音量大小", sourceWhitelist = audioSources),
            TargetPreset("audio_voice_clean", "M4A", "人声清理（低切去喷麦+轻降噪）", ConversionMode.AUDIO_TOOL, "clean_m4a", "人声清理 去喷麦 低切 录音清晰 电流声 highpass", "80Hz 低切滤除喷麦低频配合轻度降噪", sourceWhitelist = audioSources),

            // MHTML web archive
            TargetPreset("mhtml_html", "HTML", "MHTML 网页归档转单文件 HTML", ConversionMode.MHTML, "html", "mhtml mht 网页归档 转 html 单文件 网页保存", "内嵌图片转 base64 单文件离线可看", sourceWhitelist = setOf(SourceFormat.MHTML)),
            TargetPreset("mhtml_txt", "TXT 正文", "MHTML 提取网页纯文本", ConversionMode.MHTML, "txt", "mhtml mht 提取文字 正文 txt 网页文本", "提取网页正文文字", sourceWhitelist = setOf(SourceFormat.MHTML)),

            // MicroDVD subtitle output
            TargetPreset("subtitle_sub", "MicroDVD", "字幕转 MicroDVD (.sub)", ConversionMode.SUBTITLE, "sub", "sub microdvd 字幕 帧率 fps", "帧率字幕格式，可选输出帧率", sourceWhitelist = null),

            // Font TTF <-> WOFF
            TargetPreset("ttf_woff", "WOFF 字体", "TTF 字体压缩为 WOFF", ConversionMode.FONT_CONVERT, "woff", "ttf otf 转 woff 字体 网页字体 压缩 font", "SFNT 表 zlib 压缩生成 WOFF 1.0", sourceWhitelist = setOf(SourceFormat.TTF)),
            TargetPreset("woff_ttf", "TTF 字体", "WOFF 字体还原为 TTF", ConversionMode.FONT_CONVERT, "ttf", "woff 转 ttf 字体解压 还原字体", "解压还原 SFNT 并重算校验和", sourceWhitelist = setOf(SourceFormat.WOFF)),

            // QR code generate / decode
            TargetPreset("qr_generate", "二维码 PNG", "文本生成二维码图片", ConversionMode.QR, "qr_png", "二维码 生成 制作 qrcode qr 图片 文本转二维码", "在参数中输入文字或读取文本文件生成", sourceWhitelist = setOf(SourceFormat.TXT, SourceFormat.MARKDOWN)),
            TargetPreset("qr_decode", "TXT 内容", "图片二维码/条码识别", ConversionMode.QR, "qr_txt", "二维码 识别 扫描 解码 扫码 提取链接 条形码 qrcode", "识别图片中的二维码或条码并导出文本", sourceWhitelist = setOf(SourceFormat.JPG, SourceFormat.PNG, SourceFormat.WEBP, SourceFormat.BMP, SourceFormat.GIF, SourceFormat.TIFF)),

            // Structured data <-> JSON
            TargetPreset("xml_json", "JSON", "XML 转 JSON", ConversionMode.STRUCTURED_DATA, "json", "xml 转 json 数据格式 转换", "属性以 @ 前缀，文本为 #text", sourceWhitelist = setOf(SourceFormat.XML)),
            TargetPreset("json_xml", "XML", "JSON 转 XML", ConversionMode.STRUCTURED_DATA, "xml", "json 转 xml 配置 数据转换", "对象/数组生成 XML 元素结构", sourceWhitelist = setOf(SourceFormat.JSON)),
            TargetPreset("ini_json", "JSON", "INI 配置转 JSON", ConversionMode.STRUCTURED_DATA, "json", "ini conf 配置 转 json", "段落转嵌套对象", sourceWhitelist = setOf(SourceFormat.INI)),
            TargetPreset("json_ini", "INI", "JSON 转 INI 配置", ConversionMode.STRUCTURED_DATA, "ini", "json 转 ini 配置 生成", "生成标准 INI 段与键值", sourceWhitelist = setOf(SourceFormat.JSON)),
            TargetPreset("prop_json", "JSON", "Properties 转 JSON", ConversionMode.STRUCTURED_DATA, "json", "properties java 配置 转 json unicode 编码", "支持 \\uXXXX 与续行解析", sourceWhitelist = setOf(SourceFormat.PROPERTIES)),
            TargetPreset("json_prop", "Properties", "JSON 转 Properties", ConversionMode.STRUCTURED_DATA, "properties", "json 转 properties java 配置 生成", "输出标准 Java Properties 编码", sourceWhitelist = setOf(SourceFormat.JSON)),
            TargetPreset("toml_json", "JSON", "TOML 配置转 JSON", ConversionMode.STRUCTURED_DATA, "json", "toml 配置 转 json cargo pyproject", "解析 TOML 表、键值与数组", sourceWhitelist = setOf(SourceFormat.TOML)),
            TargetPreset("json_toml", "TOML", "JSON 转 TOML 配置", ConversionMode.STRUCTURED_DATA, "toml", "json 转 toml 配置 生成 现代配置", "生成标准 TOML 表格配置", sourceWhitelist = setOf(SourceFormat.JSON)),

            // RST / AsciiDoc / Org -> Markdown / HTML / TXT
            TargetPreset("rst_md", "Markdown", "reStructuredText 转 Markdown", ConversionMode.LIGHT_MARKUP, "md", "rst restructuredtext python 文档 转 markdown md", "基础标题/列表/代码块子集", sourceWhitelist = setOf(SourceFormat.RST)),
            TargetPreset("rst_html", "HTML", "reStructuredText 转 HTML", ConversionMode.LIGHT_MARKUP, "html", "rst 转 html 网页", "基础子集转 HTML 文档", sourceWhitelist = setOf(SourceFormat.RST)),
            TargetPreset("rst_txt", "纯文本", "reStructuredText 提取纯文本", ConversionMode.LIGHT_MARKUP, "txt", "rst 提取纯文本 txt", "去除标记输出纯文本", sourceWhitelist = setOf(SourceFormat.RST)),
            TargetPreset("adoc_md", "Markdown", "AsciiDoc 转 Markdown", ConversionMode.LIGHT_MARKUP, "md", "adoc asciidoc 转 markdown md", "标题/粗斜体/代码块子集转换", sourceWhitelist = setOf(SourceFormat.ADOC)),
            TargetPreset("adoc_html", "HTML", "AsciiDoc 转 HTML", ConversionMode.LIGHT_MARKUP, "html", "adoc asciidoc 转 html", "基础子集转 HTML", sourceWhitelist = setOf(SourceFormat.ADOC)),
            TargetPreset("adoc_txt", "纯文本", "AsciiDoc 提取纯文本", ConversionMode.LIGHT_MARKUP, "txt", "adoc asciidoc 提取纯文本 txt", "去标记输出纯文本", sourceWhitelist = setOf(SourceFormat.ADOC)),
            TargetPreset("org_md", "Markdown", "Org 文档转 Markdown", ConversionMode.LIGHT_MARKUP, "md", "org emacs orgmode 转 markdown md", "星号标题/链接/源码块转换", sourceWhitelist = setOf(SourceFormat.ORG)),
            TargetPreset("org_html", "HTML", "Org 文档转 HTML", ConversionMode.LIGHT_MARKUP, "html", "org 转 html 网页", "基础子集转 HTML", sourceWhitelist = setOf(SourceFormat.ORG)),
            TargetPreset("org_txt", "纯文本", "Org 提取纯文本", ConversionMode.LIGHT_MARKUP, "txt", "org 提取纯文本 txt", "去标记输出纯文本", sourceWhitelist = setOf(SourceFormat.ORG))
        )

        return list.distinctBy { it.id }
    }
}
