package com.yule.morph.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.BuildConfig
import com.yule.morph.data.PaletteStyle
import com.yule.morph.data.SettingsRepository
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.HomeBlock
import com.yule.morph.ui.components.AppOptionSheet
import com.yule.morph.ui.components.PredictiveBackContainer
import com.yule.morph.ui.components.rememberPredictiveBackState
import com.yule.morph.ui.components.OptionPickerRequest
import com.yule.morph.ui.components.isIgnoringBatteryOptimizations
import com.yule.morph.ui.components.openVendorBackgroundSettings
import com.yule.morph.ui.components.rememberOnResumeTick
import com.yule.morph.ui.components.requestIgnoreBatteryOptimizations
import com.yule.morph.ui.theme.copyCustomFontToInternal

internal data class SettingsUiState(
    val darkModeOverride: Int,
    val pureBlackBackground: Boolean = false,
    val predictiveBackEnabled: Boolean = true,
    val uiScalePercent: Int = 100,
    val monetEnabled: Boolean,
    val seedColor: Int,
    val paletteStyle: PaletteStyle,
    val taskConcurrency: Int,
    val outputTreeUri: String?,
    val liveUpdateEnabled: Boolean,
    val liveUpdateSupported: Boolean,
    val canPostPromoted: Boolean,
    val fontOption: FontOption,
    val customFontName: String,
    val monoFontEnabled: Boolean,
    val monoFontCustom: Boolean,
    val monoFontName: String,
    val ignoringBatteryOptimizations: Boolean,
    val homeBlocks: List<HomeBlock>
) {
    val versionSummary: String =
        "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · arm64-v8a · 支持纯离线"
}

internal class SettingsActions(
    val onDarkModeChange: (Int) -> Unit,
    val onPureBlackChange: (Boolean) -> Unit = {},
    val onPredictiveBackChange: (Boolean) -> Unit = {},
    val onUiScaleChange: (Int) -> Unit = {},
    val onMonetChange: (Boolean) -> Unit,
    val onSeedColorChange: (Int) -> Unit,
    val onPickPaletteStyle: () -> Unit,
    val onPickConcurrency: () -> Unit,
    val onPickOutputDir: () -> Unit,
    val onResetOutputDir: () -> Unit,
    val onLiveUpdateChange: (Boolean) -> Unit,
    val onOpenLiveUpdateSettings: () -> Unit,
    val onRequestIgnoreBattery: () -> Unit,
    val onOpenAppBatterySettings: () -> Unit,
    val onPickFontOption: () -> Unit,
    val onPickCustomFont: () -> Unit,
    val onMonoEnabledChange: (Boolean) -> Unit,
    val onPickMonoSource: () -> Unit,
    val onPickMonoFont: () -> Unit,
    val onMoveHomeBlock: (Int, Int) -> Unit,
    val onHideHomeBlock: (HomeBlock) -> Unit,
    val onRestoreHomeBlock: (HomeBlock) -> Unit,
    val onResetHomeBlocks: () -> Unit
)

internal val KEY_COLOR_SWATCHES: List<Int> = listOf(
    0xFF6750A4.toInt(), // M3 经典紫
    0xFF3482FF.toInt(), // 海盐蓝
    0xFF0F766E.toInt(), // 深墨青
    0xFF00897B.toInt(), // 青碧
    0xFFE91E63.toInt(), // 品红
    0xFFF44336.toInt(), // 朱红
    0xFFFF6D00.toInt(), // 暖橙
    0xFF546E7A.toInt()  // 蓝灰
)

internal val PALETTE_STYLE_OPTIONS: List<Pair<PaletteStyle, String>> =
    PaletteStyle.entries.map { it to "${it.label}（${it.name}）" }

internal fun outputDirSummary(uri: String?): String =
    if (uri.isNullOrBlank()) "自动分类（Music / Pictures / Download）"
    else "自定义：" + (Uri.parse(uri).lastPathSegment ?: uri)

