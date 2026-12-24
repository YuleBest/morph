package com.yule.morph.ui.components

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.yule.morph.data.SettingsRepository
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java) ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

fun requestIgnoreBatteryOptimizations(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(direct)
    } catch (e: Exception) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e2: Exception) {
            openAppDetailsSettings(context)
        }
    }
}

fun openAppDetailsSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "未找到系统应用详情页", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens OEM background-running / battery management pages when available, falling back to app details.
 * Tries startActivity directly so Android 11+ package visibility filtering never blocks resolution.
 */
fun openVendorBackgroundSettings(context: Context) {
    val candidates = listOf(
        // ColorOS / OPPO 后台与权限管理页（不同 ColorOS 版本类名不同，逐个尝试）
        Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.PermissionAppManagementActivity")),
        Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.PermissionAppManagementActivity")),
        Intent().setComponent(ComponentName("com.oplus.battery", "com.oplus.powermanager.BatteryActivity")),
        // HyperOS / MIUI 自启动管理页（其他品牌手机也可兼容）
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    )
    for (candidate in candidates) {
        try {
            context.startActivity(candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
            // Try next candidate.
        }
    }
    openAppDetailsSettings(context)
}

@Composable
fun rememberOnResumeTick(): Int {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    return tick
}

/**
 * Shown once on first launch if the app is not yet whitelisted from battery optimizations.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirstRunBatteryPrompt() {
    val context = LocalContext.current
    val batteryPromptShown by SettingsRepository.batteryPromptShown.collectAsState()
    val resumeTick = rememberOnResumeTick()
    var dismissed by rememberSaveable { mutableStateOf(false) }

    val show = remember(batteryPromptShown, dismissed, resumeTick) {
        !batteryPromptShown && !dismissed && !isIgnoringBatteryOptimizations(context)
    }
    if (!show) return

    val markDone = { SettingsRepository.setBatteryPromptShown(true); dismissed = true }
    val onAllow = {
        markDone()
        requestIgnoreBatteryOptimizations(context)
    }

    if (LocalUiMode.current == UiMode.Material) {
        val scope = rememberCoroutineScope()
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val close = { onFinish: () -> Unit ->
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                onFinish()
            }
        }
        ModalBottomSheet(
            onDismissRequest = { markDone() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 20.dp)
            ) {
                Text("允许 Morph 后台运行", style = MaterialTheme.typography.titleLargeEmphasized)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "切到后台或熄屏时，系统的省电策略可能会冻结转换进度。\n\n将 Morph 加入「忽略电池优化」，并在 ColorOS 等系统中允许后台运行，转换任务就能持续在后台跑完。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { close { onAllow() } },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("允许后台运行（忽略电池优化）")
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { close { openVendorBackgroundSettings(context) } },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("设置厂商后台运行权限")
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { markDone() }) {
                        Text("稍后再说")
                    }
                }
            }
        }
    } else {
        WindowDialog(
            show = true,
            title = "允许后台运行",
            summary = "后台或熄屏时系统省电策略可能冻结转换进度",
            onDismissRequest = markDone
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                MiuixText(
                    text = "建议将 Morph 加入「忽略电池优化」，并在系统电池设置中允许后台运行。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
                Spacer(Modifier.height(12.dp))
                MiuixButton(
                    onClick = onAllow,
                    modifier = Modifier.fillMaxWidth(),
                    colors = MiuixButtonDefaults.buttonColorsPrimary()
                ) {
                    MiuixText("允许后台运行")
                }
                Spacer(Modifier.height(8.dp))
                MiuixButton(
                    onClick = { markDone(); openVendorBackgroundSettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MiuixText("厂商后台设置")
                }
                Spacer(Modifier.height(8.dp))
                MiuixButton(
                    onClick = markDone,
                    modifier = Modifier.fillMaxWidth(),
                    colors = MiuixButtonDefaults.buttonColors()
                ) {
                    MiuixText("稍后再说")
                }
            }
        }
    }
}
