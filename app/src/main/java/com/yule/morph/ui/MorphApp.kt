package com.yule.morph.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.InputInspector
import com.yule.morph.ui.components.FirstRunBatteryPrompt
import com.yule.morph.ui.components.MorphBottomBar
import com.yule.morph.ui.components.MorphTab
import com.yule.morph.ui.components.LocalBottomOverlayPadding
import com.yule.morph.ui.components.rememberBlurBackdrop
import com.yule.morph.ui.navigation.Route
import com.yule.morph.ui.screens.ConvertSetupScreen
import com.yule.morph.ui.screens.HomeScreen
import com.yule.morph.ui.screens.SettingsScreen
import com.yule.morph.ui.screens.TasksScreen
import com.yule.morph.ui.theme.LocalBackgroundBlurEnabled
import com.yule.morph.ui.theme.MorphTheme
import com.yule.morph.ui.theme.appBackgroundColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.utils.springAnimateToPage

@Composable
fun MorphApp() {
    val context = LocalContext.current
    val uiMode by SettingsRepository.uiMode.collectAsState()
    val darkModeOverride by SettingsRepository.darkModeOverride.collectAsState()
    val materialMonetEnabled by SettingsRepository.materialMonetEnabled.collectAsState()
    val materialSeedColor by SettingsRepository.materialSeedColor.collectAsState()
    val miuixMonetEnabled by SettingsRepository.miuixMonetEnabled.collectAsState()
    val miuixKeyColor by SettingsRepository.miuixKeyColor.collectAsState()
    val paletteStyle by SettingsRepository.paletteStyle.collectAsState()
    val backgroundBlurEnabled by SettingsRepository.backgroundBlurEnabled.collectAsState()
    val squircleEnabled by SettingsRepository.squircleEnabled.collectAsState()
    val fontOption by SettingsRepository.fontOption.collectAsState()
    val customFontPath by SettingsRepository.customFontPath.collectAsState()
    val monoFontEnabled by SettingsRepository.monoFontEnabled.collectAsState()
    val monoFontCustom by SettingsRepository.monoFontCustom.collectAsState()
    val monoFontCustomPath by SettingsRepository.monoFontPath.collectAsState()
    val sharedPayload by SharedInputBus.payload.collectAsState()

    val runtimeShaderSupported = isRuntimeShaderSupported()
    val effectiveBlurEnabled = backgroundBlurEnabled && runtimeShaderSupported

    CompositionLocalProvider(
        LocalUiMode provides uiMode,
        LocalBackgroundBlurEnabled provides effectiveBlurEnabled,
        LocalSquircleEnabled provides squircleEnabled
    ) {
        MorphTheme(
            uiMode = uiMode,
            darkModeOverride = darkModeOverride,
            materialMonetEnabled = materialMonetEnabled,
            materialSeedColor = materialSeedColor,
            miuixMonetEnabled = miuixMonetEnabled,
            miuixKeyColor = miuixKeyColor,
            paletteStyle = paletteStyle,
            fontOption = fontOption,
            customFontPath = customFontPath,
            monoFontEnabled = monoFontEnabled,
            monoFontCustom = monoFontCustom,
            monoFontCustomPath = monoFontCustomPath
        ) {
            val rootBackStack = rememberNavBackStack<Route>(Route.Main)
            var selectedMainTabIndex by rememberSaveable { mutableIntStateOf(0) }
            val mainHandler = remember { Handler(Looper.getMainLooper()) }
            val showMessage: (String) -> Unit = remember(context) {
                { msg -> mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() } }
            }

            val popToMainAndSelectTab: (MorphTab) -> Unit = { tab ->
                while (rootBackStack.size > 1) {
                    rootBackStack.removeAt(rootBackStack.lastIndex)
                }
                selectedMainTabIndex = tab.ordinal
            }

            val tasksTabRequests by TabNavigationBus.tasksTabRequests.collectAsState()
            LaunchedEffect(tasksTabRequests) {
                if (tasksTabRequests > 0) popToMainAndSelectTab(MorphTab.TASKS)
            }

            LaunchedEffect(sharedPayload?.id) {
                val payload = sharedPayload ?: return@LaunchedEffect
                val inputs = withContext(Dispatchers.IO) { payload.uris.map { FileActions.fromUri(context, it) } }
                SharedInputBus.clear(payload.id)
                if (inputs.isEmpty()) return@LaunchedEffect
                showMessage("正在识别分享文件格式…")
                val sources = inputs.map { InputInspector.inspectCached(context, it).format }
                val best = TargetCatalog.recommendedTargets(sources).firstOrNull()
                    ?: TargetCatalog.all.first { it.id == "audio_mp3" }
                selectedMainTabIndex = MorphTab.CONVERT.ordinal
                while (rootBackStack.size > 1) rootBackStack.removeAt(rootBackStack.lastIndex)
                rootBackStack.add(Route.ConvertSetup(best.id, inputs))
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(appBackgroundColor())
            ) {
                NavDisplay(
                    backStack = rootBackStack,
                    modifier = Modifier.fillMaxSize(),
                    onBack = {
                        if (rootBackStack.size > 1) rootBackStack.removeAt(rootBackStack.lastIndex)
                    },
                    transition = NavTransitions.MiuixDefault,
                    effects = NavDisplayEffects(
                        cornerClipRadius = rememberNavSystemCornerRadius(),
                        blockInputDuringTransition = true
                    )
                ) {
                    entry<Route.Main> {
                        MainTabsScaffold(
                            selectedTabIndex = selectedMainTabIndex,
                            onSelectedTabChange = { selectedMainTabIndex = it },
                            onNavigateToConvert = { presetId, inputs ->
                                rootBackStack.add(Route.ConvertSetup(presetId, inputs))
                            },
                            onShowMessage = showMessage
                        )
                    }
                    entry<Route.ConvertSetup> { route ->
                        ConvertSetupScreen(
                            targetPresetId = route.targetPresetId,
                            initialInputs = route.inputs,
                            onBack = { if (rootBackStack.size > 1) rootBackStack.removeAt(rootBackStack.lastIndex) },
                            onStarted = {
                                popToMainAndSelectTab(MorphTab.TASKS)
                                showMessage("已加入转换队列，正在后台处理")
                            },
                            onShowMessage = showMessage
                        )
                    }
                }
                FirstRunBatteryPrompt()
            }
        }
    }
}

