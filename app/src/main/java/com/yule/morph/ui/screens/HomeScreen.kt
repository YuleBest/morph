package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.conversion.TargetPreset
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.InputInspector
import com.yule.morph.ui.components.MorphPageScaffold
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    outerPadding: PaddingValues,
    ambientBackground: Boolean,
    onNavigateToConvert: (String, List<InputFileInfo>) -> Unit,
    onShowMessage: (String) -> Unit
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
                onShowMessage("正在识别文件格式并生成推荐…")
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

    val openPreset: (String) -> Unit = { presetId ->
        pendingTag = "PRESET:$presetId"
        generalPicker.launch(arrayOf("*/*"))
    }

    val searchResults = remember(query) { TargetCatalog.search(query) }

    MorphPageScaffold(
        title = "Morph",
        subtitle = "离线格式转换 · 支持音视频、图片、PDF、表格与字幕",
        outerPadding = outerPadding,
        ambientBackground = ambientBackground
    ) {
        item(key = "search-box") {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = "搜索格式或功能，如 MP3、PDF、ICO、字幕",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        item(key = "quick-actions") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Text(
                    text = "不用挑工具：选文件后自动识别真实格式（扩展名不符也能识别），并推荐常用目标格式。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            pendingTag = "AUTO"
                            generalPicker.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary()
                    ) {
                        Text("选文件自动推荐")
                    }
                    Button(
                        onClick = { photoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors()
                    ) {
                        Text("相册选图")
                    }
                }
            }
        }

        if (query.isNotBlank()) {
            item(key = "search-title") {
                SmallTitle(text = "搜索结果（${searchResults.size}）")
            }
            if (searchResults.isEmpty()) {
                item(key = "search-empty") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(20.dp)
                    ) {
                        Text(
                            text = "没有找到「$query」相关工具，试试输入格式后缀（如 mp3、webp、pdf、srt）或功能名（如 提取音频、图标）。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                item(key = "search-results") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        searchResults.forEach { preset ->
                            ArrowPreference(
                                title = preset.label,
                                summary = preset.description,
                                onClick = { openPreset(preset.id) }
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "popular-title") { SmallTitle(text = "热门目标（点击直接选文件）") }
            item(key = "popular-chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TargetCatalog.popularPresets().forEach { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainer)
                                .clickable { openPreset(preset.id) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = preset.shortName,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            toolGroup(
                title = "音频与视频提取",
                items = listOf(
                    QuickEntry("音频转码（MP3 / FLAC / M4A / WAV）", "支持新增 WMA / AIFF / ALAC / AC3 / 24-bit WAV", "audio_mp3"),
                    QuickEntry("视频提取音频", "从 MP4 / MKV / MOV 等视频中抽出音轨", "audio_mp3"),
                    QuickEntry("视频转 GIF 动图", "可调帧率与尺寸、调色板优化", "video_gif"),
                    QuickEntry("视频抽帧导出图片", "按时间间隔抽帧打包 ZIP", "video_frames")
                ),
                onClick = { openPreset(it.id) }
            )
            toolGroup(
                title = "图片与图标",
                items = listOf(
                    QuickEntry("图片格式互转", "JPG / PNG / WebP / BMP / TIFF / QOI / TGA / PCX / SGI", "image_jpg"),
                    QuickEntry("ICO 图标（Windows 多尺寸）", "16–256 像素多尺寸合一", "image_ico"),
                    QuickEntry("ICNS 苹果图标（macOS 多尺寸）", "16–1024 像素多尺寸合一", "image_icns"),
                    QuickEntry("压缩图片体积 / 改尺寸", "转为高质量 JPG 或 WebP", "image_webp")
                ),
                onClick = { openPreset(it.id) }
            )
            toolGroup(
                title = "动图工坊",
                items = listOf(
                    QuickEntry("GIF → 动态 WebP", "保留动画，体积更小", "gif_webp"),
                    QuickEntry("GIF → APNG（无损动态 PNG）", "透明背景无损动图", "gif_apng"),
                    QuickEntry("APNG → GIF", "动态 PNG 转通用 GIF", "apng_gif"),
                    QuickEntry("多张图片合成 GIF", "可调顺序与帧率", "img_gif")
                ),
                onClick = { openPreset(it.id) }
            )
            toolGroup(
                title = "PDF 工具",
                items = listOf(
                    QuickEntry("多张图片合成 PDF", "A4 页面排版、边距可调", "img_pdf"),
                    QuickEntry("PDF 页面转 PNG 图片", "指定页码范围，打包 ZIP 或入相册", "pdf_to_png"),
                    QuickEntry("PDF 页面转 JPG 图片", "清晰可调，适合预览与分享", "pdf_to_jpg")
                ),
                onClick = { openPreset(it.id) }
            )
            toolGroup(
                title = "表格、文档与字幕",
                items = listOf(
                    QuickEntry("Excel (XLSX) 转 CSV", "多工作表支持，中文不乱码", "xlsx_csv"),
                    QuickEntry("CSV 转 Excel (XLSX)", "保留文本不丢精度", "csv_xlsx"),
                    QuickEntry("Word (DOCX) 提取文字 / Markdown", "提取段落标题与表格文字", "docx_md"),
                    QuickEntry("字幕互转（SRT / VTT / ASS）", "自动识别编码，支持改源格式", "subtitle_srt"),
                    QuickEntry("LRC 歌词转换", "歌词时间轴与字幕互转", "subtitle_lrc")
                ),
                onClick = { openPreset(it.id) }
            )
            toolGroup(
                title = "矢量图 SVG 工具",
                items = listOf(
                    QuickEntry("SVG 渲染为高清 PNG", "自定义宽度像素，保留透明背景", "svg_png"),
                    QuickEntry("SVG 转矢量 PDF", "线条文字保持矢量清晰", "svg_pdf"),
                    QuickEntry("SVG ↔ SVGZ 压缩解压", "纯本地 GZip 压缩与还原", "svg_svgz")
                ),
                onClick = { openPreset(it.id) }
            )
        }
    }
}

private data class QuickEntry(val title: String, val summary: String, val id: String)

private fun androidx.compose.foundation.lazy.LazyListScope.toolGroup(
    title: String,
    items: List<QuickEntry>,
    onClick: (QuickEntry) -> Unit
) {
    item(key = "title_${title}") { SmallTitle(text = title) }
    item(key = "group_${title}") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            insideMargin = PaddingValues(0.dp)
        ) {
            items.forEach { entry ->
                ArrowPreference(
                    title = entry.title,
                    summary = entry.summary,
                    onClick = { onClick(entry) }
                )
            }
        }
    }
}
