package com.yule.morph.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
import com.yule.morph.ui.components.MorphBottomBar
import com.yule.morph.ui.components.MorphTab
import com.yule.morph.ui.components.rememberBlurBackdrop
import com.yule.morph.ui.screens.HomeScreen
import com.yule.morph.ui.screens.SettingsScreen
import com.yule.morph.ui.screens.TasksScreen
import com.yule.morph.ui.theme.LocalBackgroundBlurEnabled
import com.yule.morph.ui.theme.MorphTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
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
            val hostBackdrop = rememberBlurBackdrop(effectiveBlurEnabled)
            var selectedTab by rememberSaveable { mutableStateOf(MorphTab.CONVERT) }
            val visitedTabs = remember { mutableStateListOf(MorphTab.CONVERT) }
            val pagerState = rememberPagerState(
                initialPage = selectedTab.ordinal,
                pageCount = { MorphTab.entries.size }
            )
            val coroutineScope = rememberCoroutineScope()
            var pagerJob by remember { mutableStateOf<Job?>(null) }
            val mainHandler = remember { Handler(Looper.getMainLooper()) }
            val showMessage: (String) -> Unit = remember(context) {
                { msg ->
                    mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                }
            }
            val selectTab: (MorphTab) -> Unit = { tab ->
                if (tab !in visitedTabs) visitedTabs.add(tab)
                selectedTab = tab
                pagerJob?.cancel()
                pagerJob = coroutineScope.launch {
                    pagerState.springAnimateToPage(tab.ordinal)
                }
            }

            LaunchedEffect(pagerState.currentPage) {
                val pageTab = MorphTab.entries.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
                if (selectedTab != pageTab) selectedTab = pageTab
                if (pageTab !in visitedTabs) visitedTabs.add(pageTab)
            }

            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    MorphBottomBar(
                        selectedTab = selectedTab,
                        onSelectTab = { tab ->
                            if (pagerState.currentPage != tab.ordinal) selectTab(tab)
                        },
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
                                onShowMessage = showMessage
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
    }
}
