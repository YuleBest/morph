package com.yule.morph.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yule.morph.BuildConfig
import com.yule.morph.data.SettingsRepository
import com.yule.morph.ui.components.MorphDropdown
import com.yule.morph.ui.components.MorphPageScaffold
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

@Composable
fun SettingsScreen(
    outerPadding: PaddingValues,
    ambientBackground: Boolean,
    onAmbientBackgroundChange: (Boolean) -> Unit
) {
    val darkModeOverride by SettingsRepository.darkModeOverride.collectAsState()
    val monetEnabled by SettingsRepository.monetEnabled.collectAsState()
    val paletteStyle by SettingsRepository.paletteStyle.collectAsState()
    val backgroundBlurEnabled by SettingsRepository.backgroundBlurEnabled.collectAsState()
    val squircleEnabled by SettingsRepository.squircleEnabled.collectAsState()
    val taskConcurrency by SettingsRepository.taskConcurrency.collectAsState()
    val outputTreeUri by SettingsRepository.outputTreeUri.collectAsState()
    val context = LocalContext.current
    val shaderSupported = isRuntimeShaderSupported()

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            SettingsRepository.setOutputTreeUri(uri.toString())
            Toast.makeText(context, "已启用自定义输出目录", Toast.LENGTH_SHORT).show()
        }
    }

    val paletteOptions = listOf(
        ThemePaletteStyle.TonalSpot to "柔和色调（Tonal Spot）",
        ThemePaletteStyle.Neutral to "中性简约（Neutral）",
        ThemePaletteStyle.Vibrant to "鲜明活泼（Vibrant）",
        ThemePaletteStyle.Expressive to "表现力（Expressive）",
        ThemePaletteStyle.Rainbow to "彩虹（Rainbow）",
        ThemePaletteStyle.FruitSalad to "果缤纷（Fruit Salad）",
        ThemePaletteStyle.Monochrome to "单色（Monochrome）"
    )

    MorphPageScaffold(
        title = "设置",
        subtitle = "外观、模糊与转换偏好",
        outerPadding = outerPadding,
        ambientBackground = ambientBackground
    ) {
        item(key = "appearance-title") { SmallTitle(text = "外观") }
        item(key = "appearance") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                val darkModes = listOf(-1, 0, 1)
                MorphDropdown(
                    title = "深色模式",
                    items = listOf("跟随系统", "浅色", "深色"),
                    selectedIndex = darkModes.indexOf(darkModeOverride).coerceAtLeast(0),
                    onSelectedIndexChange = { index ->
                        SettingsRepository.setDarkModeOverride(darkModes.getOrElse(index) { -1 })
                    }
                )
                SwitchPreference(
                    title = "Monet 动态取色",
                    summary = "根据系统壁纸生成主题色板（Android 12+）",
                    checked = monetEnabled,
                    onCheckedChange = { SettingsRepository.setMonetEnabled(it) }
                )
                MorphDropdown(
                    title = "色板风格",
                    items = paletteOptions.map { it.second },
                    selectedIndex = paletteOptions.indexOfFirst { it.first == paletteStyle }.coerceAtLeast(0),
                    onSelectedIndexChange = { index ->
                        paletteOptions.getOrNull(index)?.first?.let { SettingsRepository.setPaletteStyle(it) }
                    }
                )
                SwitchPreference(
                    title = "超椭圆圆角（Squircle）",
                    summary = "使用连续曲率圆角轮廓",
                    checked = squircleEnabled,
                    onCheckedChange = { SettingsRepository.setSquircleEnabled(it) }
                )
            }
        }

        item(key = "glass-title") { SmallTitle(text = "玻璃与模糊") }
        item(key = "glass") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                SwitchPreference(
                    title = "背景毛玻璃",
                    summary = if (shaderSupported) {
                        "启用 HyperOS 4 玻璃折射与模糊材质"
                    } else {
                        "当前系统低于 Android 13，自动使用降级材质（API 33+ 支持）"
                    },
                    checked = backgroundBlurEnabled,
                    onCheckedChange = { SettingsRepository.setBackgroundBlurEnabled(it) }
                )
                SwitchPreference(
                    title = "环境渐变底纹",
                    summary = "在页面底部绘制柔和渐变，让毛玻璃折射更有层次",
                    checked = ambientBackground,
                    onCheckedChange = onAmbientBackgroundChange
                )
            }
        }

        item(key = "conversion-title") { SmallTitle(text = "转换") }
        item(key = "conversion") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                val concurrencyValues = listOf(1, 2, 3, 4)
                MorphDropdown(
                    title = "最大并发任务数",
                    summary = "同时进行的 FFmpeg 子进程数量，多核设备可调高",
                    items = listOf("1 个（省电稳妥）", "2 个（推荐）", "3 个", "4 个（高性能设备）"),
                    selectedIndex = (taskConcurrency - 1).coerceIn(0, 3),
                    onSelectedIndexChange = { index ->
                        SettingsRepository.setTaskConcurrency(concurrencyValues.getOrElse(index) { 2 })
                    }
                )
                ArrowPreference(
                    title = "输出目录",
                    summary = if (outputTreeUri.isNullOrBlank()) {
                        "默认：按类型自动保存到 Music / Pictures / Download 下的 Morph 目录"
                    } else {
                        "自定义目录：" + (Uri.parse(outputTreeUri).lastPathSegment ?: outputTreeUri.orEmpty())
                    },
                    onClick = { treeLauncher.launch(null) }
                )
                if (!outputTreeUri.isNullOrBlank()) {
                    ArrowPreference(
                        title = "恢复默认输出目录",
                        summary = "改回系统音乐库 / 相册 / Download 自动归类保存",
                        onClick = {
                            SettingsRepository.setOutputTreeUri(null)
                            Toast.makeText(context, "已恢复默认保存位置", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }

        item(key = "about-title") { SmallTitle(text = "关于") }
        item(key = "about") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                BasicComponent(
                    title = "版本",
                    summary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · arm64-v8a · 纯本地离线"
                )
                BasicComponent(
                    title = "开源许可",
                    summary = "Morph: MITNC-1.0 · FFmpeg: LGPL-2.1+ · Miuix: Apache-2.0"
                )
            }
        }
    }
}
