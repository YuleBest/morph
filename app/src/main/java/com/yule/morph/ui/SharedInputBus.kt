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
            Intent.ACTION_SEND -> listOfNotNull(extractSingleStreamUri(intent))
            Intent.ACTION_SEND_MULTIPLE -> extractMultiStreamUris(intent)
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
    private fun extractSingleStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
    }

    @Suppress("DEPRECATION")
    private fun extractMultiStreamUris(intent: Intent): List<Uri> {
        val raw: List<android.os.Parcelable>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }
        return raw.orEmpty().mapNotNull { it as? Uri }
    }
}

object TabNavigationBus {
    const val EXTRA_OPEN_TASKS = "com.yule.morph.extra.OPEN_TASKS"

    private val _tasksTabRequests = MutableStateFlow(0)
    val tasksTabRequests: StateFlow<Int> = _tasksTabRequests.asStateFlow()

    fun consume(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_TASKS, false)) {
            intent.removeExtra(EXTRA_OPEN_TASKS)
            _tasksTabRequests.value = _tasksTabRequests.value + 1
        }
    }
}
