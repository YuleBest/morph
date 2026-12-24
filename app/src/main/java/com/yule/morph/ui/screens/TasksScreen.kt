package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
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
    var filter by rememberSaveable { mutableStateOf(TaskFilter.ALL) }

    val visibleTasks = tasks.filter { task ->
        when (filter) {
            TaskFilter.ALL -> true
            TaskFilter.ACTIVE -> task.isActive
            TaskFilter.DONE -> task.status == JobStatus.SUCCEEDED
            TaskFilter.FAILED -> task.status == JobStatus.FAILED || task.status == JobStatus.CANCELLED
        }
    }

    MorphPageScaffold(
        title = "任务",
        subtitle = "后台队列与历史记录",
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
        item(key = "filter-row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskFilter.entries.forEach { option ->
                    val selected = filter == option
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else MiuixTheme.colorScheme.surfaceContainer
                            )
                            .clickable { filter = option }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = option.label,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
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
                    insideMargin = PaddingValues(28.dp)
                ) {
                    Text(
                        text = "暂无相关任务",
                        modifier = Modifier.fillMaxWidth(),
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "在「转换」页选择音频或图片后即可加入后台转换队列，支持取消、重试与打开结果文件。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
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
    val targetLabel = when (task.mode) {
        com.yule.morph.job.ConversionMode.AUDIO -> task.audioParams?.format?.label ?: "音频"
        com.yule.morph.job.ConversionMode.IMAGE -> task.imageParams?.format?.label ?: "图片"
        com.yule.morph.job.ConversionMode.GIF_TO_WEBP -> "动态 WebP"
        com.yule.morph.job.ConversionMode.GIF_TO_FRAMES -> "PNG/ZIP 序列"
        com.yule.morph.job.ConversionMode.IMAGES_TO_GIF -> "GIF 动图"
        com.yule.morph.job.ConversionMode.VIDEO_TO_GIF -> "GIF 动图"
        com.yule.morph.job.ConversionMode.VIDEO_TO_FRAMES -> "抽帧 ZIP"
        com.yule.morph.job.ConversionMode.GIF_TO_APNG -> "APNG 动图"
        com.yule.morph.job.ConversionMode.APNG_TO_GIF -> "GIF 动图"
        com.yule.morph.job.ConversionMode.IMAGES_TO_APNG -> "APNG 动图"
        com.yule.morph.job.ConversionMode.IMAGES_TO_PDF -> "PDF 文档"
        com.yule.morph.job.ConversionMode.PDF_TO_IMAGES -> if (task.targetToken == "jpg") "JPG 图片" else "PNG 图片"
        com.yule.morph.job.ConversionMode.SUBTITLE -> (task.targetToken ?: "srt").uppercase()
        com.yule.morph.job.ConversionMode.XLSX_TO_CSV -> "CSV 表格"
        com.yule.morph.job.ConversionMode.CSV_TO_XLSX -> "XLSX 表格"
        com.yule.morph.job.ConversionMode.DOCX_TO_TEXT -> if (task.targetToken == "md") "Markdown" else "TXT 文本"
        com.yule.morph.job.ConversionMode.VECTOR -> (task.targetToken ?: "png").uppercase()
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
                    text = "${task.mode.label} → $targetLabel",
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
                text = task.outputDisplayPath + (task.outputSizeBytes?.let { "（${FileActions.formatBytes(it)}）" } ?: ""),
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
                    SmallActionButton(text = "移除记录", onClick = { TaskQueueRepository.removeTask(task.id) })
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
