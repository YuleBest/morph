package com.yule.morph.ui

import androidx.compose.runtime.staticCompositionLocalOf

enum class UiMode(val value: String) {
    Material("material"),
    Miuix("miuix");

    companion object {
        fun fromValue(value: String?): UiMode =
            if (value == Miuix.value) UiMode.Miuix else UiMode.Material

        const val DEFAULT_VALUE: String = "material"
    }
}

val LocalUiMode = staticCompositionLocalOf { UiMode.Material }
