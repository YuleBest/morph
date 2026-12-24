package com.yule.morph.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.theme.AmbientBackground
import com.yule.morph.ui.theme.LocalBackgroundBlurEnabled
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.utils.overScrollVertical

/**
 * HyperOS 4 glass page layout following the official Miuix example:
 * - Recording box wraps only ambient background + list content, never bars or popups.
 * - GlassTopAppBar samples that recorded layer from its own Scaffold slot.
 */
@Composable
fun MorphPageScaffold(
    title: String,
    outerPadding: PaddingValues,
    ambientBackground: Boolean,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit
) {
    val backgroundBlurEnabled = LocalBackgroundBlurEnabled.current
    val backdrop = rememberBlurBackdrop(backgroundBlurEnabled)
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            GlassTopAppBar(
                title = title,
                subtitle = subtitle,
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
                progressiveBlur = backdrop != null,
                navigationIcon = navigationIcon,
                actions = actions
            )
        }
    ) { innerPadding ->
        val contentPadding = rememberMergedPagePadding(innerPadding, outerPadding)
        CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
            ) {
                AmbientBackground(
                    modifier = Modifier.fillMaxSize(),
                    enabled = ambientBackground
                ) {}
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(
                            onOffsetChanged = { offset ->
                                scrollBehavior.state.overscrollOffset = offset
                            }
                        )
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    overscrollEffect = null,
                    contentPadding = contentPadding,
                    content = content
                )
            }
        }
    }
}

@Composable
private fun rememberMergedPagePadding(
    innerPadding: PaddingValues,
    outerPadding: PaddingValues
): PaddingValues = remember(innerPadding, outerPadding) {
    object : PaddingValues {
        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
            maxOf(innerPadding.calculateLeftPadding(layoutDirection), outerPadding.calculateLeftPadding(layoutDirection))

        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
            maxOf(innerPadding.calculateRightPadding(layoutDirection), outerPadding.calculateRightPadding(layoutDirection))

        override fun calculateTopPadding(): Dp =
            maxOf(innerPadding.calculateTopPadding(), outerPadding.calculateTopPadding())

        override fun calculateBottomPadding(): Dp =
            maxOf(innerPadding.calculateBottomPadding(), outerPadding.calculateBottomPadding()) + 16.dp
    }
}