@Composable
fun SettingsScreen(
    isActivePage: Boolean = true,
    requestedSection: String? = null,
    onRequestedSectionConsumed: () -> Unit = {},
    onOpenAgent: () -> Unit = {}
) {
    var openSection by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requestedSection) {
        if (!requestedSection.isNullOrBlank()) {
            openSection = requestedSection
            onRequestedSectionConsumed()
        }
    }
    val settingsBackState = rememberPredictiveBackState()
    val context = LocalContext.current
    val darkModeOverride by SettingsRepository.darkModeOverride.collectAsState()
    val pureBlackBackground by SettingsRepository.pureBlackBackground.collectAsState()
    val predictiveBackEnabled by SettingsRepository.predictiveBackEnabled.collectAsState()
    val uiScalePercent by SettingsRepository.uiScalePercent.collectAsState()
    val monetEnabled by SettingsRepository.monetEnabled.collectAsState()
    val seedColor by SettingsRepository.seedColor.collectAsState()
    val paletteStyle by SettingsRepository.paletteStyle.collectAsState()
    val taskConcurrency by SettingsRepository.taskConcurrency.collectAsState()
    val outputTreeUri by SettingsRepository.outputTreeUri.collectAsState()
    val liveUpdateEnabled by SettingsRepository.liveUpdateEnabled.collectAsState()
    val fontOption by SettingsRepository.fontOption.collectAsState()
    val customFontName by SettingsRepository.customFontName.collectAsState()
    val monoFontEnabled by SettingsRepository.monoFontEnabled.collectAsState()
    val monoFontCustom by SettingsRepository.monoFontCustom.collectAsState()
    val monoFontName by SettingsRepository.monoFontName.collectAsState()
    val homeBlocks by SettingsRepository.homeBlocks.collectAsState()

    val resumeTick = rememberOnResumeTick()
    val ignoringBattery = remember(resumeTick) { isIgnoringBatteryOptimizations(context) }
    val liveUpdateSupported = Build.VERSION.SDK_INT >= 36
    val canPostPromoted = remember(resumeTick, liveUpdateSupported) {
        liveUpdateSupported && NotificationManagerCompat.from(context).canPostPromotedNotifications()
    }

    var pickerRequest by remember { mutableStateOf<OptionPickerRequest?>(null) }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            SettingsRepository.setOutputTreeUri(uri.toString())
            Toast.makeText(context, "已启用自定义输出目录", Toast.LENGTH_SHORT).show()
        }
    }

    val uiTtfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val copied = copyCustomFontToInternal(context, uri, "ui_custom.ttf")
            if (copied != null) {
                SettingsRepository.setCustomFont(copied.first.absolutePath, copied.second)
                SettingsRepository.setFontOption(FontOption.CUSTOM)
                Toast.makeText(context, "自定义字体已应用", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "字体文件无效或无法解析，未更改", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val monoTtfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val copied = copyCustomFontToInternal(context, uri, "mono_custom.ttf")
            if (copied != null) {
                SettingsRepository.setMonoFont(copied.first.absolutePath, copied.second)
                SettingsRepository.setMonoFontCustom(true)
                SettingsRepository.setMonoFontEnabled(true)
                Toast.makeText(context, "自定义等宽字体已应用", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "字体文件无效或无法解析，未更改", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val launchFontPicker: () -> Unit = remember(uiTtfLauncher) { { uiTtfLauncher.launch(arrayOf("*/*")) } }
    val launchMonoFontPicker: () -> Unit = remember(monoTtfLauncher) { { monoTtfLauncher.launch(arrayOf("*/*")) } }

    val state = SettingsUiState(
        darkModeOverride = darkModeOverride,
        pureBlackBackground = pureBlackBackground,
        predictiveBackEnabled = predictiveBackEnabled,
        uiScalePercent = uiScalePercent,
        monetEnabled = monetEnabled,
        seedColor = seedColor,
        paletteStyle = paletteStyle,
        taskConcurrency = taskConcurrency,
        outputTreeUri = outputTreeUri,
        liveUpdateEnabled = liveUpdateEnabled,
        liveUpdateSupported = liveUpdateSupported,
        canPostPromoted = canPostPromoted,
        fontOption = fontOption,
        customFontName = customFontName,
        monoFontEnabled = monoFontEnabled,
        monoFontCustom = monoFontCustom,
        monoFontName = monoFontName,
        ignoringBatteryOptimizations = ignoringBattery,
        homeBlocks = homeBlocks
    )

    val actions = remember(
        context, taskConcurrency, paletteStyle, canPostPromoted, fontOption, monoFontCustom, pureBlackBackground,
        launchFontPicker, launchMonoFontPicker
    ) {
        SettingsActions(
            onDarkModeChange = { SettingsRepository.setDarkModeOverride(it) },
            onPureBlackChange = { SettingsRepository.setPureBlackBackground(it) },
            onPredictiveBackChange = { SettingsRepository.setPredictiveBackEnabled(it) },
            onUiScaleChange = { SettingsRepository.setUiScalePercent(it) },
            onMonetChange = { SettingsRepository.setMonetEnabled(it) },
            onSeedColorChange = { SettingsRepository.setSeedColor(it) },
            onPickPaletteStyle = {
                pickerRequest = OptionPickerRequest(
                    title = "色板风格",
                    options = PALETTE_STYLE_OPTIONS.map { it.second },
                    selectedIndex = PALETTE_STYLE_OPTIONS.indexOfFirst { it.first == paletteStyle }.coerceAtLeast(0),
                    onSelect = { idx -> PALETTE_STYLE_OPTIONS.getOrNull(idx)?.first?.let { SettingsRepository.setPaletteStyle(it) } }
                )
            },
            onPickConcurrency = {
                pickerRequest = OptionPickerRequest(
                    title = "最大并发任务数",
                    summary = "同时处理的转换任务数量",
                    options = listOf("1 个（省电稳妥）", "2 个（默认推荐）", "3 个", "4 个（均衡）", "5 个", "6 个", "7 个", "8 个（高性能设备）"),
                    selectedIndex = (taskConcurrency - 1).coerceIn(0, 7),
                    onSelect = { idx -> SettingsRepository.setTaskConcurrency(idx + 1) }
                )
            },
            onPickOutputDir = { treeLauncher.launch(null) },
            onResetOutputDir = {
                SettingsRepository.setOutputTreeUri(null)
                Toast.makeText(context, "已恢复默认保存位置", Toast.LENGTH_SHORT).show()
            },
            onLiveUpdateChange = { SettingsRepository.setLiveUpdateEnabled(it) },
            onOpenLiveUpdateSettings = {
                if (Build.VERSION.SDK_INT >= 36) {
                    val promotedIntent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                    try {
                        context.startActivity(promotedIntent)
                    } catch (e: ActivityNotFoundException) {
                        val fallback = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                        runCatching { context.startActivity(fallback) }
                            .onFailure { Toast.makeText(context, "未找到系统通知设置页", Toast.LENGTH_SHORT).show() }
                    } catch (e: Exception) {
                        Toast.makeText(context, "无法打开设置页：${e.message ?: ""}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onRequestIgnoreBattery = { requestIgnoreBatteryOptimizations(context) },
            onOpenAppBatterySettings = { openVendorBackgroundSettings(context) },
            onPickFontOption = {
                pickerRequest = OptionPickerRequest(
                    title = "主字体",
                    summary = "Google Sans Flex 为内置可变字体，支持连续字重轴",
                    options = listOf("Google Sans Flex（内置）", "系统默认", "自定义 TTF 字体"),
                    selectedIndex = when (fontOption) {
                        FontOption.GOOGLE_SANS_FLEX -> 0
                        FontOption.SYSTEM -> 1
                        FontOption.CUSTOM -> 2
                    },
                    onSelect = { idx ->
                        when (idx) {
                            0 -> SettingsRepository.setFontOption(FontOption.GOOGLE_SANS_FLEX)
                            1 -> SettingsRepository.setFontOption(FontOption.SYSTEM)
                            else -> launchFontPicker()
                        }
                    }
                )
            },
            onPickCustomFont = launchFontPicker,
            onMonoEnabledChange = { SettingsRepository.setMonoFontEnabled(it) },
            onPickMonoSource = {
                pickerRequest = OptionPickerRequest(
                    title = "等宽字体来源",
                    options = listOf("系统等宽字体（Monospace）", "自定义 TTF 字体"),
                    selectedIndex = if (monoFontCustom) 1 else 0,
                    onSelect = { idx ->
                        if (idx == 0) {
                            SettingsRepository.setMonoFontCustom(false)
                        } else {
                            launchMonoFontPicker()
                        }
                    }
                )
            },
            onPickMonoFont = launchMonoFontPicker,
            onMoveHomeBlock = { idx, delta -> SettingsRepository.moveHomeBlockAt(idx, delta) },
            onHideHomeBlock = { SettingsRepository.hideHomeBlock(it) },
            onRestoreHomeBlock = { SettingsRepository.restoreHomeBlock(it) },
            onResetHomeBlocks = { SettingsRepository.resetHomeBlocks() }
        )
    }

    PredictiveBackContainer(
        enabled = isActivePage && openSection != null,
        onBack = { openSection = null },
        state = settingsBackState,
        backgroundContent = {
            SettingsMaterial(
                state = state,
                actions = actions,
                section = null,
                onOpenSection = { openSection = it },
                onBack = { openSection = null },
                onOpenAgent = onOpenAgent
            )
        }
    ) {
        SettingsMaterial(
            state = state,
            actions = actions,
            section = openSection,
            onOpenSection = { openSection = it },
            onBack = { openSection = null },
            onOpenAgent = onOpenAgent,
            predictiveBackState = settingsBackState
        )
    }

    AppOptionSheet(request = pickerRequest, onDismiss = { pickerRequest = null })
}
