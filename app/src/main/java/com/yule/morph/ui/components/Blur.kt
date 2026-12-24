package com.yule.morph.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalPageBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Returns a [LayerBackdrop] only when runtime AGSL blur is supported and enabled by the user.
 * Callers must attach `layerBackdrop` to content that excludes every surface sampling this backdrop.
 */
@Composable
fun rememberBlurBackdrop(enabled: Boolean = true): LayerBackdrop? {
    if (!enabled || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
}
