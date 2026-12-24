package com.yule.morph.conversion

import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json

enum class FormatFamily {
    AUDIO,
    VIDEO,
    IMAGE,
    PDF,
    OFFICE,
    SPREADSHEET,
    SUBTITLE,
    SVG,
    ARCHIVE,
    PALETTE,
    TEXT,
    UNKNOWN
}

enum class SourceFormat(val label: String, val family: FormatFamily, val extensions: Set<String>) {
    MP3("MP3 音频", FormatFamily.AUDIO, setOf("mp3")),
    M4A("M4A 音频", FormatFamily.AUDIO, setOf("m4a")),
    AAC("AAC 音频流", FormatFamily.AUDIO, setOf("aac")),
    WAV("WAV 音频", FormatFamily.AUDIO, setOf("wav")),
    FLAC("FLAC 无损音频", FormatFamily.AUDIO, setOf("flac")),
    OGG("OGG 音频", FormatFamily.AUDIO, setOf("ogg")),
    OPUS("OPUS 音频", FormatFamily.AUDIO, setOf("opus")),
    WMA("WMA 音频", FormatFamily.AUDIO, setOf("wma")),
    AIFF("AIFF 音频", FormatFamily.AUDIO, setOf("aiff", "aif")),
    AC3("AC3 音频", FormatFamily.AUDIO, setOf("ac3")),
    AMR("AMR 语音", FormatFamily.AUDIO, setOf("amr")),
    APE("APE 无损音频", FormatFamily.AUDIO, setOf("ape")),
    WAVPACK("WavPack 音频", FormatFamily.AUDIO, setOf("wv")),
    TTA("TTA 无损音频", FormatFamily.AUDIO, setOf("tta")),
    DSD("DSD 音频", FormatFamily.AUDIO, setOf("dsf", "dff")),
    CAF("CAF 音频", FormatFamily.AUDIO, setOf("caf")),
    AU("AU 音频", FormatFamily.AUDIO, setOf("au")),

    MP4("MP4 视频", FormatFamily.VIDEO, setOf("mp4", "m4v")),
    MOV("MOV 视频", FormatFamily.VIDEO, setOf("mov")),
    MKV("MKV 视频", FormatFamily.VIDEO, setOf("mkv")),
    WEBM("WebM 视频", FormatFamily.VIDEO, setOf("webm")),
    AVI("AVI 视频", FormatFamily.VIDEO, setOf("avi")),
    WMV("WMV 视频", FormatFamily.VIDEO, setOf("wmv")),
    FLV("FLV 视频", FormatFamily.VIDEO, setOf("flv")),
    MPEG("MPEG 视频", FormatFamily.VIDEO, setOf("mpg", "mpeg", "vob", "dat")),
    MPEG_TS("TS 视频流", FormatFamily.VIDEO, emptySet()),
    VIDEO_3GP("3GP 视频", FormatFamily.VIDEO, setOf("3gp", "3g2")),

    JPG("JPEG 图片", FormatFamily.IMAGE, setOf("jpg", "jpeg", "jfif")),
    PNG("PNG 图片", FormatFamily.IMAGE, setOf("png")),
    APNG("APNG 动态 PNG", FormatFamily.IMAGE, setOf("apng")),
    GIF("GIF 动图", FormatFamily.IMAGE, setOf("gif")),
    WEBP("WebP 图片", FormatFamily.IMAGE, setOf("webp")),
    BMP("BMP 位图", FormatFamily.IMAGE, setOf("bmp")),
    TIFF("TIFF 图片", FormatFamily.IMAGE, setOf("tif", "tiff")),
    HEIC("HEIC 图片", FormatFamily.IMAGE, setOf("heic", "heif")),
    AVIF("AVIF 图片", FormatFamily.IMAGE, setOf("avif")),
    ICO("ICO 图标", FormatFamily.IMAGE, setOf("ico")),
    ICNS("ICNS 苹果图标", FormatFamily.IMAGE, setOf("icns")),
    QOI("QOI 图片", FormatFamily.IMAGE, setOf("qoi")),
    PCX("PCX 图片", FormatFamily.IMAGE, setOf("pcx")),
    TGA("TGA 图片", FormatFamily.IMAGE, setOf("tga", "icb", "vda", "vst")),
    SGI("SGI 图片", FormatFamily.IMAGE, setOf("sgi", "rgb")),
    EXR("OpenEXR 图片", FormatFamily.IMAGE, setOf("exr")),
    PPM("PPM/Netpbm 位图", FormatFamily.IMAGE, setOf("ppm", "pgm", "pbm", "pnm", "pam")),
    JPEG2000("JPEG 2000 图片", FormatFamily.IMAGE, setOf("jp2", "j2k")),
    PSD("PSD 分层文件（暂不支持转换）", FormatFamily.IMAGE, setOf("psd", "psb")),
    DDS("DDS 贴图（暂不支持转换）", FormatFamily.IMAGE, setOf("dds")),

