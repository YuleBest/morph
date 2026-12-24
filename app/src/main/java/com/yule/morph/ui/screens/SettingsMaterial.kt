package com.yule.morph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.UiMode
import com.yule.morph.ui.components.M3ChoiceBlock
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedChoiceItem
import com.yule.morph.ui.components.M3SegmentedControl
import com.yule.morph.ui.components.M3SegmentedItem
import com.yule.morph.ui.components.M3SegmentedSwitchItem
import com.yule.morph.ui.components.MaterialPageScaffold

@Composable
internal fun SettingsMaterial(
    state: SettingsUiState,
    actions: SettingsActions
) {
    MaterialPageScaffold(title = "设置") {
        item(key = "ui_style") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(18.dp)
            ) {
                Text(
                    text = "界面风格",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.uiMode == UiMode.Material) "Material 3 Expressive · 色调分层与弹簧动效"
                    else "Miuix · HyperOS 原生质感",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                )
                Spacer(Modifier.height(14.dp))
                M3SegmentedControl(
                    options = listOf("Material", "Miuix"),
                    selectedIndex = if (state.uiMode == UiMode.Material) 0 else 1,
                    onSelect = { idx -> actions.onUiModeChange(if (idx == 0) UiMode.Material else UiMode.Miuix) }
                )
            }
        }

        // 外观模式
        item(key = "dark_header") { M3SectionHeader("外观模式") }
        item(key = "dark_seg") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
            ) {
                M3ChoiceBlock(
                    title = "深色模式",
                    options = listOf("跟随系统", "浅色", "深色"),
                    selectedIndex = listOf(-1, 0, 1).indexOf(state.darkModeOverride).coerceAtLeast(0),
                    onSelect = { idx -> actions.onDarkModeChange(listOf(-1, 0, 1)[idx]) },
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }

        // 颜色与取色
        item(key = "color_header") { M3SectionHeader("主题颜色") }
        item(key = "color_group") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                val colorCount = if (state.monetEnabledForCurrentMode) 2 else 3
                M3SegmentedSwitchItem(
                    index = 0,
                    count = colorCount,
                    title = "Monet 壁纸动态取色",
                    summary = "跟随系统壁纸生成主题色板",
                    checked = state.monetEnabledForCurrentMode,
                    onCheckedChange = actions.onMonetChange
                )
                if (!state.monetEnabledForCurrentMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.material3.ListItemDefaults.segmentedShapes(1, 3).shape)
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .padding(18.dp)
                    ) {
                        Text("主题种子色", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KEY_COLOR_SWATCHES.take(4).forEach { argb ->
                                ColorDot(
                                    argb = argb,
                                    selected = state.currentKeyColor == argb,
                                    onClick = { actions.onKeyColorChange(argb) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KEY_COLOR_SWATCHES.drop(4).forEach { argb ->
                                ColorDot(
                                    argb = argb,
                                    selected = state.currentKeyColor == argb,
                                    onClick = { actions.onKeyColorChange(argb) }
                                )
                            }
                        }
                    }
                }
                M3SegmentedChoiceItem(
                    index = if (state.monetEnabledForCurrentMode) 1 else 2,
                    count = colorCount,
                    title = "色板风格",
                    selectedLabel = PALETTE_STYLE_OPTIONS.firstOrNull { it.first == state.paletteStyle }?.second?.substringBefore("（") ?: state.paletteStyle.name,
                    onClick = actions.onPickPaletteStyle
                )
            }
        }

        // 字体与等宽排版
        item(key = "font_header") { M3SectionHeader("字体") }
        item(key = "font_group") {
            val fontOptionLabel = when (state.fontOption) {
                FontOption.GOOGLE_SANS_FLEX -> "Google Sans Flex"
                FontOption.SYSTEM -> "系统默认"
                FontOption.CUSTOM -> "自定义"
            }
            val fontOptionSummary = when (state.fontOption) {
                FontOption.GOOGLE_SANS_FLEX -> "内置可变字体（连续字重、字宽与圆度轴）"
                FontOption.SYSTEM -> "使用系统默认界面字体"
                FontOption.CUSTOM -> state.customFontName.ifBlank { "尚未选择 .ttf 文件（暂用内置字体）" }
            }
            val totalRows = (if (state.fontOption == FontOption.CUSTOM) 3 else 2) +
                (if (state.monoFontEnabled) (if (state.monoFontCustom) 2 else 1) else 0)
            var ri = 0
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                M3SegmentedChoiceItem(
                    index = ri++,
                    count = totalRows,
                    title = "主字体",
                    selectedLabel = fontOptionLabel,
                    summary = fontOptionSummary,
                    onClick = actions.onPickFontOption
                )
                if (state.fontOption == FontOption.CUSTOM) {
                    M3SegmentedItem(
                        index = ri++,
                        count = totalRows,
                        title = "更换自定义字体 (.ttf)",
                        summary = "选择 TTF 字体文件（也兼容 OTF）",
                        onClick = actions.onPickCustomFont
                    )
                }
                M3SegmentedSwitchItem(
                    index = ri++,
                    count = totalRows,
                    title = "启用等宽字体",
                    summary = "应用于文件大小、路径、进度百分比与格式标签",
                    checked = state.monoFontEnabled,
                    onCheckedChange = actions.onMonoEnabledChange
                )
                if (state.monoFontEnabled) {
                    M3SegmentedChoiceItem(
                        index = ri++,
                        count = totalRows,
                        title = "等宽字体来源",
                        selectedLabel = if (state.monoFontCustom) "自定义" else "系统等宽",
                        onClick = actions.onPickMonoSource
                    )
                    if (state.monoFontCustom) {
                        M3SegmentedItem(
                            index = ri++,
                            count = totalRows,
                            title = "自定义等宽字体 (.ttf)",
                            summary = state.monoFontName.ifBlank { "点击选择 .ttf 文件" },
                            onClick = actions.onPickMonoFont
                        )
                    }
                }
            }
        }

        // 材质与模糊
        item(key = "glass_header") { M3SectionHeader("材质与圆角（Miuix 模式生效）") }
        item(key = "glass_group") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                M3SegmentedSwitchItem(
                    index = 0,
                    count = 2,
                    title = "毛玻璃模糊",
                    summary = if (state.shaderSupported) "Android 13+ 玻璃模糊材质" else "需 Android 13+，当前已自动降级",
                    checked = state.backgroundBlurEnabled,
                    onCheckedChange = actions.onBlurChange
                )
                M3SegmentedSwitchItem(
                    index = 1,
                    count = 2,
                    title = "超椭圆圆角（Squircle）",
                    summary = "连续曲率圆角轮廓",
                    checked = state.squircleEnabled,
                    onCheckedChange = actions.onSquircleChange
                )
            }
        }

        // 后台运行
        item(key = "bg_header") { M3SectionHeader("后台运行") }
        item(key = "bg_group") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                M3SegmentedChoiceItem(
                    index = 0,
                    count = 2,
                    title = "忽略电池优化",
                    selectedLabel = if (state.ignoringBatteryOptimizations) "已允许" else "未开启",
                    summary = if (state.ignoringBatteryOptimizations) "已加入系统白名单，后台不易被冻结" else "建议开启，避免切后台或熄屏时进度卡住",
                    onClick = actions.onRequestIgnoreBattery
                )
                M3SegmentedItem(
                    index = 1,
                    count = 2,
                    title = "厂商后台运行设置",
                    summary = "将 Morph 的后台限制设为「允许后台运行」",
                    onClick = actions.onOpenAppBatterySettings
                )
            }
        }

        // 通知
        item(key = "notify_header") { M3SectionHeader("通知") }
        item(key = "notify_group") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                M3SegmentedSwitchItem(
                    index = 0,
                    count = if (state.liveUpdateSupported) 2 else 1,
                    title = "实时更新通知（Live Updates）",
                    summary = when {
                        !state.liveUpdateSupported -> "需要 Android 16 及以上，当前系统使用标准进度通知"
                        state.canPostPromoted -> "状态栏胶囊、锁屏置顶与展开进度卡实时显示"
                        else -> "系统尚未允许实时更新，可开启后点击下方项授权"
                    },
                    checked = state.liveUpdateEnabled && state.liveUpdateSupported,
                    onCheckedChange = actions.onLiveUpdateChange,
                    enabled = state.liveUpdateSupported
                )
                if (state.liveUpdateSupported) {
                    M3SegmentedItem(
                        index = 1,
                        count = 2,
                        title = "实时更新系统权限",
                        summary = if (state.canPostPromoted) "已允许 · 点击调整系统授权" else "点击前往系统设置允许实时更新",
                        onClick = actions.onOpenLiveUpdateSettings
                    )
                }
            }
        }

        // 转换
        item(key = "conv_header") { M3SectionHeader("转换") }
        item(key = "conv_group") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                val outSummary = outputDirSummary(state.outputTreeUri)
                M3SegmentedChoiceItem(
                    index = 0,
                    count = 3,
                    title = "最大并发任务数",
                    selectedLabel = "${state.taskConcurrency} 个",
                    onClick = actions.onPickConcurrency
                )
                M3SegmentedItem(
                    index = 1,
                    count = 3,
                    title = "输出目录",
                    summary = outSummary,
                    onClick = actions.onPickOutputDir
                )
                if (!state.outputTreeUri.isNullOrBlank()) {
                    M3SegmentedItem(
                        index = 2,
                        count = 3,
                        title = "恢复默认输出目录",
                        summary = "按音乐 / 图片 / Download 自动归类",
                        onClick = actions.onResetOutputDir
                    )
                }
            }
        }

        // 关于
        item(key = "about_header") { M3SectionHeader("关于") }
        item(key = "about_group") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(androidx.compose.material3.ListItemDefaults.SegmentedGap)
            ) {
                M3SegmentedItem(index = 0, count = 2, title = "版本", summary = state.versionSummary)
                M3SegmentedItem(
                    index = 1,
                    count = 2,
                    title = "开源许可",
                    summary = "MITNC-1.0 · FFmpeg LGPL-2.1+ · MaterialKolor MIT/Apache-2.0"
                )
            }
        }
    }
}

@Composable
private fun ColorDot(argb: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .then(
                if (selected) Modifier.border(
                    width = 3.dp,
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape
                ) else Modifier
            )
            .clickable(onClick = onClick)
    )
}
