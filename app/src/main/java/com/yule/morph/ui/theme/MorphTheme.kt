package com.yule.morph.ui.theme

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

val LocalMorphDark = staticCompositionLocalOf { false }
val LocalBackgroundBlurEnabled = staticCompositionLocalOf { true }

object MorphColors {
    val AccentAudioLight = Color(0xFF6A4CFF)
    val AccentAudioDark = Color(0xFFA995FF)
    val AccentImageLight = Color(0xFF008F95)
    val AccentImageDark = Color(0xFF5CE1E6)
    val SuccessLight = Color(0xFF15803D)
    val SuccessDark = Color(0xFF4ADE80)
    val WarningLight = Color(0xFFB45309)
    val WarningDark = Color(0xFFFBBF24)
    val ErrorLight = Color(0xFFB91C1C)
    val ErrorDark = Color(0xFFF87171)
}

@Composable
fun MorphTheme(
    darkModeOverride: Int = -1,
    monetEnabled: Boolean = true,
    paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (darkModeOverride) {
        0 -> false
        1 -> true
        else -> systemDark
    }
    val colorSchemeMode = if (monetEnabled) {
        when (darkModeOverride) {
            0 -> ColorSchemeMode.MonetLight
            1 -> ColorSchemeMode.MonetDark
            else -> ColorSchemeMode.MonetSystem
        }
    } else {
        when (darkModeOverride) {
            0 -> ColorSchemeMode.Light
            1 -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.System
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val controller = remember(isDark, colorSchemeMode, paletteStyle, colorSpec) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            colorSpec = colorSpec,
            paletteStyle = paletteStyle,
            isDark = isDark
        )
    }

    MiuixTheme(controller = controller) {
        CompositionLocalProvider(LocalMorphDark provides isDark) {
            content()
        }
    }
}

/**
 * Soft ambient canvas behind glass surfaces so refraction and blur have visible color to sample.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val surface = MiuixTheme.colorScheme.surface
    val isDark = LocalMorphDark.current
    val brush = remember(isDark, enabled, surface) {
        if (!enabled) {
            Brush.linearGradient(listOf(surface, surface))
        } else if (isDark) {
            Brush.linearGradient(
                listOf(
                    Color(0xFF1C2242),
                    Color(0xFF142D36),
                    Color(0xFF2B1F3D),
                    surface
                )
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color(0xFFE6EAFF),
                    Color(0xFFE2F6FA),
                    Color(0xFFF9E8F3),
                    surface
                )
            )
        }
    }
    Box(modifier = modifier.background(brush)) {
        content()
    }
}
