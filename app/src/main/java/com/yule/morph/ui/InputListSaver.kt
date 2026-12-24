package com.yule.morph.ui

import androidx.compose.runtime.saveable.Saver
import com.yule.morph.job.InputFileInfo
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val inputSaverJson = Json { ignoreUnknownKeys = true }

internal val inputListSaver: Saver<List<InputFileInfo>, String> = Saver(
    save = { inputSaverJson.encodeToString(ListSerializer(InputFileInfo.serializer()), it) },
    restore = { text ->
        runCatching {
            inputSaverJson.decodeFromString(ListSerializer(InputFileInfo.serializer()), text)
        }.getOrDefault(emptyList())
    }
)
