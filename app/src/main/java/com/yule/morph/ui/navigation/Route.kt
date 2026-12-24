package com.yule.morph.ui.navigation

import com.yule.morph.job.InputFileInfo
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Main : Route

    @Serializable
    data class ConvertSetup(
        val targetPresetId: String,
        val inputs: List<InputFileInfo>
    ) : Route
}
