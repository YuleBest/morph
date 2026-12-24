package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.job.formatFilterTag
import com.yule.morph.ui.components.MorphPageScaffold
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class TaskFilter(val label: String) {
    ALL("全部"),
    ACTIVE("进行中"),
    DONE("已完成"),
    FAILED("未完成")
}

@Composable
fun TasksScreen(
    outerPadding: PaddingValues,
    ambientBackground: Boolean
) {
    val context = LocalContext.current
    val tasks by TaskQueueRepository.tasks.collectAsState()
    var statusFilter by rememberSaveable { mutableStateOf(TaskFilter.ALL) }
    var selectedFormatTag by rememberSaveable { mutableStateOf<String?>(null) }

    val availableFormatTags = tasks.map { it.formatFilterTag() }.distinct().sorted()
    LaunchedEffect(availableFormatTags) {
        if (selectedFormatTag != null && selectedFormatTag !in availableFormatTags) {
            selectedFormatTag = null
        }
    }
    val effectiveFormatTag = selectedFormatTag?.takeIf { it in availableFormatTags }

    val visibleTasks = tasks.filter { task ->
        val statusMatch = when (statusFilter) {
            TaskFilter.ALL -> true
            TaskFilter.ACTIVE -> task.isActive
            TaskFilter.DONE -> task.status == JobStatus.SUCCEEDED
            TaskFilter.FAILED -> task.status == JobStatus.FAILED || task.status == JobStatus.CANCELLED
        }
        statusMatch && (effectiveFormatTag == null || task.formatFilterTag() == effectiveFormatTag)
    }

    MorphPageScaffold(
        title = "任务",
        outerPadding = outerPadding,
        ambientBackground = ambientBackground,
        actions = {
            if (tasks.any { !it.isActive }) {
                Text(
                    text = "清空",
                    modifier = Modifier
                        .clickable { TaskQueueRepository.clearFinished() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.body2
                )
            }
        }
    ) {
        item(key = "status-filter") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskFilter.entries.forEach { option ->
                    SmallPill(
                        text = option.label,
                        selected = statusFilter == option,
                        onClick = { statusFilter = option }
                    )
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item(key = "format-filter") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "格式",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                    SmallPill(
                        text = "全部",
                        selected = effectiveFormatTag == null,
                        onClick = { selectedFormatTag = null }
                    )
                    availableFormatTags.forEach { tag ->
                        SmallPill(
                            text = tag,
                            selected = effectiveFormatTag == tag,
                            onClick = { selectedFormatTag = if (selectedFormatTag == tag) null else tag }
                        )
                    }
                }
            }
        }

        if (visibleTasks.isEmpty()) {
            item(key = "empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    insideMargin = PaddingValues(24.dp)
                ) {
                    Text(
                        text = if (tasks.isEmpty()) "暂无任务" else "没有符合筛选条件的任务",
                        modifier = Modifier.fillMaxWidth(),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }

        items(count = visibleTasks.size, key = { index -> visibleTasks[index].id }) { index ->
            val task = visibleTasks[index]
            TaskCard(
                task = task,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                onOpen = {
                    if (!FileActions.openOutput(context, task)) {
                        Toast.makeText(context, "未找到可打开此文件的应用", Toast.LENGTH_SHORT).show()
                    }
                },
                onShare = {
                    if (!FileActions.shareOutput(context, task)) {
                        Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

@Composable
private fun SmallPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MiuixTheme.colorScheme.surfaceContainer
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
private fun TaskCard(
    task: ConversionTask,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onShare: () -> Unit
) {
    val statusColor = when (task.status) {
        JobStatus.QUEUED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        JobStatus.RUNNING -> MiuixTheme.colorScheme.primary
        JobStatus.SUCCEEDED -> Color(0xFF2E7D32)
        JobStatus.FAILED -> MiuixTheme.colorScheme.error
        JobStatus.CANCELLED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val statusLabel = when (task.status) {
        JobStatus.QUEUED -> "排队中"
        JobStatus.RUNNING -> if (task.indeterminate) "转换中" else "转换中 ${(task.progress * 100).toInt()}%"
        JobStatus.SUCCEEDED -> "已完成"
        JobStatus.FAILED -> "失败"
        JobStatus.CANCELLED -> "已取消"
    }
    val tag = task.formatFilterTag()
    val shortLabel = when (task.mode) {
        ConversionMode.AUDIO -> task.audioParams?.format?.label ?: "音频"
        ConversionMode.IMAGE -> task.imageParams?.format?.label ?: "图片"
        else -> tag
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.outputBaseName,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${task.mode.label} · $shortLabel",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = statusLabel,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = statusColor
            )
        }

        if (task.status == JobStatus.RUNNING) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = if (task.indeterminate) null else task.progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
            )
        }

        if (!task.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = task.errorMessage,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.error
            )
        }
        if (!task.outputDisplayPath.isNullOrBlank() && task.status == JobStatus.SUCCEEDED) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = task.outputDisplayPath + (task.outputSizeBytes?.takeIf { task.mode != ConversionMode.ARCHIVE_EXTRACT }?.let { "（${FileActions.formatBytes(it)}）" } ?: ""),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                task.isActive -> SmallActionButton(text = "取消", onClick = { TaskQueueRepository.cancelTask(task.id) })
                task.canRetry -> {
                    SmallActionButton(text = "重试", primary = true, onClick = { TaskQueueRepository.retryTask(task.id) })
                    SmallActionButton(text = "移除", onClick = { TaskQueueRepository.removeTask(task.id) })
                }
                task.status == JobStatus.SUCCEEDED -> {
                    SmallActionButton(text = "打开", primary = true, onClick = onOpen)
                    SmallActionButton(text = "分享", onClick = onShare)
                    SmallActionButton(text = "移除", onClick = { TaskQueueRepository.removeTask(task.id) })
                }
            }
        }
    }
}

@Composable
private fun SmallActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean = false
) {
    Button(
        onClick = onClick,
        minWidth = 0.dp,
        minHeight = 32.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = if (primary) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors()
    ) {
        Text(text = text, style = MiuixTheme.textStyles.footnote1)
    }
}
