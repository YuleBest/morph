package com.yule.morph.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.ConvertFile
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector

enum class MorphTab(
    val label: String,
    val symbol: VariableSymbol,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CONVERT(
        "转换",
        MiuixIcons.Symbol.ConvertFile,
        Icons.Rounded.Transform,
        Icons.Outlined.Transform
    ),
    TASKS(
        "任务",
        MiuixIcons.Symbol.Tasks,
        Icons.Rounded.TaskAlt,
        Icons.Outlined.TaskAlt
    ),
    SETTINGS(
        "设置",
        MiuixIcons.Symbol.AppSettings,
        Icons.Rounded.Settings,
        Icons.Outlined.Settings
    )
}

@Composable
fun MorphBottomBar(
    selectedTab: MorphTab,
    onSelectTab: (MorphTab) -> Unit,
    backdrop: Backdrop? = null
) {
    if (LocalUiMode.current == UiMode.Material) {
        ShortNavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            windowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(
                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            )
        ) {
            MorphTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                ShortNavigationBarItem(
                    selected = selected,
                    onClick = { if (!selected) onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label
                        )
                    },
                    label = {
                        Text(text = tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                )
            }
        }
    } else {
        val items = remember {
            MorphTab.entries.map { tab ->
                GlassNavigationItem(
                    icon = tab.symbol.toImageVector(weight = SymbolWeights.Demibold),
                    label = tab.label,
                    contentDescription = tab.label
                )
            }
        }
        GlassNavigationBar(
            items = items,
            selectedIndex = selectedTab.ordinal,
            onSelect = { index ->
                MorphTab.entries.getOrNull(index)?.let(onSelectTab)
            },
            backdrop = backdrop,
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        )
    }
}
