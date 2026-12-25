package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.conversion.TargetCatalog
import androidx.compose.runtime.collectAsState
import com.yule.morph.data.SettingsRepository
import com.yule.morph.ui.HomeBlock
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.InputInspector
import kotlinx.coroutines.launch

internal data class HomeToolEntry(
    val title: String,
    val summary: String,
    val presetId: String
)

internal data class HomeToolGroup(
    val title: String,
    val items: List<HomeToolEntry>
)

internal val HOME_TOOL_GROUPS: List<HomeToolGroup> = listOf(
    HomeToolGroup(
        "音频与视频",
        listOf(
            HomeToolEntry("音频互转", "MP3 / FLAC / WAV / ALAC / OPUS", "audio_mp3"),
            HomeToolEntry("视频提取音频", "输出 MP3 / M4A / FLAC 等", "audio_m4a"),
            HomeToolEntry("视频转 GIF", "", "video_gif"),
            HomeToolEntry("视频抽帧", "按时间间隔导出帧 ZIP", "video_frames")
        )
    ),
    HomeToolGroup(
        "图片与图标",
        listOf(
            HomeToolEntry("图片互转", "JPG / PNG / WebP / TIFF / TGA", "image_jpg"),
            HomeToolEntry("ICO 图标", "Windows 多尺寸图标", "image_ico"),
            HomeToolEntry("ICNS 苹果图标", "macOS 图标", "image_icns")
        )
    ),
    HomeToolGroup(
        "PDF 与漫画",
        listOf(
            HomeToolEntry("图片合成 PDF", "多图排版生成 PDF", "img_pdf"),
            HomeToolEntry("PDF 转图片", "导出 PNG / JPG 页面", "pdf_to_png"),
            HomeToolEntry("合并 PDF", "多个 PDF 合一，保留矢量", "pdf_merge"),
            HomeToolEntry("提取 PDF 页面", "按页码范围提取", "pdf_extract"),
            HomeToolEntry("漫画 CBZ 转 PDF", "压缩包内图片按序排页", "cbz_pdf"),
            HomeToolEntry("PDF 页面旋转", "90° / 180° 保留矢量", "pdf_rotate"),
            HomeToolEntry("PDF 按页拆分", "每 N 页拆成多份打包 ZIP", "pdf_split_zip"),
            HomeToolEntry("PDF 转 CBZ", "漫画阅读器格式", "pdf_cbz")
        )
    ),
    HomeToolGroup(
        "压缩包",
        listOf(
            HomeToolEntry("解压压缩包", "ZIP / 7Z / RAR / TAR / GZ", "archive_extract"),
            HomeToolEntry("打包 ZIP", "任意文件打包", "pack_zip"),
            HomeToolEntry("打包 7Z", "高压缩比", "pack_7z"),
            HomeToolEntry("打包 TAR.GZ", "", "pack_targz"),
            HomeToolEntry("打包 TAR.XZ", "更高压缩比归档", "pack_tarxz")
        )
    ),
    HomeToolGroup(
        "电子书",
        listOf(
            HomeToolEntry("电子书提取文本", "EPUB / FB2 / MOBI 转 TXT", "ebook_txt"),
            HomeToolEntry("文本合成 EPUB", "TXT / HTML / Markdown 生成电子书", "ebook_epub"),
            HomeToolEntry("电子书转 HTML / Markdown", "", "ebook_html")
        )
    ),
    HomeToolGroup(
        "动图",
        listOf(
            HomeToolEntry("GIF 转动态 WebP", "保留动画并减小体积", "gif_webp"),
            HomeToolEntry("GIF 转 APNG", "无损动态 PNG", "gif_apng"),
            HomeToolEntry("图片合成 GIF / APNG", "多图合成动图", "img_gif")
        )
    ),
    HomeToolGroup(
        "字幕、文档与数据",
        listOf(
            HomeToolEntry("字幕互转", "SRT / VTT / ASS / LRC / SMI / TTML", "subtitle_srt"),
            HomeToolEntry("Excel 转 CSV", "XLSX 表格导出", "xlsx_csv"),
            HomeToolEntry("Word 提取文字", "DOCX 转 TXT / Markdown", "docx_md"),
            HomeToolEntry("Markdown 转 HTML", "", "md_html"),
            HomeToolEntry("JSON / CSV / YAML", "结构化数据互转", "json_csv")
        )
    ),
    HomeToolGroup(
        "通讯录、日程与邮件",
        listOf(
            HomeToolEntry("通讯录 vCard ↔ CSV", "联系人表格与 vcf 互转", "vcf_csv"),
            HomeToolEntry("日历日程 ICS ↔ CSV", "日程导出表格 / 批量生成日程", "ics_csv"),
            HomeToolEntry("EML 邮件提取", "正文转 HTML/TXT 或附件打包", "eml_html")
        )
    ),
    HomeToolGroup(
        "地理与 3D 模型",
        listOf(
            HomeToolEntry("GeoJSON / KML / GPX 互转", "地图点线面、轨迹与经纬度表", "geojson_kml"),
            HomeToolEntry("STL ↔ OBJ 3D 网格", "3D 打印与建模模型互转", "stl_obj")
        )
    ),
    HomeToolGroup(
        "音频小工具",
        listOf(
            HomeToolEntry("音频拼接合并", "多段音频合成一个 MP3", "audio_merge_mp3"),
            HomeToolEntry("音频变速不变调", "0.75x / 1.25x / 1.5x / 2.0x", "audio_speed"),
            HomeToolEntry("音频裁剪", "按时间段截取音频", "audio_trim"),
            HomeToolEntry("电话录音格式转换", "μ-law / A-law 8kHz 互转", "audio_wav_mulaw"),
            HomeToolEntry("原音轨无损直拷", "不重编码秒提取 M4A", "audio_copy")
        )
    ),
    HomeToolGroup(
        "办公、网页与数据",
        listOf(
            HomeToolEntry("PPTX 提取文字与备注", "幻灯片导出 TXT / Markdown", "pptx_txt"),
            HomeToolEntry("ODF 文档/表格提取", "ODT / ODS 转文本表格", "odf_md"),
            HomeToolEntry("PSD 合成图导出", "Photoshop 原稿导出 JPG/PNG", "psd_png"),
            HomeToolEntry("MHTML 网页转 HTML", "网页归档解压为独立网页", "mhtml_html"),
            HomeToolEntry("XML / INI / TOML / 属性", "配置文件与 JSON 互转", "toml_json"),
            HomeToolEntry("RST / AsciiDoc / Org", "技术标记文本转 Markdown", "rst_md")
        )
    ),
    HomeToolGroup(
        "二维码、字体与更多音频",
        listOf(
            HomeToolEntry("二维码生成图片", "文本或链接生成二维码", "qr_generate"),
            HomeToolEntry("图片二维码识别", "从截图提取二维码内容", "qr_decode"),
            HomeToolEntry("TTF / WOFF 字体互转", "网页字体压缩与还原", "ttf_woff"),
            HomeToolEntry("CBR / CB7 漫画转 PDF", "RAR/7z 漫画包排页成 PDF", "cbr_pdf"),
            HomeToolEntry("音频响度标准化", "loudnorm 统一音量标准", "audio_loudnorm_mp3"),
            HomeToolEntry("录音降噪与清喷麦", "FFT 降噪 / 80Hz 低切", "audio_denoise"),
            HomeToolEntry("淡入淡出与音量增益", "afade / volume 音频效果", "audio_fade")
        )
    ),
    HomeToolGroup(
        "其他工具",
        listOf(
            HomeToolEntry("SVG 矢量工具", "SVG 转 PNG / PDF / SVGZ", "svg_png"),
            HomeToolEntry("调色板与色卡", "GPL / PAL / ACT / HEX / 色卡图", "palette_swatch"),
            HomeToolEntry("播放列表互转", "M3U / PLS / XSPF", "playlist_m3u")
        )
    )
)

