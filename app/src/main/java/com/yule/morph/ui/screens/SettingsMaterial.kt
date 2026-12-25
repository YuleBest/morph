package com.yule.morph.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.yule.morph.ui.components.PredictiveBackState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.HomeBlock
import com.yule.morph.ui.components.M3ChoiceBlock
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedChoiceItem
import com.yule.morph.ui.components.M3SegmentedItem
import com.yule.morph.ui.components.M3SegmentedSwitchItem
import com.yule.morph.ui.components.MaterialPageScaffold

internal const val SETTINGS_SECTION_APPEARANCE = "appearance"
internal const val SETTINGS_SECTION_HOME_LAYOUT = "home_layout"
internal const val SETTINGS_SECTION_CONVERT = "convert"
internal const val SETTINGS_SECTION_BACKGROUND = "background"
internal const val SETTINGS_SECTION_ABOUT = "about"
internal const val SETTINGS_SECTION_AI = "ai_settings"

@Composable
internal fun SettingsMaterial(
    state: SettingsUiState,
    actions: SettingsActions,
    section: String?,
    onOpenSection: (String) -> Unit,
    onBack: () -> Unit,
    onOpenAgent: () -> Unit = {},
    predictiveBackState: PredictiveBackState? = null
) {
    AnimatedContent(
        targetState = section,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (predictiveBackState?.suppressTransitionForRender == true) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val forward = initialState == null && targetState != null
                val enterOffset: (Int) -> Int = { fullWidth -> if (forward) fullWidth else -fullWidth }
                val exitOffset: (Int) -> Int = { fullWidth -> if (forward) -fullWidth else fullWidth }
                (
                    slideInHorizontally(tween(280, easing = FastOutSlowInEasing), initialOffsetX = enterOffset) +
                        fadeIn(tween(220))
                    ) togetherWith (
                    slideOutHorizontally(tween(280, easing = FastOutSlowInEasing), targetOffsetX = exitOffset) +
                        fadeOut(tween(200))
                    )
            }
        },
        label = "settingsSectionTransition"
    ) { targetSection ->
        when (targetSection) {
            SETTINGS_SECTION_APPEARANCE -> MaterialPageScaffold(title = "外观设置", onBack = onBack) {
                settingsAppearanceItems(state, actions)
            }
            SETTINGS_SECTION_HOME_LAYOUT -> MaterialPageScaffold(title = "首页布局", onBack = onBack) {
                settingsHomeLayoutItems(state, actions)
            }
            SETTINGS_SECTION_CONVERT -> MaterialPageScaffold(title = "转换与输出", onBack = onBack) {
                settingsConvertItems(state, actions)
            }
            SETTINGS_SECTION_BACKGROUND -> MaterialPageScaffold(title = "后台与通知", onBack = onBack) {
                settingsBackgroundItems(state, actions)
                settingsNotifyItems(state, actions)
            }
            SETTINGS_SECTION_AI -> MaterialPageScaffold(title = "AI 助手（BYOK）", onBack = onBack) {
                item(key = "ai_settings_panel") { AiSettingsPanel(onOpenAgent = onOpenAgent) }
            }
            SETTINGS_SECTION_ABOUT -> MaterialPageScaffold(title = "关于 Morph", onBack = onBack) {
                settingsAboutItems(state)
            }
            else -> SettingsRootMaterial(state = state, onOpenSection = onOpenSection)
        }
    }
}

