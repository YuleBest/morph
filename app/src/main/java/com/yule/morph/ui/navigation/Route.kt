package com.yule.morph.ui.navigation

import androidx.compose.runtime.saveable.Saver
import com.yule.morph.job.InputFileInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
sealed interface Route {
    @Serializable
    data object Main : Route

    @Serializable
    data object AgentChat : Route

    @Serializable
    data class ConvertSetup(
        val targetPresetId: String,
        val inputs: List<InputFileInfo>
    ) : Route
}

private val routeJson = Json { ignoreUnknownKeys = true }

internal val routeSaver: Saver<Route, String> = Saver(
    save = { routeJson.encodeToString(Route.serializer(), it) },
    restore = { text ->
        runCatching { routeJson.decodeFromString(Route.serializer(), text) }.getOrDefault(Route.Main)
    }
)
