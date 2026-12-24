package com.yule.morph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.UiMode
import com.yule.morph.ui.components.MiuixPageScaffold
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import com.yule.morph.ui.components.MiuixSegmentedControl
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SettingsMiuix(
    state: SettingsUiState,
    actions: SettingsActions
) {
    MiuixPageScaffold(title = "设置") {
        item(key = "ui_style") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                BasicComponent(
                    title = "界面风格",
                    summary = if (state.uiMode == UiMode.Miuix) "当前：Miuix（HyperOS）" else "当前：Material 3 Expressive"
                )
                Spacer(Modifier.height(10.dp))
                MiuixSegmentedControl(
                    options = listOf("Material", "Miuix"),
                    selectedIndex = if (state.uiMode == UiMode.Material) 0 else 1,
                    onSelect = { idx -> actions.onUiModeChange(if (idx == 0) UiMode.Material else UiMode.Miuix) }
                )
            }
        }

        item(key = "appearance_title") { SmallTitle(text = "外观") }
        item(key = "appearance") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "深色模式",
                    summary = listOf("跟随系统", "浅色", "深色")[listOf(-1, 0, 1).indexOf(state.darkModeOverride).coerceAtLeast(0)],
                    onClick = actions.onPickDarkMode
                )
                SwitchPreference(
                    title = "Monet 动态取色",
                    summary = "跟随壁纸生成主题色板（当前 Miuix 模式）",
                    checked = state.miuixMonetEnabled,
                    onCheckedChange = actions.onMonetChange
                )
                ArrowPreference(
                    title = "色板风格",
                    summary = PALETTE_STYLE_OPTIONS.firstOrNull { it.first == state.paletteStyle }?.second
                        ?: state.paletteStyle.name,
                    onClick = actions.onPickPaletteStyle
                )
            }
        }

        if (!state.miuixMonetEnabled) {
            item(key = "key_color_card") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    BasicComponent(title = "主题色", summary = "点选颜色")
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        KEY_COLOR_SWATCHES.take(4).forEach { argb ->
                            MiuixColorDot(argb, state.miuixKeyColor == argb, actions.onKeyColorChange)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        KEY_COLOR_SWATCHES.drop(4).forEach { argb ->
                            MiuixColorDot(argb, state.miuixKeyColor == argb, actions.onKeyColorChange)
                        }
                    }
                }
            }
        }

        item(key = "font_title") { SmallTitle(text = "字体") }
        item(key = "font_card") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                val fontLabel = when (state.fontOption) {
                    FontOption.GOOGLE_SANS_FLEX -> "Google Sans Flex（内置可变字体）"
                    FontOption.SYSTEM -> "系统默认"
                    FontOption.CUSTOM -> "自定义：" + state.customFontName.ifBlank { "未选择文件" }
                }
                ArrowPreference(title = "主字体", summary = fontLabel, onClick = actions.onPickFontOption)
                if (state.fontOption == FontOption.CUSTOM) {
                    ArrowPreference(title = "更换自定义字体 (.ttf)", summary = "选择 TTF 字体文件", onClick = actions.onPickCustomFont)
                }
                SwitchPreference(
                    title = "启用等宽字体",
                    summary = "应用于文件大小、路径、进度与格式标签",
                    checked = state.monoFontEnabled,
                    onCheckedChange = actions.onMonoEnabledChange
                )
                if (state.monoFontEnabled) {
                    ArrowPreference(
                        title = "等宽字体来源",
                        summary = if (state.monoFontCustom) "自定义 TTF" else "系统等宽字体",
                        onClick = actions.onPickMonoSource
                    )
                    if (state.monoFontCustom) {
                        ArrowPreference(
                            title = "自定义等宽字体 (.ttf)",
                            summary = state.monoFontName.ifBlank { "点击选择 .ttf 文件" },
                            onClick = actions.onPickMonoFont
                        )
                    }
                }
            }
        }

        item(key = "glass_title") { SmallTitle(text = "材质与圆角") }
        item(key = "glass") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                SwitchPreference(
                    title = "背景毛玻璃",
                    summary = if (state.shaderSupported) "Android 13+ 玻璃模糊材质" else "需 Android 13+，当前已降级",
                    checked = state.backgroundBlurEnabled,
                    onCheckedChange = actions.onBlurChange
                )
                SwitchPreference(
                    title = "超椭圆圆角（Squircle）",
                    summary = "连续曲率圆角轮廓",
                    checked = state.squircleEnabled,
                    onCheckedChange = actions.onSquircleChange
                )
            }
        }

        item(key = "bg_title") { SmallTitle(text = "后台运行") }
        item(key = "bg_card") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "忽略电池优化",
                    summary = if (state.ignoringBatteryOptimizations) "已允许" else "未开启，点击允许避免后台卡住",
                    onClick = actions.onRequestIgnoreBattery
                )
                ArrowPreference(
                    title = "厂商后台运行设置",
                    summary = "在系统设置中允许 Morph 后台运行",
                    onClick = actions.onOpenAppBatterySettings
                )
            }
        }

        item(key = "notify_title") { SmallTitle(text = "通知") }
        item(key = "notify_card") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                SwitchPreference(
                    title = "实时更新通知",
                    summary = when {
                        !state.liveUpdateSupported -> "需 Android 16 及以上"
                        state.canPostPromoted -> "胶囊、锁屏与进度卡实时更新"
                        else -> "未获系统实时更新授权"
                    },
                    checked = state.liveUpdateEnabled && state.liveUpdateSupported,
                    onCheckedChange = actions.onLiveUpdateChange,
                    enabled = state.liveUpdateSupported
                )
                if (state.liveUpdateSupported) {
                    ArrowPreference(
                        title = "实时更新系统权限",
                        summary = if (state.canPostPromoted) "已允许" else "点击前往系统开启",
                        onClick = actions.onOpenLiveUpdateSettings
                    )
                }
            }
        }

        item(key = "conv_title") { SmallTitle(text = "转换") }
        item(key = "conv") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "最大并发任务数",
                    summary = "${state.taskConcurrency} 个",
                    onClick = actions.onPickConcurrency
                )
                ArrowPreference(
                    title = "输出目录",
                    summary = outputDirSummary(state.outputTreeUri),
                    onClick = actions.onPickOutputDir
                )
                if (!state.outputTreeUri.isNullOrBlank()) {
                    ArrowPreference(
                        title = "恢复默认输出目录",
                        summary = "改回音乐 / 图片 / Download 自动归类",
                        onClick = actions.onResetOutputDir
                    )
                }
            }
        }

        item(key = "about_title") { SmallTitle(text = "关于") }
        item(key = "about") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp)
            ) {
                BasicComponent(title = "版本", summary = state.versionSummary)
                BasicComponent(title = "开源许可", summary = "MITNC-1.0 · FFmpeg LGPL-2.1+")
            }
        }
    }
}

@Composable
private fun MiuixColorDot(argb: Int, selected: Boolean, onSelect: (Int) -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .clickable { onSelect(argb) },
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(Color.White))
        }
    }
}