@Composable
private fun SettingsRootMaterial(
    state: SettingsUiState,
    onOpenSection: (String) -> Unit
) {
    MaterialPageScaffold(title = "设置") {
        val darkLabel = when (state.darkModeOverride) {
            0 -> "浅色"
            1 -> "深色"
            else -> "跟随系统"
        }
        val colorLabel = if (state.monetEnabled) "Monet 取色" else state.paletteStyle.label
        val fontLabel = when (state.fontOption) {
            FontOption.GOOGLE_SANS_FLEX -> "Google Sans Flex"
            FontOption.SYSTEM -> "系统字体"
            FontOption.CUSTOM -> "自定义字体"
        }

        item(key = "root_personal_header") { M3SectionHeader("个性化") }
        item(key = "root_personal_group") {
            SettingsNavGroup(
                entries = listOf(
                    Triple("外观设置", "$darkLabel · $colorLabel · $fontLabel" + if (state.pureBlackBackground) " · 纯黑背景" else "", SETTINGS_SECTION_APPEARANCE),
                    Triple("首页布局", "区块排序与显示（当前 ${state.homeBlocks.size} 个区块）", SETTINGS_SECTION_HOME_LAYOUT)
                ),
                onOpenSection = onOpenSection
            )
        }

        item(key = "root_work_header") { M3SectionHeader("任务与系统") }
        item(key = "root_work_group") {
            val outputLabel = if (state.outputTreeUri.isNullOrBlank()) "自动分类保存" else "自定义输出目录"
            val batteryLabel = if (state.ignoringBatteryOptimizations) "电池优化已放行" else "电池优化未放行"
            val liveLabel = if (state.liveUpdateEnabled && state.liveUpdateSupported) "实时通知已开" else "实时通知未开"
            SettingsNavGroup(
                entries = listOf(
                    Triple("转换与输出", "并发 ${state.taskConcurrency} 个 · $outputLabel", SETTINGS_SECTION_CONVERT),
                    Triple("后台与通知", "$batteryLabel · $liveLabel", SETTINGS_SECTION_BACKGROUND)
                ),
                onOpenSection = onOpenSection
            )
        }

        item(key = "root_ai_header") { M3SectionHeader("AI 助手") }
        item(key = "root_ai_group") {
            val hasKey by com.yule.morph.agent.data.AiSettingsRepository.hasApiKey.collectAsState()
            val aiModel by com.yule.morph.agent.data.AiSettingsRepository.model.collectAsState()
            val summary = if (hasKey) "已配置密钥 · 当前模型 $aiModel" else "BYOK 自备密钥 · 不用 AI 时完全离线，零联网"
            SettingsNavGroup(
                entries = listOf(Triple("AI 助手（BYOK）", summary, SETTINGS_SECTION_AI)),
                onOpenSection = onOpenSection
            )
        }

        item(key = "root_other_header") { M3SectionHeader("其他") }
        item(key = "root_other_group") {
            SettingsNavGroup(
                entries = listOf(
                    Triple("关于 Morph", state.versionSummary, SETTINGS_SECTION_ABOUT)
                ),
                onOpenSection = onOpenSection
            )
        }
    }
}

