package com.yule.morph.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.yule.morph.ui.theme.LocalBackgroundBlurEnabled
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

@Composable
fun MorphDropdown(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null
) {
    val backdrop = LocalPageBackdrop.current
    val blurEnabled = LocalBackgroundBlurEnabled.current
    if (backdrop != null && blurEnabled) {
        GlassDropdownPreference(
            title = title,
            summary = summary,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            backdrop = backdrop,
            modifier = modifier
        )
    } else {
        OverlayDropdownPreference(
            title = title,
            summary = summary,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier
        )
    }
}
