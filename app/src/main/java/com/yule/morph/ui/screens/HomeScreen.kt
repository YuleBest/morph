package com.yule.morph.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.ui.components.MorphDropdown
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
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    outerPadding: PaddingValues,
    ambientBackground: Boolean,
    onNavigateToAudio: (List<InputFileInfo>) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            onNavigateToAudio(uris.map { FileActions.fromUri(context, it) })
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
                            text = "文件不离开设备 · 零网络权限",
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
                        text = "支持系统「分享 → Morph」直接导入音频文件",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        item(key = "media-title") { SmallTitle(text = "媒体转换") }
        item(key = "audio-card") {
            CategoryCard(
                title = "音频转换",
                summary = "MP3 / WAV / FLAC / M4A / OGG / OPUS，兼容 WMA / APE / AC3 等输入",
                icon = { Icon(MiuixIcons.Symbol.Audio.toImageVector(), contentDescription = null, tint = Color.White) },
                accent = MorphColors.AccentAudioLight,
                buttonText = "选择音频文件",
                onClick = { audioPicker.launch(arrayOf("audio/*")) }
            )
        }
        item(key = "image-card") {
            CategoryCard(
                title = "图片转换",
                summary = "JPG / PNG / WebP / BMP / TIFF 互转，尺寸与质量压缩（M4 开放）",
                icon = { Icon(MiuixIcons.Symbol.Image.toImageVector(), contentDescription = null, tint = Color.White) },
                accent = MorphColors.AccentImageLight,
                buttonText = "即将开放",
                onClick = { onShowMessage("图片转换正在接入，将在下一里程碑开放") }
            )
        }

        item(key = "special-title") { SmallTitle(text = "动图与图标") }
        item(key = "special-card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                MorphDropdown(
                    title = "GIF 与图标快捷工具",
                    summary = "GIF → 动态 WebP、GIF → 逐帧 ZIP、图片序列 → GIF、多尺寸 ICO",
                    items = listOf("GIF → 动态 WebP", "GIF → 逐帧图片（ZIP）", "图片序列 → GIF", "图片 → 多尺寸 ICO"),
                    selectedIndex = 0,
                    onSelectedIndexChange = { index ->
                        val names = listOf("GIF → 动态 WebP", "GIF → 逐帧图片（ZIP）", "图片序列 → GIF", "图片 → 多尺寸 ICO")
                        onShowMessage("${names.getOrElse(index) { names.first() }} 将在 M4 开放")
                    }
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
        Box(modifier = Modifier.size(26.dp)) { icon() }
    }
}
