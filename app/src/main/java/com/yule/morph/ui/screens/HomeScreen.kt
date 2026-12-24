package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.TargetCatalog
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
        outerPadding = outerPadding,
        ambientBackground = ambientBackground
    ) {
        item(key = "search-box") {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = "搜索格式或功能",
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
                    text = "自动识别格式，推荐目标",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            pendingTag = "AUTO"
                            generalPicker.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary()
                    ) {
                        Text("选文件转换")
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
            item(key = "search-title") { SmallTitle(text = "搜索（${searchResults.size}）") }
            if (searchResults.isEmpty()) {
                item(key = "search-empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(20.dp)
                    ) {
                        Text(
                            text = "未找到相关工具",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                item(key = "search-results") {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        searchResults.forEach { preset ->
                            ArrowPreference(
                                title = preset.label,
                                summary = preset.shortName,
                                onClick = { openPreset(preset.id) }
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "popular-title") { SmallTitle(text = "常用") }
            item(key = "popular-chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                ) {
                    TargetCatalog.popularPresets().forEach { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainer)
                                .clickable { openPreset(preset.id) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(text = preset.shortName, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            toolGroup(
                "音频与视频",
                listOf(
                    QuickEntry("音频互转", "MP3 / FLAC / WAV / ALAC / OPUS 等", "audio_mp3"),
                    QuickEntry("视频提取音频", "", "audio_m4a"),
                    QuickEntry("视频转 GIF", "", "video_gif"),
                    QuickEntry("视频抽帧", "", "video_frames")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "图片与图标",
                listOf(
                    QuickEntry("图片互转", "JPG / PNG / WebP / TIFF / TGA 等", "image_jpg"),
                    QuickEntry("ICO 图标", "", "image_ico"),
                    QuickEntry("ICNS 苹果图标", "", "image_icns")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "PDF",
                listOf(
                    QuickEntry("图片合成 PDF", "", "img_pdf"),
                    QuickEntry("PDF 转图片", "", "pdf_to_png"),
                    QuickEntry("合并 PDF", "多个 PDF 合一", "pdf_merge"),
                    QuickEntry("提取 PDF 页面", "按页码范围提取", "pdf_extract"),
                    QuickEntry("PDF 转漫画 CBZ", "", "pdf_cbz")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "压缩包",
                listOf(
                    QuickEntry("解压", "ZIP / 7Z / RAR / TAR / GZ", "archive_extract"),
                    QuickEntry("打包 ZIP", "任意文件打包", "pack_zip"),
                    QuickEntry("打包 7Z", "", "pack_7z"),
                    QuickEntry("打包 TAR.GZ", "", "pack_targz")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "电子书与漫画",
                listOf(
                    QuickEntry("电子书互转", "EPUB / FB2 / TXT / HTML / Markdown", "ebook_txt"),
                    QuickEntry("TXT / MD 转 EPUB", "文本生成电子书", "ebook_epub"),
                    QuickEntry("无 DRM MOBI 转文本", "", "ebook_txt"),
                    QuickEntry("漫画 CBZ 转 PDF", "", "cbz_pdf")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "动图",
                listOf(
                    QuickEntry("GIF → 动态 WebP", "", "gif_webp"),
                    QuickEntry("GIF ↔ APNG", "无损动态图互转", "gif_apng"),
                    QuickEntry("合成 GIF / APNG", "多图合成动图", "img_gif")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "字幕与文本数据",
                listOf(
                    QuickEntry("字幕互转", "SRT / VTT / ASS / LRC / SMI / TTML", "subtitle_srt"),
                    QuickEntry("Excel (XLSX) ↔ CSV", "", "xlsx_csv"),
                    QuickEntry("Word (DOCX) 提取文字", "", "docx_md"),
                    QuickEntry("Markdown / HTML 互转", "", "md_html"),
                    QuickEntry("JSON / CSV / YAML", "", "json_csv")
                )
            ) { openPreset(it.id) }

            toolGroup(
                "其他工具",
                listOf(
                    QuickEntry("SVG 矢量工具", "SVG ↔ SVGZ / PNG / PDF", "svg_png"),
                    QuickEntry("调色板与色卡", "GPL / PAL / ACT / HEX / 色卡图", "palette_swatch"),
                    QuickEntry("播放列表互转", "M3U / PLS / XSPF", "playlist_m3u")
                )
            ) { openPreset(it.id) }
        }
    }
}

private data class QuickEntry(val title: String, val summary: String, val id: String)

private fun LazyListScope.toolGroup(
    title: String,
    items: List<QuickEntry>,
    onClick: (QuickEntry) -> Unit
) {
    item(key = "title_$title") { SmallTitle(text = title) }
    item(key = "group_$title") {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            insideMargin = PaddingValues(0.dp)
        ) {
            items.forEach { entry ->
                ArrowPreference(title = entry.title, summary = entry.summary.ifBlank { null }, onClick = { onClick(entry) })
            }
        }
    }
}
