package com.yule.morph.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.yule.morph.data.SettingsRepository

/**
 * Requests legacy storage permission (API 26–28 only) when writing to default public folders.
 * Notification permission (API 33+) is requested opportunistically and never blocks conversion.
 */
@Composable
fun rememberLegacyStoragePermissionGate(
    onPermissionDenied: () -> Unit
): (action: () -> Unit) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val storageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingAction
        pendingAction = null
        if (granted) action?.invoke() else onPermissionDenied()
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notification permission is optional for foreground execution. */ }

    return { action ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }

        val needsStorage = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            SettingsRepository.outputTreeUri.value.isNullOrBlank() &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED

        if (needsStorage) {
            pendingAction = action
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            action()
        }
    }
}