    PDF("PDF 文档", FormatFamily.PDF, setOf("pdf")),
    DOCX("Word 文档 (DOCX)", FormatFamily.OFFICE, setOf("docx")),
    PPTX("PowerPoint 演示文稿 (PPTX)", FormatFamily.OFFICE, setOf("pptx")),
    OLE_DOC("Office 97-2003 复合文档", FormatFamily.OFFICE, setOf("doc", "xls", "ppt")),
    ODF("OpenDocument 文档", FormatFamily.OFFICE, setOf("odt", "ods", "odp")),
    EPUB("EPUB 电子书", FormatFamily.OFFICE, setOf("epub")),

    XLSX("Excel 表格 (XLSX)", FormatFamily.SPREADSHEET, setOf("xlsx", "xlsm")),
    CSV("CSV 表格文本", FormatFamily.SPREADSHEET, setOf("csv")),
    TSV("TSV 制表符表格", FormatFamily.SPREADSHEET, setOf("tsv")),

    SRT("SRT 字幕", FormatFamily.SUBTITLE, setOf("srt")),
    VTT("WebVTT 字幕", FormatFamily.SUBTITLE, setOf("vtt")),
    ASS("ASS/SSA 字幕", FormatFamily.SUBTITLE, setOf("ass", "ssa")),
    LRC("LRC 歌词", FormatFamily.SUBTITLE, setOf("lrc")),
    SMI("SAMI 字幕 (.smi)", FormatFamily.SUBTITLE, setOf("smi")),
    TTML("TTML 字幕 (.ttml)", FormatFamily.SUBTITLE, setOf("ttml")),

    FB2("FB2 电子书", FormatFamily.OFFICE, setOf("fb2")),
    MOBI("MOBI 电子书", FormatFamily.OFFICE, setOf("mobi", "azw", "prc")),

    M3U("M3U 播放列表", FormatFamily.TEXT, setOf("m3u", "m3u8")),
    PLS("PLS 播放列表", FormatFamily.TEXT, setOf("pls")),
    XSPF("XSPF 播放列表", FormatFamily.TEXT, setOf("xspf")),

    PAL_GPL("GIMP 调色板", FormatFamily.PALETTE, setOf("gpl")),
    PAL_RIFF("PAL 调色板", FormatFamily.PALETTE, setOf("pal")),
    PAL_ACT("Adobe 色表 (.act)", FormatFamily.PALETTE, setOf("act")),

    SVG("SVG 矢量图", FormatFamily.SVG, setOf("svg")),
    SVGZ("SVGZ 压缩矢量图", FormatFamily.SVG, setOf("svgz")),

    ZIP("ZIP 压缩包", FormatFamily.ARCHIVE, setOf("zip")),
    CBZ("CBZ 漫画压缩包", FormatFamily.ARCHIVE, setOf("cbz")),
    APK("APK 安卓安装包", FormatFamily.ARCHIVE, setOf("apk")),
    RAR("RAR 压缩包", FormatFamily.ARCHIVE, setOf("rar")),
    SEVEN_ZIP("7Z 压缩包", FormatFamily.ARCHIVE, setOf("7z")),
    TAR("TAR 归档文件", FormatFamily.ARCHIVE, setOf("tar")),
    GZ("GZip 压缩文件", FormatFamily.ARCHIVE, setOf("gz")),
    BZ2("BZip2 压缩文件", FormatFamily.ARCHIVE, setOf("bz2", "tbz2")),
    XZ("XZ 压缩文件", FormatFamily.ARCHIVE, setOf("xz", "txz")),

