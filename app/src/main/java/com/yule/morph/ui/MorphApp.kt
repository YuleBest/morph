package com.yule.morph.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.FileActions
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.InputInspector
import com.yule.morph.ui.components.MorphBottomBar
import com.yule.morph.ui.components.PredictiveBackContainer
import com.yule.morph.ui.components.rememberPredictiveBackState
import com.yule.morph.ui.components.MorphTab
import com.yule.morph.ui.components.FirstRunBatteryPrompt
import com.yule.morph.ui.navigation.Route
import com.yule.morph.ui.navigation.routeSaver
import com.yule.morph.ui.screens.ConvertSetupScreen
import com.yule.morph.ui.screens.HomeScreen
import com.yule.morph.ui.screens.AgentChatScreen
import com.yule.morph.ui.screens.SETTINGS_SECTION_AI
import com.yule.morph.ui.screens.SettingsScreen
import com.yule.morph.ui.screens.TasksScreen
import com.yule.morph.ui.screens.UnitsScreen
import com.yule.morph.ui.theme.MorphTheme
import com.yule.morph.ui.theme.appBackgroundColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MorphApp() {
    val context = LocalContext.current
    val darkModeOverride by SettingsRepository.darkModeOverride.collectAsState()
    val monetEnabled by SettingsRepository.monetEnabled.collectAsState()
    val seedColor by SettingsRepository.seedColor.collectAsState()
    val paletteStyle by SettingsRepository.paletteStyle.collectAsState()
    val fontOption by SettingsRepository.fontOption.collectAsState()
    val customFontPath by SettingsRepository.customFontPath.collectAsState()
    val monoFontEnabled by SettingsRepository.monoFontEnabled.collectAsState()
    val monoFontCustom by SettingsRepository.monoFontCustom.collectAsState()
    val monoFontCustomPath by SettingsRepository.monoFontPath.collectAsState()
    val sharedPayload by SharedInputBus.payload.collectAsState()

    MorphTheme(
        darkModeOverride = darkModeOverride,
        monetEnabled = monetEnabled,
        seedColor = seedColor,
        paletteStyle = paletteStyle,
        fontOption = fontOption,
        customFontPath = customFontPath,
        monoFontEnabled = monoFontEnabled,
        monoFontCustom = monoFontCustom,
        monoFontCustomPath = monoFontCustomPath
    ) {
        var currentRoute by rememberSaveable(stateSaver = routeSaver) {
            mutableStateOf<Route>(Route.Main)
        }
        var selectedMainTabIndex by rememberSaveable { mutableIntStateOf(0) }
        val mainHandler = remember { Handler(Looper.getMainLooper()) }
        val showMessage: (String) -> Unit = remember(context) {
            { msg -> mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() } }
        }

        var pendingSettingsSection by remember { mutableStateOf<String?>(null) }
        val routeBackState = rememberPredictiveBackState()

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
            currentRoute = Route.ConvertSetup(best.id, inputs)
        }

        val tasksTabRequests by TabNavigationBus.tasksTabRequests.collectAsState()
        LaunchedEffect(tasksTabRequests) {
            if (tasksTabRequests > 0) {
                currentRoute = Route.Main
                selectedMainTabIndex = MorphTab.TASKS.ordinal
            }
        }

        val renderMainTabs: @Composable () -> Unit = {
            MainTabsScaffold(
                selectedTabIndex = selectedMainTabIndex,
                onSelectedTabChange = { selectedMainTabIndex = it },
                onNavigateToConvert = { presetId, inputs ->
                    currentRoute = Route.ConvertSetup(presetId, inputs)
                },
                onShowMessage = showMessage,
                onOpenAgent = { currentRoute = Route.AgentChat },
                settingsSectionRequest = pendingSettingsSection,
                onSettingsSectionConsumed = { pendingSettingsSection = null }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(appBackgroundColor())
        ) {
            PredictiveBackContainer(
                enabled = currentRoute !is Route.Main,
                onBack = { currentRoute = Route.Main },
                state = routeBackState,
                backgroundContent = renderMainTabs,
                modifier = Modifier.fillMaxSize()
            ) {
                AnimatedContent(
                    targetState = currentRoute,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (routeBackState.consumeSuppressNextTransition()) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val forward = initialState is Route.Main && targetState !is Route.Main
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
                    label = "routeSlideTransition"
                ) { route ->
                    when (route) {
                        is Route.Main -> renderMainTabs()
                        is Route.AgentChat -> AgentChatScreen(
                            onBack = { currentRoute = Route.Main },
                            onOpenAiSettings = {
                                currentRoute = Route.Main
                                selectedMainTabIndex = MorphTab.SETTINGS.ordinal
                                pendingSettingsSection = SETTINGS_SECTION_AI
                            },
                            onOpenTasks = {
                                currentRoute = Route.Main
                                selectedMainTabIndex = MorphTab.TASKS.ordinal
                            }
                        )
                        is Route.ConvertSetup -> ConvertSetupScreen(
                            targetPresetId = route.targetPresetId,
                            initialInputs = route.inputs,
                            onBack = { currentRoute = Route.Main },
                            onStarted = {
                                currentRoute = Route.Main
                                selectedMainTabIndex = MorphTab.TASKS.ordinal
                                showMessage("已加入转换队列，正在后台处理")
                            },
                            onShowMessage = showMessage
                        )
                    }
                }
            }
            FirstRunBatteryPrompt()
        }
    }
}

