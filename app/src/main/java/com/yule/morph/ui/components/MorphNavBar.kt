package com.yule.morph.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    val symbol: VariableSymbol
) {
    CONVERT("转换", MiuixIcons.Symbol.ConvertFile),
    TASKS("任务", MiuixIcons.Symbol.Tasks),
    SETTINGS("设置", MiuixIcons.Symbol.AppSettings)
}

@Composable
fun MorphBottomBar(
    selectedTab: MorphTab,
    onSelectTab: (MorphTab) -> Unit,
    backdrop: Backdrop? = null
) {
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
        modifier = Modifier.padding(horizontal = 24.dp)
    )
}