    VCF("vCard 通讯录", FormatFamily.TEXT, setOf("vcf", "vcard")),
    ICS("iCalendar 日程", FormatFamily.TEXT, setOf("ics")),
    GEOJSON("GeoJSON 地理数据", FormatFamily.TEXT, setOf("geojson")),
    KML("KML 地理标记", FormatFamily.TEXT, setOf("kml")),
    GPX("GPX 轨迹文件", FormatFamily.TEXT, setOf("gpx")),
    STL("STL 3D 模型", FormatFamily.TEXT, setOf("stl")),
    OBJ("OBJ 3D 模型", FormatFamily.TEXT, setOf("obj")),
    EML("EML 邮件文件", FormatFamily.TEXT, setOf("eml")),
    MHTML("MHTML 网页归档 (.mht)", FormatFamily.TEXT, setOf("mht", "mhtml")),
    MICRODVD("MicroDVD 字幕 (.sub)", FormatFamily.SUBTITLE, setOf("sub")),
    CBR("CBR 漫画压缩包 (.cbr)", FormatFamily.ARCHIVE, setOf("cbr")),
    CB7("CB7 漫画压缩包 (.cb7)", FormatFamily.ARCHIVE, setOf("cb7")),
    TTF("TrueType/OpenType 字体", FormatFamily.TEXT, setOf("ttf", "otf")),
    WOFF("WOFF 网页字体 (.woff)", FormatFamily.TEXT, setOf("woff")),
    INI("INI 配置文件 (.ini)", FormatFamily.TEXT, setOf("ini")),
    PROPERTIES("Properties 配置文件", FormatFamily.TEXT, setOf("properties")),
    TOML("TOML 配置文件 (.toml)", FormatFamily.TEXT, setOf("toml")),
    RST("reStructuredText (.rst)", FormatFamily.TEXT, setOf("rst")),
    ADOC("AsciiDoc 文档 (.adoc)", FormatFamily.TEXT, setOf("adoc", "asciidoc")),
    ORG("Org 模式文档 (.org)", FormatFamily.TEXT, setOf("org")),

    TXT("纯文本", FormatFamily.TEXT, setOf("txt", "log")),
    MARKDOWN("Markdown 文本", FormatFamily.TEXT, setOf("md", "markdown")),
    HTML("HTML 网页", FormatFamily.TEXT, setOf("html", "htm")),
    JSON("JSON 数据", FormatFamily.TEXT, setOf("json")),
    XML("XML 文档", FormatFamily.TEXT, setOf("xml")),
    YAML("YAML 数据", FormatFamily.TEXT, setOf("yaml", "yml")),

    UNKNOWN("未识别的格式", FormatFamily.UNKNOWN, emptySet());

    companion object {
        private val extensionMap: Map<String, SourceFormat> by lazy {
            val map = mutableMapOf<String, SourceFormat>()
            for (entry in entries) {
                for (ext in entry.extensions) {
                    if (ext !in map) map[ext] = entry
                }
            }
            map
        }

        fun forExtension(extension: String): SourceFormat? = extensionMap[extension.trim().lowercase()]
    }
}

data class DetectionResult(
    val format: SourceFormat,
    val byContent: Boolean
)

object FormatDetector {
    private val srtTimestampRegex = Regex("""(?m)^\s*\d{1,2}:\d{2}:\d{2}[,.]\d{3}\s*-->""")
    private val lrcTagRegex = Regex("""(?m)^\s*\[\d{2}:\d{2}[.:]\d{2,3}\]""")