@Composable
private fun MainTabsScaffold(
    selectedTabIndex: Int,
    onSelectedTabChange: (Int) -> Unit,
    onNavigateToConvert: (String, List<InputFileInfo>) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val initialTab = MorphTab.entries.getOrNull(selectedTabIndex) ?: MorphTab.CONVERT
    val pagerState = rememberPagerState(
        initialPage = initialTab.ordinal,
        pageCount = { MorphTab.entries.size }
    )
    val visitedTabs = remember { mutableStateListOf(initialTab) }
    val coroutineScope = rememberCoroutineScope()
    var pagerJob by remember { mutableStateOf<Job?>(null) }
    val isMiuix = LocalUiMode.current == UiMode.Miuix
    val backgroundBlurEnabled = LocalBackgroundBlurEnabled.current && isMiuix
    val hostBackdrop = rememberBlurBackdrop(backgroundBlurEnabled)
    val density = LocalDensity.current
    val navBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

    val selectTab: (MorphTab) -> Unit = { tab ->
        if (tab !in visitedTabs) visitedTabs.add(tab)
        onSelectedTabChange(tab.ordinal)
        pagerJob?.cancel()
        pagerJob = coroutineScope.launch {
            pagerState.springAnimateToPage(tab.ordinal)
        }
    }

    LaunchedEffect(selectedTabIndex) {
        val target = MorphTab.entries.getOrNull(selectedTabIndex) ?: return@LaunchedEffect
        if (target !in visitedTabs) visitedTabs.add(target)
        if (pagerState.currentPage != target.ordinal) {
            pagerJob?.cancel()
            pagerJob = coroutineScope.launch { pagerState.springAnimateToPage(target.ordinal) }
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        val current = MorphTab.entries.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
        if (current !in visitedTabs) visitedTabs.add(current)
        if (pagerState.currentPage != selectedTabIndex && !pagerState.isScrollInProgress) {
            onSelectedTabChange(current.ordinal)
        }
    }

    if (isMiuix) {
        // Full-bleed content recorded into one backdrop; floating glass bar samples it from above.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(appBackgroundColor())
                .imePadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (hostBackdrop != null) Modifier.layerBackdrop(hostBackdrop) else Modifier)
            ) {
                CompositionLocalProvider(LocalBottomOverlayPadding provides (navBottomDp + 72.dp)) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 1,
                        verticalAlignment = Alignment.Top
                    ) { page ->
                        val tab = MorphTab.entries[page]
                        if (tab !in visitedTabs) return@HorizontalPager
                        when (tab) {
                            MorphTab.CONVERT -> HomeScreen(
                                onNavigateToConvert = onNavigateToConvert,
                                onShowMessage = onShowMessage
                            )
                            MorphTab.TASKS -> TasksScreen()
                            MorphTab.SETTINGS -> SettingsScreen()
                        }
                    }
                }
            }
            MorphBottomBar(
                selectedTab = MorphTab.entries.getOrElse(selectedTabIndex) { MorphTab.CONVERT },
                onSelectTab = { tab -> selectTab(tab) },
                backdrop = hostBackdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp)
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(appBackgroundColor())
                .imePadding()
        ) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                    verticalAlignment = Alignment.Top
                ) { page ->
                    val tab = MorphTab.entries[page]
                    if (tab !in visitedTabs) return@HorizontalPager
                    when (tab) {
                        MorphTab.CONVERT -> HomeScreen(
                            onNavigateToConvert = onNavigateToConvert,
                            onShowMessage = onShowMessage
                        )
                        MorphTab.TASKS -> TasksScreen()
                        MorphTab.SETTINGS -> SettingsScreen()
                    }
                }
            }
            MorphBottomBar(
                selectedTab = MorphTab.entries.getOrElse(selectedTabIndex) { MorphTab.CONVERT },
                onSelectTab = { tab -> selectTab(tab) },
                backdrop = null
            )
        }
    }
}
