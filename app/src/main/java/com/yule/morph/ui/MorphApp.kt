package com.yule.morph.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.FileActions
import com.yule.morph.ui.components.MorphBottomBar
import com.yule.morph.ui.components.MorphTab
import com.yule.morph.ui.components.rememberBlurBackdrop
import com.yule.morph.ui.navigation.Route
import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.InputFileInfo
import com.yule.morph.ui.screens.AudioConfigScreen
import com.yule.morph.ui.screens.HomeScreen
import com.yule.morph.ui.screens.ImageConfigScreen
import com.yule.morph.ui.screens.SettingsScreen
import com.yule.morph.ui.screens.TasksScreen
import com.yule.morph.ui.theme.LocalBackgroundBlurEnabled
import com.yule.morph.ui.theme.MorphTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.springAnimateToPage

@Composable
fun MorphApp() {
    val context = LocalContext.current
    val darkModeOverride by SettingsRepository.darkModeOverride.collectAsState()
    val monetEnabled by SettingsRepository.monetEnabled.collectAsState()
    val paletteStyle by SettingsRepository.paletteStyle.collectAsState()
    val colorSpec by SettingsRepository.colorSpec.collectAsState()
    val backgroundBlurEnabled by SettingsRepository.backgroundBlurEnabled.collectAsState()
    val ambientBackgroundEnabled by SettingsRepository.ambientBackgroundEnabled.collectAsState()
    val squircleEnabled by SettingsRepository.squircleEnabled.collectAsState()
    val sharedPayload by SharedInputBus.payload.collectAsState()

    val runtimeShaderSupported = isRuntimeShaderSupported()
    val effectiveBlurEnabled = backgroundBlurEnabled && runtimeShaderSupported

    CompositionLocalProvider(
        LocalBackgroundBlurEnabled provides effectiveBlurEnabled,
        LocalSquircleEnabled provides squircleEnabled
    ) {
        MorphTheme(
            darkModeOverride = darkModeOverride,
            monetEnabled = monetEnabled,
            paletteStyle = paletteStyle,
            colorSpec = colorSpec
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

            // Handle files shared from other apps via ACTION_SEND / ACTION_SEND_MULTIPLE.
            LaunchedEffect(sharedPayload?.id) {
                val payload = sharedPayload ?: return@LaunchedEffect
                val inputs = withContext(Dispatchers.IO) { payload.uris.map { FileActions.fromUri(context, it) } }
                SharedInputBus.clear(payload.id)
                if (inputs.isEmpty()) return@LaunchedEffect
                val isAudio = payload.mimeType?.startsWith("audio") == true ||
                    inputs.first().mimeType?.startsWith("audio") == true
                selectedMainTabIndex = MorphTab.CONVERT.ordinal
                while (rootBackStack.size > 1) rootBackStack.removeAt(rootBackStack.lastIndex)
                if (isAudio) {
                    rootBackStack.add(Route.AudioConfig(inputs))
                } else {
                    rootBackStack.add(Route.ImageConfig(ConversionMode.IMAGE, inputs, null))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiuixTheme.colorScheme.surface)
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
                            ambientBackgroundEnabled = ambientBackgroundEnabled,
                            onNavigateToAudio = { inputs -> rootBackStack.add(Route.AudioConfig(inputs)) },
                            onNavigateToImage = { mode, inputs, format ->
                                rootBackStack.add(Route.ImageConfig(mode, inputs, format))
                            }
                        )
                    }
                    entry<Route.AudioConfig> { route ->
                        AudioConfigScreen(
                            initialInputs = route.inputs,
                            ambientBackground = ambientBackgroundEnabled,
                            onBack = { if (rootBackStack.size > 1) rootBackStack.removeAt(rootBackStack.lastIndex) },
                            onStarted = {
                                popToMainAndSelectTab(MorphTab.TASKS)
                                showMessage("已加入转换队列，正在后台处理")
                            },
                            onShowMessage = showMessage
                        )
                    }
                    entry<Route.ImageConfig> { route ->
                        ImageConfigScreen(
                            initialMode = route.mode,
                            initialFormat = route.initialFormat,
                            initialInputs = route.inputs,
                            ambientBackground = ambientBackgroundEnabled,
                            onBack = { if (rootBackStack.size > 1) rootBackStack.removeAt(rootBackStack.lastIndex) },
                            onStarted = {
                                popToMainAndSelectTab(MorphTab.TASKS)
                                showMessage("已加入转换队列，正在后台处理")
                            },
                            onShowMessage = showMessage
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainTabsScaffold(
    selectedTabIndex: Int,
    onSelectedTabChange: (Int) -> Unit,
    ambientBackgroundEnabled: Boolean,
    onNavigateToAudio: (List<InputFileInfo>) -> Unit,
    onNavigateToImage: (ConversionMode, List<InputFileInfo>, ImageOutputFormat?) -> Unit
) {
    val initialTab = MorphTab.entries.getOrNull(selectedTabIndex) ?: MorphTab.CONVERT
    val pagerState = rememberPagerState(
        initialPage = initialTab.ordinal,
        pageCount = { MorphTab.entries.size }
    )
    val visitedTabs = remember { mutableStateListOf(initialTab) }
    val coroutineScope = rememberCoroutineScope()
    var pagerJob by remember { mutableStateOf<Job?>(null) }
    val backgroundBlurEnabled = LocalBackgroundBlurEnabled.current
    val hostBackdrop = rememberBlurBackdrop(backgroundBlurEnabled)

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

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            MorphBottomBar(
                selectedTab = MorphTab.entries.getOrElse(selectedTabIndex) { MorphTab.CONVERT },
                onSelectTab = { tab -> selectTab(tab) },
                backdrop = hostBackdrop
            )
        }
    ) { outerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hostBackdrop != null) Modifier.layerBackdrop(hostBackdrop) else Modifier)
        ) {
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
                        outerPadding = outerPadding,
                        ambientBackground = ambientBackgroundEnabled,
                        onNavigateToAudio = onNavigateToAudio,
                        onNavigateToImage = onNavigateToImage
                    )
                    MorphTab.TASKS -> TasksScreen(
                        outerPadding = outerPadding,
                        ambientBackground = ambientBackgroundEnabled
                    )
                    MorphTab.SETTINGS -> SettingsScreen(
                        outerPadding = outerPadding,
                        ambientBackground = ambientBackgroundEnabled,
                        onAmbientBackgroundChange = { SettingsRepository.setAmbientBackgroundEnabled(it) }
                    )
                }
            }
        }
    }
}