    fun decodeTextWithFallback(bytes: ByteArray): String {
        if (bytes.size >= 3 && (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB && (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xFE) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFE && (bytes[1].toInt() and 0xFF) == 0xFF) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("GB18030"))
        }
    }

    fun detect(header: ByteArray, fileName: String): DetectionResult {
        val ext = fileExtensionOf(fileName)
        val contentHit = detectByContent(header, ext)
        if (contentHit != null) return DetectionResult(contentHit, byContent = true)
        val extHit = SourceFormat.forExtension(ext)
        if (extHit != null && extHit != SourceFormat.UNKNOWN) return DetectionResult(extHit, byContent = false)
        return DetectionResult(SourceFormat.UNKNOWN, byContent = false)
    }

    private fun detectByContent(h: ByteArray, ext: String): SourceFormat? {
        if (h.isEmpty()) return null

        // ZIP-based containers (OOXML, EPUB, ODF, APK)
        if (h.size >= 4 && h[0] == 'P'.code.toByte() && h[1] == 'K'.code.toByte() &&
            ((h[2].toInt() and 0xFF) == 3 || (h[2].toInt() and 0xFF) == 5 || (h[2].toInt() and 0xFF) == 7)
        ) {
            return detectZipSubtype(h, ext)
        }

        // OLE2 compound files (legacy .doc/.xls/.ppt)
        if (startsWith(h, intArrayOf(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1))) return SourceFormat.OLE_DOC

        // RIFF family
        if (asciiAt(h, 0, "RIFF") && h.size >= 12) {
            when {
                asciiAt(h, 8, "WAVE") -> return SourceFormat.WAV
                asciiAt(h, 8, "AVI ") -> return SourceFormat.AVI
                asciiAt(h, 8, "WEBP") -> return SourceFormat.WEBP
                asciiAt(h, 8, "PAL ") -> return SourceFormat.PAL_RIFF
            }
        }

        if (asciiAt(h, 0, "OggS")) return if (containsAscii(h, "OpusHead")) SourceFormat.OPUS else SourceFormat.OGG
        if (startsWith(h, intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))) {
            return if (containsAscii(h, "acTL")) SourceFormat.APNG else SourceFormat.PNG
        }
        if (asciiAt(h, 0, "GIF87a") || asciiAt(h, 0, "GIF89a")) return SourceFormat.GIF
        if (h.size >= 3 && (h[0].toInt() and 0xFF) == 0xFF && (h[1].toInt() and 0xFF) == 0xD8 && (h[2].toInt() and 0xFF) == 0xFF) {
            return SourceFormat.JPG
        }
        if (asciiAt(h, 0, "BM")) return SourceFormat.BMP
        if (startsWith(h, intArrayOf(0x49, 0x49, 0x2A, 0x00)) || startsWith(h, intArrayOf(0x4D, 0x4D, 0x00, 0x2A))) {
            return SourceFormat.TIFF
        }
        if (h.size >= 6 && (h[0].toInt() and 0xFF) == 0 && (h[1].toInt() and 0xFF) == 0 &&
            (h[2].toInt() and 0xFF) == 1 && (h[3].toInt() and 0xFF) == 0 &&
            (h[4].toInt() and 0xFF) + (h[5].toInt() and 0xFF) > 0
        ) {
            return SourceFormat.ICO
        }
        if (asciiAt(h, 0, "icns")) return SourceFormat.ICNS
        if (asciiAt(h, 0, "qoif")) return SourceFormat.QOI
        if (h.size >= 2 && (h[0].toInt() and 0xFF) == 0x01 && (h[1].toInt() and 0xFF) == 0xDA) return SourceFormat.SGI
        if (startsWith(h, intArrayOf(0x76, 0x2F, 0x31, 0x01))) return SourceFormat.EXR
        if (asciiAt(h, 0, "8BPS")) return SourceFormat.PSD
        if (asciiAt(h, 0, "DDS ")) return SourceFormat.DDS
        if (startsWith(h, intArrayOf(0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20)) ||
            startsWith(h, intArrayOf(0xFF, 0x4F, 0xFF, 0x51))
        ) return SourceFormat.JPEG2000
        if (asciiAt(h, 0, "P6") || asciiAt(h, 0, "P3")) {
            if (h.size > 2 && h[2].toInt().toChar().isWhitespace()) return SourceFormat.PPM
        }

        // Audio signatures
        if (asciiAt(h, 0, "fLaC")) return SourceFormat.FLAC
        if (asciiAt(h, 0, "MAC ")) return SourceFormat.APE
        if (asciiAt(h, 0, "wvpk")) return SourceFormat.WAVPACK
        if (asciiAt(h, 0, "TTA1")) return SourceFormat.TTA
        if (asciiAt(h, 0, "DSD ")) return SourceFormat.DSD
        if (asciiAt(h, 0, "caff")) return SourceFormat.CAF
        if (asciiAt(h, 0, ".snd")) return SourceFormat.AU
        if (asciiAt(h, 0, "#!AMR")) return SourceFormat.AMR
        if (asciiAt(h, 0, "FORM") && (asciiAt(h, 8, "AIFF") || asciiAt(h, 8, "AIFC"))) return SourceFormat.AIFF
        if (h.size >= 2 && (h[0].toInt() and 0xFF) == 0x0B && (h[1].toInt() and 0xFF) == 0x77) return SourceFormat.AC3
        if (asciiAt(h, 0, "ID3")) return SourceFormat.MP3
        if (h.size >= 2 && (h[0].toInt() and 0xFF) == 0xFF) {
            val b1 = h[1].toInt() and 0xFF
            if ((b1 and 0xF6) == 0xF0) return SourceFormat.AAC // ADTS layer=00
            if ((b1 and 0xE0) == 0xE0 && (b1 and 0x18) != 0x08) return SourceFormat.MP3
        }

        // PalmDB MOBI (type BOOK/TEXt at 60..63, creator MOBI/REAd at 64..67)
        if (h.size >= 68 && (asciiAt(h, 60, "BOOK") || asciiAt(h, 60, "TEXt")) &&
            (asciiAt(h, 64, "MOBI") || asciiAt(h, 64, "REAd"))
        ) {
            return SourceFormat.MOBI
        }

        // ASF GUID (WMA / WMV)
        if (startsWith(h, intArrayOf(0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11))) {
            return if (ext == "wmv") SourceFormat.WMV else SourceFormat.WMA
        }

        // EBML Matroska / WebM
        if (startsWith(h, intArrayOf(0x1A, 0x45, 0xDF, 0xA3))) {
            val probeText = String(h, 0, minOf(h.size, 64), StandardCharsets.ISO_8859_1).lowercase()
            return if (probeText.contains("webm")) SourceFormat.WEBM else SourceFormat.MKV
        }
        if (asciiAt(h, 0, "FLV")) return SourceFormat.FLV
        if (h.size > 188 && (h[0].toInt() and 0xFF) == 0x47 && (h[188].toInt() and 0xFF) == 0x47) {
            return SourceFormat.MPEG_TS
        }

        // ISO BMFF (MP4, MOV, M4A, HEIC, AVIF, 3GP)
        if (asciiAt(h, 4, "ftyp")) {
            val brandEnd = minOf(h.size, 64)
            val brandText = String(h, 8, brandEnd - 8, StandardCharsets.ISO_8859_1).lowercase()
            return when {
                brandText.contains("avif") || brandText.contains("avis") -> SourceFormat.AVIF
                brandText.contains("heic") || brandText.contains("heix") || brandText.contains("hevc") ||
                    brandText.contains("hevx") || brandText.contains("mif1") || brandText.contains("msf1") -> SourceFormat.HEIC
                brandText.startsWith("m4a") || brandText.startsWith("m4b") -> SourceFormat.M4A
                brandText.startsWith("qt") -> SourceFormat.MOV
                brandText.contains("3gp") || brandText.contains("3g2") || brandText.contains("3ge") -> SourceFormat.VIDEO_3GP
                ext == "m4a" -> SourceFormat.M4A
                else -> SourceFormat.MP4
            }
        }

        // Archives
        if (startsWith(h, intArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07))) return if (ext == "cbr") SourceFormat.CBR else SourceFormat.RAR
        if (startsWith(h, intArrayOf(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C))) return if (ext == "cb7") SourceFormat.CB7 else SourceFormat.SEVEN_ZIP
        if (asciiAt(h, 257, "ustar")) return SourceFormat.TAR
        if (h.size >= 2 && (h[0].toInt() and 0xFF) == 0x1F && (h[1].toInt() and 0xFF) == 0x8B) {
            val uncompressed = decompressSample(h, 8192)
            if (uncompressed != null && uncompressed.toString(StandardCharsets.UTF_8).contains("<svg")) {
                return SourceFormat.SVGZ
            }
            return SourceFormat.GZ
        }
        if (asciiAt(h, 0, "BZh") && h.size > 3 && (h[3].toInt() and 0xFF) in 0x31..0x39) {
            return SourceFormat.BZ2
        }
        if (startsWith(h, intArrayOf(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00))) return SourceFormat.XZ

        // PCX (header heuristic: manufacturer=10, known version, encoding=1)
        if (h.size >= 128 && (h[0].toInt() and 0xFF) == 10 &&
            (h[1].toInt() and 0xFF) in setOf(0, 2, 3, 4, 5) && (h[2].toInt() and 0xFF) == 1
        ) {
            return SourceFormat.PCX
        }

        // Web/OpenType fonts
        if (asciiAt(h, 0, "wOFF")) return SourceFormat.WOFF
        if (asciiAt(h, 0, "OTTO") || (h.size >= 6 && h[0].toInt() == 0 && (h[1].toInt() and 0xFF) == 1 &&
            h[2].toInt() == 0 && h[3].toInt() == 0 && h[4].toInt() == 0 && (h[5].toInt() and 0xFF) in 1..255)
        ) {
            if (h.size >= 12) return SourceFormat.TTF
        }

        // Binary STL (triangle count at offset 80)
        if (h.size >= 84 && ext == "stl" && !asciiAt(h, 0, "solid")) {
            val triCount = (h[80].toInt() and 0xFF) or ((h[81].toInt() and 0xFF) shl 8) or
                ((h[82].toInt() and 0xFF) shl 16) or ((h[83].toInt() and 0xFF) shl 24)
            if (triCount > 0) return SourceFormat.STL
        }

        // Text-based formats (only if not binary-heavy)
        if (!looksBinary(h)) {
            val text = decodeTextWithFallback(h.take(minOf(h.size, 24 * 1024)).toByteArray())
            val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            val lower = trimmed.lowercase()
            when {
                trimmed.startsWith("JASC-PAL") -> return SourceFormat.PAL_RIFF
                lower.contains("begin:vcard") -> return SourceFormat.VCF
                lower.contains("begin:vcalendar") -> return SourceFormat.ICS
                lower.startsWith("<kml") || (lower.startsWith("<?xml") && "<kml" in lower) -> return SourceFormat.KML
                lower.startsWith("<gpx") || (lower.startsWith("<?xml") && "<gpx" in lower) -> return SourceFormat.GPX
                lower.contains("content-type: multipart/related") || (ext in setOf("mht", "mhtml") && lower.contains("mime-version:")) -> return SourceFormat.MHTML
                isEmlHeaderBlock(lower, ext) -> return SourceFormat.EML
                Regex("""(?m)^\s*\{\d+\}\{\d+\}""").containsMatchIn(trimmed) -> return SourceFormat.MICRODVD
                lower.startsWith("solid") && lower.contains("facet") && lower.contains("vertex") -> return SourceFormat.STL
                (ext == "obj" || ext == "") && looksLikeObj(trimmed) -> return SourceFormat.OBJ
                trimmed.startsWith("GIMP Palette") -> return SourceFormat.PAL_GPL
                lower.startsWith("#extm3u") || lower.contains("#extinf:") -> return SourceFormat.M3U
                lower.startsWith("[playlist]") || Regex("(?m)^File1=", RegexOption.IGNORE_CASE).containsMatchIn(trimmed) ->
                    return SourceFormat.PLS
                lower.startsWith("webvtt") -> return SourceFormat.VTT
                headContainsSmi(lower) -> return SourceFormat.SMI
                lower.contains("http://www.w3.org/ns/ttml") || (lower.startsWith("<tt") && lower.contains("begin=")) ->
                    return SourceFormat.TTML
                lower.contains("<fictionbook") -> return SourceFormat.FB2
                lower.startsWith("<playlist") || (lower.contains("<tracklist") && lower.contains("xspf")) -> return SourceFormat.XSPF
                trimmed.contains("[Script Info]") || Regex("(?m)^Dialogue:").containsMatchIn(trimmed) -> return SourceFormat.ASS
                srtTimestampRegex.containsMatchIn(trimmed) -> return SourceFormat.SRT
                lrcTagRegex.containsMatchIn(trimmed) -> return SourceFormat.LRC
                containsSvgTag(lower) -> return SourceFormat.SVG
                lower.startsWith("<!doctype html") || lower.startsWith("<html") || (lower.startsWith("<?xml") && "<html" in lower) ->
                    return SourceFormat.HTML
                trimmed.startsWith("{") || trimmed.startsWith("[") -> {
                    val parsedJson = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()
                    if (parsedJson is kotlinx.serialization.json.JsonObject) {
                        val typeObj = parsedJson["type"]?.toString().orEmpty()
                        if (typeObj.contains("FeatureCollection") || typeObj.contains("Feature") || parsedJson["features"] is kotlinx.serialization.json.JsonArray ||
                            typeObj.contains("Point") || typeObj.contains("LineString") || typeObj.contains("Polygon")
                        ) {
                            return SourceFormat.GEOJSON
                        }
                    }
                    val isJson = parsedJson != null || looksBalancedJsonFragment(trimmed)
                    if (isJson) return SourceFormat.JSON
                }
                lower.startsWith("%yaml") -> return SourceFormat.YAML
                (ext == "ini" || (Regex("""(?m)^\[[A-Za-z0-9_.\- ]+\]\s*$""").containsMatchIn(trimmed) && Regex("""(?m)^[A-Za-z_][A-Za-z0-9_.\-]*\s*=""").containsMatchIn(trimmed))) -> return SourceFormat.INI
                (ext == "properties" || (ext != "csv" && countKeyEqualsLines(trimmed) >= 3 && !looksDelimited(trimmed, ','))) -> return SourceFormat.PROPERTIES
                ext == "tsv" && looksDelimited(trimmed, '\t') -> return SourceFormat.TSV
                looksDelimited(trimmed, ',') || looksDelimited(trimmed, ';') -> {
                    return if (ext == "tsv") SourceFormat.TSV else SourceFormat.CSV
                }
                ext == "md" || ext == "markdown" -> return SourceFormat.MARKDOWN
                ext in setOf("yaml", "yml") -> return SourceFormat.YAML
                ext == "xml" || (trimmed.startsWith("<?xml") && ext != "svg") -> return SourceFormat.XML
                ext in setOf("txt", "log") -> return SourceFormat.TXT
            }
        }

        // Weak TGA header heuristic last (TGA has no fixed magic)
        if (h.size >= 18 && (h[1].toInt() and 0xFF) <= 1 &&
            (h[2].toInt() and 0xFF) in setOf(1, 2, 3, 9, 10, 11)
        ) {
            val w = (h[12].toInt() and 0xFF) or ((h[13].toInt() and 0xFF) shl 8)
            val hgt = (h[14].toInt() and 0xFF) or ((h[15].toInt() and 0xFF) shl 8)
            if (w in 1..32768 && hgt in 1..32768 && ext !in setOf("mp3", "mp4", "pdf")) return SourceFormat.TGA
        }
        return null
    }

    private fun detectZipSubtype(header: ByteArray, ext: String): SourceFormat {
        val names = mutableListOf<String>()
        var mimetypeText: String? = null
        try {
            ZipInputStream(ByteArrayInputStream(header)).use { zip ->
                var count = 0
                while (count < 80) {
                    val entry = try {
                        zip.nextEntry
                    } catch (_: IOException) {
                        null
                    } ?: break
                    count++
                    names.add(entry.name)
                    if (entry.name == "mimetype" && entry.size <= 128L) {
                        runCatching { mimetypeText = String(readUpTo(zip, 128), StandardCharsets.UTF_8).trim() }
                    }
                    zip.closeEntry()
                    if (names.any { it.startsWith("word/document.xml") } && names.any { it.startsWith("xl/") }) break
                }
            }
        } catch (_: Exception) {
            // Partial header EOF is expected; use entries collected so far.
        }

        val mimetype = mimetypeText.orEmpty()
        return when {
            names.any { it.startsWith("word/") } -> SourceFormat.DOCX
            names.any { it.startsWith("xl/") } -> SourceFormat.XLSX
            names.any { it.startsWith("ppt/") } -> SourceFormat.PPTX
            mimetype.contains("epub", ignoreCase = true) || names.any { it.startsWith("OEBPS/") || it.startsWith("OPS/") } -> SourceFormat.EPUB
            mimetype.contains("opendocument", ignoreCase = true) -> SourceFormat.ODF
            "AndroidManifest.xml" in names && names.any { it == "classes.dex" || it.startsWith("classes") } -> SourceFormat.APK
            ext == "cbz" -> SourceFormat.CBZ
            else -> SourceFormat.ZIP
        }
    }

    fun decodeTextSampleOrNull(bytes: ByteArray): String? {
        if (looksBinary(bytes)) return null
        return decodeTextWithFallback(bytes)
    }

    private fun headContainsSmi(lowerText: String): Boolean =
        lowerText.take(2048).let { it.contains("<sami") || (it.contains("<sync") && it.contains("start=")) }

    private fun containsSvgTag(lowerText: String): Boolean {
        val head = lowerText.take(4096)
        if (!head.contains("<svg")) return false
        // Avoid false positive when an HTML doc merely mentions <svg> deep down
        return head.startsWith("<svg") || head.startsWith("<?xml") || head.startsWith("<!--")
    }

    private fun looksDelimited(text: String, delimiter: Char): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(5)
        if (lines.size < 2) return false
        val counts = lines.take(4).map { countDelimiterOutsideQuotes(it, delimiter) }
        return counts.first() >= 1 && counts.all { it == counts.first() }
    }

    private fun countDelimiterOutsideQuotes(line: String, delimiter: Char): Int {
        var inQuotes = false
        var count = 0
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> i++
                c == '"' -> inQuotes = !inQuotes
                c == delimiter && !inQuotes -> count++
            }
            i++
        }
        return count
    }

    private fun looksBinary(bytes: ByteArray): Boolean {
        val checkLen = minOf(bytes.size, 1024)
        if (checkLen == 0) return false
        var zero = 0
        for (i in 0 until checkLen) {
            if (bytes[i] == 0.toByte()) zero++
        }
        return zero >= 3
    }

    private fun looksBalancedJsonFragment(text: String): Boolean {
        var open = 0
        var close = 0
        for (c in text) {
            if (c == '{' || c == '[') open++
            if (c == '}' || c == ']') close++
        }
        return open > 0 && close <= open + 4 && open >= close / 2
    }

    private fun decompressSample(gzBytes: ByteArray, maxBytes: Int): ByteArray? = runCatching {
        GZIPInputStream(ByteArrayInputStream(gzBytes)).use { readUpTo(it, maxBytes) }
    }.getOrNull()

    private fun readUpTo(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(minOf(1024, maxBytes).coerceAtLeast(64))
        var remaining = maxBytes
        while (remaining > 0) {
            val n = try {
                stream.read(buf, 0, minOf(buf.size, remaining))
            } catch (_: IOException) {
                break
            }
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun asciiAt(data: ByteArray, offset: Int, value: String): Boolean {
        if (offset < 0 || offset + value.length > data.size) return false
        for (i in value.indices) {
            if ((data[offset + i].toInt() and 0xFF) != value[i].code) return false
        }
        return true
    }

    private fun containsAscii(data: ByteArray, needle: String): Boolean {
        if (needle.isEmpty()) return true
        val limit = minOf(data.size, 64 * 1024)
        if (limit < needle.length) return false
        for (i in 0..(limit - needle.length)) {
            var match = true
            for (j in needle.indices) {
                if ((data[i + j].toInt() and 0xFF) != needle[j].code) {
                    match = false
                    break
                }
            }
            if (match) return true
        }
        return false
    }

    private fun startsWith(data: ByteArray, values: IntArray): Boolean {
        if (data.size < values.size) return false
        for (i in values.indices) {
            if ((data[i].toInt() and 0xFF) != values[i]) return false
        }
        return true
    }

    private fun isEmlHeaderBlock(lowerText: String, ext: String): Boolean {
        val headerPart = lowerText.substringBefore("\n\n").take(4096)
        val hasFromOrSubj = Regex("(?m)^(from|subject):\\s*\\S+").containsMatchIn(headerPart)
        val hasMailCompanion = Regex("(?m)^(mime-version|date|to|message-id):").containsMatchIn(headerPart)
        return (hasFromOrSubj && hasMailCompanion) && (ext == "eml" || lowerText.contains("mime-version:"))
    }

    private fun looksLikeObj(text: String): Boolean {
        val vLines = Regex("(?m)^v\\s+[-+0-9.]+\\s+[-+0-9.]+\\s+[-+0-9.]+").findAll(text).count()
        val fLines = Regex("(?m)^f\\s+[-0-9]+\\s+[-0-9]+\\s+[-0-9]+").containsMatchIn(text)
        return vLines >= 3 && fLines
    }

    private fun countKeyEqualsLines(text: String): Int {
        var count = 0
        for (line in text.lineSequence().take(40)) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith('#') || t.startsWith(';') || t.startsWith('[')) continue
            val eq = t.indexOf('=')
            if (eq in 1..40 && !t.substring(0, eq).any { it == ' ' || it == ',' }) count++
        }
        return count
    }
}