@Composable
private fun SettingsNavGroup(
    entries: List<Triple<String, String, String>>,
    onOpenSection: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        entries.forEachIndexed { index, (title, summary, sectionId) ->
            M3SegmentedItem(
                index = index,
                count = entries.size,
                title = title,
                summary = summary,
                onClick = { onOpenSection(sectionId) },
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
    }
}

private fun LazyListScope.settingsAppearanceItems(
    state: SettingsUiState,
    actions: SettingsActions
) {
    // 外观模式
    item(key = "dark_header") { M3SectionHeader("深色模式") }
    item(key = "dark_seg") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
        ) {
            M3ChoiceBlock(
                title = "外观模式",
                options = listOf("跟随系统", "浅色", "深色"),
                selectedIndex = listOf(-1, 0, 1).indexOf(state.darkModeOverride).coerceAtLeast(0),
                onSelect = { idx -> actions.onDarkModeChange(listOf(-1, 0, 1)[idx]) },
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }

    item(key = "pure_black_bg_switch") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            M3SegmentedSwitchItem(
                index = 0,
                count = 1,
                title = "纯黑背景",
                summary = if (state.pureBlackBackground) "已开启：深色模式下页面背景显示为纯黑 #000000（卡片颜色保持不变）" else "开启后，深色模式的页面底色变为纯黑 #000000（仅页面背景，不改变卡片颜色；浅色模式不受影响）",
                checked = state.pureBlackBackground,
                onCheckedChange = actions.onPureBlackChange
            )
        }
    }

    item(key = "gesture_section_header") { M3SectionHeader("动效与手势") }
    item(key = "predictive_back_switch") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            M3SegmentedSwitchItem(
                index = 0,
                count = 1,
                title = "预测性返回动画",
                summary = if (state.predictiveBackEnabled) "已开启：边缘滑动返回时跟手向左滑出，只使用预测手势动画（不叠加普通过渡）" else "已关闭：返回时使用普通的页面滑动过渡动画，不显示跟手预览",
                checked = state.predictiveBackEnabled,
                onCheckedChange = actions.onPredictiveBackChange
            )
        }
    }

    item(key = "ui_scale_header") { M3SectionHeader("界面缩放") }
    item(key = "ui_scale_card") {
        val scaleOptions = listOf(85, 90, 95, 100, 105, 110, 115)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("界面缩放比例", style = MaterialTheme.typography.titleSmall)
                    Text("范围 85%–115%，同步缩放界面与文字大小", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${state.uiScalePercent}%",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            androidx.compose.material3.Slider(
                value = state.uiScalePercent.toFloat(),
                onValueChange = { actions.onUiScaleChange(it.roundToInt()) },
                valueRange = 85f..115f,
                steps = 29
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                scaleOptions.forEach { p ->
                    androidx.compose.material3.FilterChip(
                        selected = state.uiScalePercent == p,
                        onClick = { actions.onUiScaleChange(p) },
                        label = { Text(if (p == 100) "100% 默认" else "$p%") }
                    )
                }
            }
        }
    }

    // 主题颜色
    item(key = "color_header") { M3SectionHeader("主题颜色") }
    item(key = "color_group") {
        val colorCount = if (state.monetEnabled) 2 else 3
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            M3SegmentedSwitchItem(
                index = 0,
                count = colorCount,
                title = "Monet 壁纸动态取色",
                summary = "跟随系统壁纸生成主题色板",
                checked = state.monetEnabled,
                onCheckedChange = actions.onMonetChange
            )
            if (!state.monetEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(18.dp)
                ) {
                    Text("主题种子色", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KEY_COLOR_SWATCHES.take(4).forEach { argb ->
                            ColorDot(argb = argb, selected = state.seedColor == argb, onClick = { actions.onSeedColorChange(argb) })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KEY_COLOR_SWATCHES.drop(4).forEach { argb ->
                            ColorDot(argb = argb, selected = state.seedColor == argb, onClick = { actions.onSeedColorChange(argb) })
                        }
                    }
                }
            }
            M3SegmentedChoiceItem(
                index = if (state.monetEnabled) 1 else 2,
                count = colorCount,
                title = "色板风格",
                selectedLabel = state.paletteStyle.label,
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
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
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
}

private fun LazyListScope.settingsHomeLayoutItems(
    state: SettingsUiState,
    actions: SettingsActions
) {
    item(key = "layout_header") { M3SectionHeader("首页区块") }
    item(key = "layout_card") {
        val visibleBlocks = state.homeBlocks
        val hiddenBlocks = HomeBlock.defaultOrder().filter { it !in visibleBlocks }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Text(
                text = "上下移动调整区块顺序；搜索和功能区固定保留不能隐藏",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            visibleBlocks.forEachIndexed { index, block ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = block.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (block.canHide) "可调整顺序或隐藏" else "固定区块（不可删除）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { actions.onMoveHomeBlock(index, -1) },
                        enabled = index > 0
                    ) {
                        Icon(imageVector = Icons.Rounded.KeyboardArrowUp, contentDescription = "上移")
                    }
                    IconButton(
                        onClick = { actions.onMoveHomeBlock(index, 1) },
                        enabled = index < visibleBlocks.lastIndex
                    ) {
                        Icon(imageVector = Icons.Rounded.KeyboardArrowDown, contentDescription = "下移")
                    }
                    if (block.canHide) {
                        IconButton(onClick = { actions.onHideHomeBlock(block) }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "隐藏",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "固定不可隐藏",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (index < visibleBlocks.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }

            if (hiddenBlocks.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "已隐藏区块（点击加回首页）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    hiddenBlocks.forEach { block ->
                        AssistChip(
                            onClick = { actions.onRestoreHomeBlock(block) },
                            label = { Text(block.label) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = actions.onResetHomeBlocks) {
                    Text("恢复默认布局")
                }
            }
        }
    }
}

private fun LazyListScope.settingsBackgroundItems(
    state: SettingsUiState,
    actions: SettingsActions
) {
    item(key = "bg_header") { M3SectionHeader("后台运行") }
    item(key = "bg_group") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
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
                title = "后台运行设置",
                summary = "在系统设置中允许 Morph 后台运行",
                onClick = actions.onOpenAppBatterySettings
            )
        }
    }
}

private fun LazyListScope.settingsNotifyItems(
    state: SettingsUiState,
    actions: SettingsActions
) {
    item(key = "notify_header") { M3SectionHeader("通知") }
    item(key = "notify_group") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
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
}

private fun LazyListScope.settingsConvertItems(
    state: SettingsUiState,
    actions: SettingsActions
) {
    item(key = "conv_header") { M3SectionHeader("转换队列与保存位置") }
    item(key = "conv_group") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            val convCount = if (state.outputTreeUri.isNullOrBlank()) 2 else 3
            M3SegmentedChoiceItem(
                index = 0,
                count = convCount,
                title = "最大并发任务数",
                selectedLabel = "${state.taskConcurrency} 个",
                onClick = actions.onPickConcurrency
            )
            M3SegmentedItem(
                index = 1,
                count = convCount,
                title = "输出目录",
                summary = outputDirSummary(state.outputTreeUri),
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
}

private fun LazyListScope.settingsAboutItems(state: SettingsUiState) {
    item(key = "about_header") { M3SectionHeader("版本与许可") }
    item(key = "about_group") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            M3SegmentedItem(index = 0, count = 3, title = "版本", summary = state.versionSummary)
            M3SegmentedItem(
                index = 1,
                count = 3,
                title = "开源许可",
                summary = "MITNC-1.0 · FFmpeg LGPL-2.1+ · Google Sans Flex OFL-1.1 · Zip4j / ZXing / OkHttp / Markdown Renderer Apache-2.0"
            )
            M3SegmentedItem(
                index = 2,
                count = 3,
                title = "支持纯离线使用",
                summary = "本地文件转换与常规单位换算 100% 离线、不上传文件；汇率与 BYOK Agent 为可选联网功能（均可在设置中关闭）"
            )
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
