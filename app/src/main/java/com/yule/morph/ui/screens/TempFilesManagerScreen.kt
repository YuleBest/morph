package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.core.TempFilePolicy
import com.yule.morph.agent.data.AiSettingsRepository
import com.yule.morph.agent.session.AgentSessionManager
import com.yule.morph.agent.session.TempFilesOverview
import com.yule.morph.job.FileActions
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.components.M3SegmentedChoiceItem
import com.yule.morph.ui.components.M3SegmentedControl
import com.yule.morph.ui.components.M3SegmentedItem
import com.yule.morph.ui.components.M3SegmentedSwitchItem
import com.yule.morph.ui.components.MaterialPageScaffold
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun TempFilesManagerPage(
    currentSessionId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { AgentSessionManager.init(context) }
    val activeSessionId by manager.activeSessionId.collectAsState()

    val autoEnabled by AiSettingsRepository.tempAutoCleanupEnabled.collectAsState()
    val autoTurns by AiSettingsRepository.tempAutoCleanupTurns.collectAsState()

    var scopeAll by remember { mutableStateOf(false) } // default: current session
    var overview by remember { mutableStateOf<TempFilesOverview?>(null) }
    var loading by remember { mutableStateOf(true) }
    var cleaning by remember { mutableStateOf(false) }
    var confirmOpen by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(scopeAll, refreshKey, activeSessionId) {
        loading = true
        overview = runCatching { manager.inspectTempFiles(allSessions = scopeAll) }.getOrNull()
        loading = false
    }

    MaterialPageScaffold(
        title = "临时文件管理",
        subtitle = if (scopeAll) "当前管理：全部会话" else "当前管理：当前会话",
        onBack = onBack
    ) {
        item(key = "temp_scope_selector") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("管理范围", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                M3SegmentedControl(
                    options = listOf("当前会话", "全部会话"),
                    selectedIndex = if (scopeAll) 1 else 0,
                    onSelect = { scopeAll = it == 1 }
                )
            }
        }

        item(key = "temp_overview_card") {
            val o = overview
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("存储空间占用", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (loading && o == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在统计文件大小…", style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (o != null) {
                    Text(
                        FileActions.formatBytes(o.totalBytes),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "共统计 ${o.totalCount} 个文件/引用（含会话附件与后台任务产物）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "• 可清理未交付项：${o.cleanableCount} 个，共约 ${FileActions.formatBytes(o.cleanableBytes)}（其中预计可物理释放约 ${FileActions.formatBytes(o.physicalCleanableBytes)}）",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "• 已交付受保护项：${o.protectedCount} 个，共约 ${FileActions.formatBytes(o.protectedBytes)}（永远不会被清理）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { confirmOpen = true },
                            enabled = !cleaning && o.cleanableCount > 0
                        ) {
                            if (cleaning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (cleaning) "正在清理…" else "清理临时文件")
                        }
                        TextButton(onClick = { refreshKey++ }, enabled = !loading) { Text("刷新统计") }
                    }
                    if (o.cleanableCount == 0) {
                        Text("当前范围没有需要清理的未交付临时文件。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Text("暂时无法读取统计信息，请点刷新重试。", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item(key = "temp_auto_header") { M3SectionHeader("自动清理") }

        item(key = "temp_auto_switch") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                M3SegmentedSwitchItem(
                    index = 0,
                    count = 1,
                    title = "自动清理未引用临时文件",
                    summary = if (autoEnabled) "已开启：文件连续 ${autoTurns} 轮未被引用时自动清理（交付文件不受影响）" else "默认关闭。开启后按用户对话轮次自动清理长期未被引用的非交付临时文件",
                    checked = autoEnabled,
                    onCheckedChange = { AiSettingsRepository.setTempAutoCleanupEnabled(it) }
                )
            }
        }

        item(key = "temp_auto_turns_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("未引用轮数阈值 N", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("N = $autoTurns 轮", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = autoTurns.toFloat(),
                    onValueChange = { AiSettingsRepository.setTempAutoCleanupTurns(it.roundToInt()) },
                    valueRange = TempFilePolicy.MIN_IDLE_TURNS.toFloat()..TempFilePolicy.MAX_IDLE_TURNS.toFloat(),
                    steps = TempFilePolicy.MAX_IDLE_TURNS - TempFilePolicy.MIN_IDLE_TURNS - 1
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 5, 10, 20, 50).forEach { p ->
                        FilterChip(
                            selected = autoTurns == p,
                            onClick = { AiSettingsRepository.setTempAutoCleanupTurns(p) },
                            label = { Text("$p 轮") }
                        )
                    }
                }
                Text(
                    text = "可设范围 3–50 轮。「轮」按对话里的用户消息计算：某非交付文件连续 N 轮没在附件或工具参数中再次被提到，就会在回合结束后自动清理。会话正在运行时不会触发清理。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "temp_protect_note") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(14.dp)
            ) {
                Text(
                    "清理规则说明：被模型用 deliver_files 标记为交付的文件始终保留。手动或自动清理会移除未交付文件的会话引用（旧编号不再可用）；App 自己生成的中间产物与暂存文件会从磁盘物理删除，而你从相册/文件管理器选择的原始文件只解除引用、不会删除原件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        val items = overview?.items.orEmpty()
        item(key = "temp_items_header") {
            M3SectionHeader(if (scopeAll) "全部会话文件明细（${items.size}）" else "当前会话文件明细（${items.size}）")
        }
        items.forEachIndexed { index, it ->
            item(key = "temp_item_$index") {
                Column {
                    M3SegmentedItem(
                        index = index,
                        count = items.size,
                        title = it.name.take(42),
                        summary = "${it.tagLabel} · ${FileActions.formatBytes(it.sizeBytes)}"
                    )
                    if (index < items.size - 1) Spacer(Modifier.height(androidx.compose.material3.ListItemDefaults.SegmentedGap))
                }
            }
        }

        item(key = "temp_bottom_spacer") { Spacer(Modifier.height(24.dp)) }
    }

    if (confirmOpen) {
        val o = overview
        AlertDialog(
            onDismissRequest = { if (!cleaning) confirmOpen = false },
            title = { Text("二次确认：清理临时文件？") },
            text = {
                Text(
                    buildString {
                        append("将从「${if (scopeAll) "全部会话" else "当前会话"}」清理 ")
                        append(o?.cleanableCount ?: 0)
                        append(" 项未标记为交付的文件（预计可物理释放约 ")
                        append(FileActions.formatBytes(o?.physicalCleanableBytes ?: 0L))
                        append(" 空间）。\n\n")
                        append("请确认你了解以下后果：\n")
                        append("1. 清理之后，这些文件将不能再在此前的对话中被引用（如旧的 f1 等附件编号会失效）；\n")
                        append("2. 本范围中除了被模型标记为交付的文件保留，其余未标记的临时文件/中间产物都会清理；\n")
                        append("3. App 生成的产物与暂存文件会物理删除；你从相册/文件管理器选择的原始文件只解除引用、不删除原件。")
                    }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !cleaning,
                    onClick = {
                        scope.launch {
                            cleaning = true
                            val res = runCatching { manager.cleanTempFilesManual(allSessions = scopeAll) }.getOrNull()
                            cleaning = false
                            confirmOpen = false
                            if (res != null) {
                                Toast.makeText(
                                    context,
                                    "已清理 ${res.deletedPhysicalFiles} 个文件、解除 ${res.removedSessionRefs} 处会话引用，释放 ${FileActions.formatBytes(res.freedBytes)}",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(context, "清理未完成，请重试", Toast.LENGTH_SHORT).show()
                            }
                            refreshKey++
                        }
                    }
                ) {
                    Text("确认清理", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmOpen = false }, enabled = !cleaning) { Text("取消") }
            }
        )
    }
}
