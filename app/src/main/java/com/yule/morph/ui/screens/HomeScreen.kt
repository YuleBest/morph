package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.ui.components.MorphPageScaffold
import com.yule.morph.ui.theme.MorphColors
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.ConvertToGif
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Security1
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    outerPadding: PaddingValues,
    ambientBackground: Boolean,
    onNavigateToAudio: (List<InputFileInfo>) -> Unit,
    onNavigateToImage: (ConversionMode, List<InputFileInfo>, ImageOutputFormat?) -> Unit
) {
    val context = LocalContext.current
    var pendingGifMode by remember { mutableStateOf(ConversionMode.GIF_TO_WEBP) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToAudio(uris.map { FileActions.fromUri(context, it) })
        }
    }
    val imagePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxItems = 100)) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToImage(ConversionMode.IMAGE, uris.map { FileActions.fromUri(context, it) }, null)
        }
    }
    val imageSafPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToImage(ConversionMode.IMAGE, uris.map { FileActions.fromUri(context, it) }, null)
        }
    }
    val icoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToImage(ConversionMode.IMAGE, uris.map { FileActions.fromUri(context, it) }, ImageOutputFormat.ICO)
        }
    }
    val gifToolPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToImage(pendingGifMode, uris.map { FileActions.fromUri(context, it) }, null)
        }
    }
    val sequencePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToImage(ConversionMode.IMAGES_TO_GIF, uris.map { FileActions.fromUri(context, it) }, null)
        }
    }

    MorphPageScaffold(
        title = "Morph",
        subtitle = "纯本地离线格式转换",
        outerPadding = outerPadding,
        ambientBackground = ambientBackground
    ) {
        item(key = "hero") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                insideMargin = PaddingValues(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = { Icon(MiuixIcons.Symbol.ConvertToGif.toImageVector(), contentDescription = null, tint = Color.White) },
                        background = Color(0xFF4F5DFF)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Morph 格式转换",
                            style = MiuixTheme.textStyles.title4,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "纯本地离线 · 音频 / 图片 / GIF / ICO",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        MiuixIcons.Symbol.Security1.toImageVector(),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MorphColors.AccentImageLight
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "零网络权限 · 支持系统「分享 → Morph」导入",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        item(key = "audio-title") { SmallTitle(text = "音频转换") }
        item(key = "audio-card") {
            CategoryCard(
                title = "音频格式转换",
                summary = "输出 MP3 / WAV / FLAC / M4A / OGG / OPUS，支持 WMA / APE / AC3 等输入",
                icon = { Icon(MiuixIcons.Symbol.Audio.toImageVector(), contentDescription = null, tint = Color.White) },
                accent = MorphColors.AccentAudioLight,
                buttonText = "选择音频文件",
                onClick = { audioPicker.launch(arrayOf("audio/*", "application/ogg")) }
            )
        }

        item(key = "image-title") { SmallTitle(text = "图片转换") }
        item(key = "image-card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                insideMargin = PaddingValues(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = { Icon(MiuixIcons.Symbol.Image.toImageVector(), contentDescription = null, tint = Color.White) },
                        background = MorphColors.AccentImageLight
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "图片格式互转",
                            style = MiuixTheme.textStyles.title4,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "JPG / PNG / WebP / BMP / TIFF，支持 HEIC 输入解码与尺寸质量调整",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            imagePhotoPicker.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary()
                    ) {
                        Text("相册选图")
                    }
                    Button(
                        onClick = { imageSafPicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors()
                    ) {
                        Text("文件管理器")
                    }
                }
            }
        }

        item(key = "special-title") { SmallTitle(text = "动图与图标工具") }
        item(key = "special-card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "GIF → 动态 WebP",
                    summary = "保留动画与循环效果，体积更小",
                    onClick = {
                        pendingGifMode = ConversionMode.GIF_TO_WEBP
                        gifToolPicker.launch(arrayOf("image/gif"))
                    }
                )
                ArrowPreference(
                    title = "GIF → 逐帧图片（ZIP）",
                    summary = "逐帧导出为 PNG 或 JPG 并打包成 ZIP",
                    onClick = {
                        pendingGifMode = ConversionMode.GIF_TO_FRAMES
                        gifToolPicker.launch(arrayOf("image/gif"))
                    }
                )
                ArrowPreference(
                    title = "图片序列 → GIF 动图",
                    summary = "多选图片按顺序合成高清调色板 GIF",
                    onClick = { sequencePicker.launch(arrayOf("image/*")) }
                )
                ArrowPreference(
                    title = "图片 → 多尺寸 ICO 图标",
                    summary = "自动居中裁方，生成 16–256 像素多尺寸合一图标",
                    onClick = { icoPicker.launch(arrayOf("image/*")) }
                )
            }
        }
    }
}

@Composable
private fun CategoryCard(
    title: String,
    summary: String,
    icon: @Composable () -> Unit,
    accent: Color,
    buttonText: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        insideMargin = PaddingValues(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = icon, background = accent)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColorsPrimary()
        ) {
            Text(buttonText)
        }
    }
}

@Composable
private fun IconBadge(
    icon: @Composable () -> Unit,
    background: Color
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}
