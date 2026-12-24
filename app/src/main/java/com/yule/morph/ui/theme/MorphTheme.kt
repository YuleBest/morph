package com.yule.morph.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import com.yule.morph.ui.FontOption
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

val LocalMorphDark = staticCompositionLocalOf { false }
val LocalBackgroundBlurEnabled = staticCompositionLocalOf { true }

private val MorphM3Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun appBackgroundColor(): Color =
    if (LocalUiMode.current == UiMode.Material) {
        androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.surface
    }

@Composable
fun MorphTheme(
    uiMode: UiMode = UiMode.Material,
    darkModeOverride: Int = -1,
    materialMonetEnabled: Boolean = true,
    materialSeedColor: Int = 0xFF6750A4.toInt(),
    miuixMonetEnabled: Boolean = false,
    miuixKeyColor: Int = 0xFF3482FF.toInt(),
    paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    fontOption: FontOption = FontOption.GOOGLE_SANS_FLEX,
    customFontPath: String = "",
    monoFontEnabled: Boolean = false,
    monoFontCustom: Boolean = false,
    monoFontCustomPath: String = "",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (darkModeOverride) {
        0 -> false
        1 -> true
        else -> systemDark
    }

    val uiFontFamily = rememberAppUiFontFamily(fontOption, customFontPath)
    val monoFontFamily = rememberAppMonoFontFamily(monoFontEnabled, monoFontCustom, monoFontCustomPath)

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

    when (uiMode) {
        UiMode.Material -> {
            val m3Scheme = rememberMaterialColorScheme(
                monetEnabled = materialMonetEnabled,
                seedColor = materialSeedColor,
                isDark = isDark,
                paletteStyle = paletteStyle
            )
            MaterialExpressiveTheme(
                colorScheme = m3Scheme.animateColorsAsState(),
                motionScheme = MotionScheme.expressive(),
                typography = typographyWithFont(MorphM3Typography, uiFontFamily)
            ) {
                CompositionLocalProvider(
                    LocalUiMode provides UiMode.Material,
                    LocalMorphDark provides isDark,
                    LocalMonoFontFamily provides monoFontFamily
                ) {
                    content()
                }
            }
        }

        UiMode.Miuix -> {
            val colorSchemeMode = when {
                !miuixMonetEnabled && darkModeOverride == 0 -> ColorSchemeMode.Light
                !miuixMonetEnabled && darkModeOverride == 1 -> ColorSchemeMode.Dark
                !miuixMonetEnabled -> ColorSchemeMode.System
                darkModeOverride == 0 -> ColorSchemeMode.MonetLight
                darkModeOverride == 1 -> ColorSchemeMode.MonetDark
                else -> ColorSchemeMode.MonetSystem
            }
            val controller = remember(
                colorSchemeMode, miuixMonetEnabled, miuixKeyColor, paletteStyle, isDark
            ) {
                ThemeController(
                    colorSchemeMode = colorSchemeMode,
                    keyColor = if (miuixMonetEnabled) null else Color(miuixKeyColor),
                    colorSpec = ThemeColorSpec.Spec2021,
                    paletteStyle = paletteStyle,
                    isDark = isDark
                )
            }
            val baseMiuixTextStyles = MiuixTheme.textStyles
            MiuixTheme(
                controller = controller,
                textStyles = miuixTextStylesWithFont(baseMiuixTextStyles, uiFontFamily)
            ) {
                CompositionLocalProvider(
                    LocalUiMode provides UiMode.Miuix,
                    LocalMorphDark provides isDark,
                    LocalMonoFontFamily provides monoFontFamily
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun rememberMaterialColorScheme(
    monetEnabled: Boolean,
    seedColor: Int,
    isDark: Boolean,
    paletteStyle: ThemePaletteStyle
): ColorScheme {
    val context = LocalContext.current
    val effectiveStyle = when (paletteStyle) {
        ThemePaletteStyle.TonalSpot,
        ThemePaletteStyle.Neutral,
        ThemePaletteStyle.Vibrant,
        ThemePaletteStyle.Expressive -> paletteStyle
        else -> ThemePaletteStyle.TonalSpot
    }
    // True framework Monet colors when following wallpaper with TonalSpot; MaterialKolor otherwise.
    if (monetEnabled && effectiveStyle == ThemePaletteStyle.TonalSpot) {
        return remember(isDark) {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
    }
    val resolvedSeed = remember(monetEnabled, seedColor, isDark, context) {
        if (monetEnabled) {
            (if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
        } else {
            Color(seedColor)
        }
    }
    return remember(resolvedSeed, isDark, effectiveStyle) {
        val seedList = listOf(Hct.fromInt(resolvedSeed.toArgb()))
        val spec = ColorSpec.SpecVersion.SPEC_2021
        val scheme: DynamicScheme = when (effectiveStyle) {
            ThemePaletteStyle.Neutral -> SchemeNeutral(seedList, isDark, 0.0, spec)
            ThemePaletteStyle.Vibrant -> SchemeVibrant(seedList, isDark, 0.0, spec)
            ThemePaletteStyle.Expressive -> SchemeExpressive(seedList, isDark, 0.0, spec)
            else -> SchemeTonalSpot(seedList, isDark, 0.0, spec)
        }
        ColorScheme(
            primary = Color(scheme.primary),
            onPrimary = Color(scheme.onPrimary),
            primaryContainer = Color(scheme.primaryContainer),
            onPrimaryContainer = Color(scheme.onPrimaryContainer),
            inversePrimary = Color(scheme.inversePrimary),
            secondary = Color(scheme.secondary),
            onSecondary = Color(scheme.onSecondary),
            secondaryContainer = Color(scheme.secondaryContainer),
            onSecondaryContainer = Color(scheme.onSecondaryContainer),
            tertiary = Color(scheme.tertiary),
            onTertiary = Color(scheme.onTertiary),
            tertiaryContainer = Color(scheme.tertiaryContainer),
            onTertiaryContainer = Color(scheme.onTertiaryContainer),
            background = Color(scheme.background),
            onBackground = Color(scheme.onBackground),
            surface = Color(scheme.surface),
            onSurface = Color(scheme.onSurface),
            surfaceVariant = Color(scheme.surfaceVariant),
            onSurfaceVariant = Color(scheme.onSurfaceVariant),
            surfaceTint = Color(scheme.surfaceTint),
            inverseSurface = Color(scheme.inverseSurface),
            inverseOnSurface = Color(scheme.inverseOnSurface),
            error = Color(scheme.error),
            onError = Color(scheme.onError),
            errorContainer = Color(scheme.errorContainer),
            onErrorContainer = Color(scheme.onErrorContainer),
            outline = Color(scheme.outline),
            outlineVariant = Color(scheme.outlineVariant),
            scrim = Color(scheme.scrim),
            surfaceBright = Color(scheme.surfaceBright),
            surfaceDim = Color(scheme.surfaceDim),
            surfaceContainer = Color(scheme.surfaceContainer),
            surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
            surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
            surfaceContainerLow = Color(scheme.surfaceContainerLow),
            surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
            primaryFixed = Color(scheme.primaryFixed),
            primaryFixedDim = Color(scheme.primaryFixedDim),
            onPrimaryFixed = Color(scheme.onPrimaryFixed),
            onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
            secondaryFixed = Color(scheme.secondaryFixed),
            secondaryFixedDim = Color(scheme.secondaryFixedDim),
            onSecondaryFixed = Color(scheme.onSecondaryFixed),
            onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
            tertiaryFixed = Color(scheme.tertiaryFixed),
            tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
            onTertiaryFixed = Color(scheme.onTertiaryFixed),
            onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant),
        )
    }
}

@Composable
private fun ColorScheme.animateColorsAsState(): ColorScheme {
    @Composable
    fun anim(c: Color) = animateColorAsState(targetValue = c, animationSpec = spring(), label = "m3ThemeColor").value

    return copy(
        primary = anim(primary),
        onPrimary = anim(onPrimary),
        primaryContainer = anim(primaryContainer),
        onPrimaryContainer = anim(onPrimaryContainer),
        secondary = anim(secondary),
        onSecondary = anim(onSecondary),
        secondaryContainer = anim(secondaryContainer),
        onSecondaryContainer = anim(onSecondaryContainer),
        tertiaryContainer = anim(tertiaryContainer),
        onTertiaryContainer = anim(onTertiaryContainer),
        background = anim(background),
        onBackground = anim(onBackground),
        surface = anim(surface),
        onSurface = anim(onSurface),
        surfaceVariant = anim(surfaceVariant),
        onSurfaceVariant = anim(onSurfaceVariant),
        surfaceContainerLowest = anim(surfaceContainerLowest),
        surfaceContainerLow = anim(surfaceContainerLow),
        surfaceContainer = anim(surfaceContainer),
        surfaceContainerHigh = anim(surfaceContainerHigh),
        surfaceContainerHighest = anim(surfaceContainerHighest),
        surfaceBright = anim(surfaceBright),
        surfaceDim = anim(surfaceDim),
        error = anim(error),
        errorContainer = anim(errorContainer),
        onErrorContainer = anim(onErrorContainer),
    )
}
