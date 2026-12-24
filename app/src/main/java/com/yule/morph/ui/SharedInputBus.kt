package com.yule.morph.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SharedPayload(
    val id: Long = System.currentTimeMillis(),
    val uris: List<Uri>,
    val mimeType: String?
)

object SharedInputBus {
    private val _payload = MutableStateFlow<SharedPayload?>(null)
    val payload: StateFlow<SharedPayload?> = _payload.asStateFlow()

    fun consume(intent: Intent?): SharedPayload? {
        if (intent == null) return null
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> {
                val single = parcelableExtra<Uri>(intent, Intent.EXTRA_STREAM)
                if (single != null) listOf(single) else emptyList()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                parcelableListExtra<Uri>(intent, Intent.EXTRA_STREAM) ?: emptyList()
            }
            else -> emptyList()
        }
        if (uris.isEmpty()) return null
        val payload = SharedPayload(uris = uris, mimeType = intent.type)
        _payload.value = payload
        return payload
    }

    fun clear(id: Long) {
        if (_payload.value?.id == id) _payload.value = null
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> parcelableExtra(intent: Intent, key: String): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, T::class.java)
        } else {
            intent.getParcelableExtra(key) as? T
        }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> parcelableListExtra(intent: Intent, key: String): List<T>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, T::class.java)
        } else {
            intent.getParcelableArrayListExtra(key) as? List<T>
        }
}