internal data class HomeUiState(
    val query: String,
    val searchResults: List<com.yule.morph.conversion.TargetPreset>,
    val popularPresets: List<com.yule.morph.conversion.TargetPreset>,
    val groups: List<HomeToolGroup> = HOME_TOOL_GROUPS,
    val favorites: Set<String> = emptySet(),
    val favoriteEntries: List<HomeToolEntry> = emptyList(),
    val blocks: List<HomeBlock> = HomeBlock.defaultOrder()
)

internal class HomeActions(
    val onQueryChange: (String) -> Unit,
    val onPickFiles: () -> Unit,
    val onPickPhotos: () -> Unit,
    val onOpenPreset: (String) -> Unit,
    val onToggleFavorite: (String) -> Unit,
    val onOpenAgent: () -> Unit = {}
)

@Composable
fun HomeScreen(
    onNavigateToConvert: (String, List<InputFileInfo>) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenAgent: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var pendingTag by remember { mutableStateOf("AUTO") }

    val generalPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            val tag = pendingTag
            val infos = uris.map { FileActions.fromUri(context, it) }
            if (tag == "AUTO") {
                scope.launch {
                    val sources = infos.map { InputInspector.inspectCached(context, it).format }
                    val best = TargetCatalog.recommendedTargets(sources).firstOrNull()
                        ?: TargetCatalog.all.first { it.id == "audio_mp3" }
                    onNavigateToConvert(best.id, infos)
                }
            } else {
                onNavigateToConvert(tag.removePrefix("PRESET:"), infos)
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxItems = 100)) { uris ->
        if (!uris.isNullOrEmpty()) {
            val infos = uris.map { FileActions.fromUri(context, it) }
            scope.launch {
                val sources = infos.map { InputInspector.inspectCached(context, it).format }
                val best = TargetCatalog.recommendedTargets(sources).firstOrNull()
                    ?: TargetCatalog.all.first { it.id == "image_jpg" }
                onNavigateToConvert(best.id, infos)
            }
        }
    }

    val favoriteTitles by SettingsRepository.favoriteToolTitles.collectAsState()
    val homeBlocks by SettingsRepository.homeBlocks.collectAsState()
    val favoriteEntries = remember(favoriteTitles) {
        val byTitle = HOME_TOOL_GROUPS.flatMap { it.items }.associateBy { it.title }
        favoriteTitles.mapNotNull { byTitle[it] }
    }
    val state = HomeUiState(
        query = query,
        searchResults = remember(query) { TargetCatalog.search(query) },
        popularPresets = remember { TargetCatalog.popularPresets() },
        favorites = favoriteTitles.toSet(),
        favoriteEntries = favoriteEntries,
        blocks = homeBlocks
    )
    val actions = remember(generalPicker, photoPicker, onNavigateToConvert, onOpenAgent) {
        HomeActions(
            onQueryChange = { query = it },
            onPickFiles = {
                pendingTag = "AUTO"
                generalPicker.launch(arrayOf("*/*"))
            },
            onPickPhotos = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onOpenPreset = { presetId ->
                pendingTag = "PRESET:$presetId"
                generalPicker.launch(arrayOf("*/*"))
            },
            onToggleFavorite = { title -> SettingsRepository.toggleFavoriteTool(title) },
            onOpenAgent = onOpenAgent
        )
    }

    HomeMaterial(state = state, actions = actions)
}