@Composable
private fun MainTabsScaffold(
    selectedTabIndex: Int,
    onSelectedTabChange: (Int) -> Unit,
    onNavigateToConvert: (String, List<InputFileInfo>) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenAgent: () -> Unit,
    settingsSectionRequest: String?,
    onSettingsSectionConsumed: () -> Unit
) {
    val initialTab = MorphTab.entries.getOrNull(selectedTabIndex) ?: MorphTab.CONVERT
    val pagerState = rememberPagerState(
        initialPage = initialTab.ordinal,
        pageCount = { MorphTab.entries.size }
    )
    val visitedTabs = remember { mutableStateListOf(initialTab) }
    val coroutineScope = rememberCoroutineScope()
    var pagerJob by remember { mutableStateOf<Job?>(null) }

    val selectTab: (MorphTab) -> Unit = { tab ->
        if (tab !in visitedTabs) visitedTabs.add(tab)
        onSelectedTabChange(tab.ordinal)
        pagerJob?.cancel()
        pagerJob = coroutineScope.launch {
            pagerState.animateScrollToPage(tab.ordinal)
        }
    }

    LaunchedEffect(selectedTabIndex) {
        val target = MorphTab.entries.getOrNull(selectedTabIndex) ?: return@LaunchedEffect
        if (target !in visitedTabs) visitedTabs.add(target)
        if (pagerState.currentPage != target.ordinal) {
            pagerJob?.cancel()
            pagerJob = coroutineScope.launch { pagerState.animateScrollToPage(target.ordinal) }
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        val current = MorphTab.entries.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
        if (current !in visitedTabs) visitedTabs.add(current)
        if (pagerState.currentPage != selectedTabIndex && !pagerState.isScrollInProgress) {
            onSelectedTabChange(current.ordinal)
        }
    }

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
                        onShowMessage = onShowMessage,
                        onOpenAgent = onOpenAgent
                    )
                    MorphTab.UNIT -> UnitsScreen(isActivePage = pagerState.currentPage == page)
                    MorphTab.TASKS -> TasksScreen()
                    MorphTab.SETTINGS -> SettingsScreen(
                        isActivePage = pagerState.currentPage == page,
                        requestedSection = settingsSectionRequest,
                        onRequestedSectionConsumed = onSettingsSectionConsumed,
                        onOpenAgent = onOpenAgent
                    )
                }
            }
        }
        MorphBottomBar(
            selectedTab = MorphTab.entries.getOrElse(selectedTabIndex) { MorphTab.CONVERT },
            onSelectTab = { tab -> selectTab(tab) }
        )
    }
}
