package com.yule.morph.ui.navigation

import com.yule.morph.conversion.ImageOutputFormat
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.InputFileInfo
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Main : Route

    @Serializable
    data class AudioConfig(val inputs: List<InputFileInfo>) : Route

    @Serializable
    data class ImageConfig(
        val mode: ConversionMode,
        val inputs: List<InputFileInfo>,
        val initialFormat: ImageOutputFormat? = null
    ) : Route
}
