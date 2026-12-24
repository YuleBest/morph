package com.yule.morph.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.JobStatus
import com.yule.morph.ui.components.M3SectionHeader
import com.yule.morph.ui.theme.LocalMonoFontFamily
import com.yule.morph.ui.components.M3SegmentedControl
import com.yule.morph.ui.components.MaterialPageScaffold

@Composable
internal fun TasksMaterial(
    state: TasksUiState,
    actions: TasksActions
) {
    MaterialPageScaffold(
        title = "任务",
        actions = {
            if (state.hasFinishedTasks) {
                TextButton(onClick = actions.onClearFinished) {
                    Text("清空已完成")
                }
            }
        }
    ) {
        item(key = "status_filter") {
            M3SegmentedControl(
                options = TaskFilter.entries.map { it.label },
                selectedIndex = TaskFilter.entries.indexOf(state.statusFilter).coerceAtLeast(0),
                onSelect = { i -> actions.onStatusFilterChange(TaskFilter.entries[i]) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        if (state.totalCount > 0) {
            item(key = "format_filter") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = state.effectiveFormatTag == null,
                        onClick = { actions.onFormatTagChange(null) },
                        label = { Text("全部格式") }
                    )
                    state.availableFormatTags.forEach { tag ->
                        FilterChip(
                            selected = state.effectiveFormatTag == tag,
                            onClick = { actions.onFormatTagChange(tag) },
                            label = { Text(tag, fontFamily = LocalMonoFontFamily.current) }
                        )
                    }
                }
            }
        }

        if (state.visibleTasks.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(28.dp)
                ) {
                    Column {
                        Text(
                            text = if (state.totalCount == 0) "暂无任务" else "没有符合筛选的任务",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "转换完成的文件会保存在本地，随时在这里查看和分享",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            return@MaterialPageScaffold
        }

        item(key = "list_header") {
            M3SectionHeader(title = "${state.visibleTasks.size} 个任务")
        }
        items(state.visibleTasks.size, key = { state.visibleTasks[it].id }) { index ->
            M3TaskCard(
                task = state.visibleTasks[index],
                actions = actions,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun M3TaskCard(
    task: ConversionTask,
    actions: TasksActions,
    modifier: Modifier = Modifier
) {
    val statusColor = when (task.status) {
        JobStatus.QUEUED, JobStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        JobStatus.RUNNING -> MaterialTheme.colorScheme.primary
        JobStatus.SUCCEEDED -> MaterialTheme.colorScheme.primary
        JobStatus.FAILED -> MaterialTheme.colorScheme.error
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.outputBaseName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${task.mode.label} · ${taskFormatLabel(task)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = taskStatusLabel(task),
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = LocalMonoFontFamily.current),
                color = statusColor
            )
        }

        if (task.status == JobStatus.RUNNING) {
            Spacer(Modifier.height(14.dp))
            if (task.indeterminate) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = task.progress.coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!task.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = task.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        taskOutputDetail(task)?.let { detail ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = LocalMonoFontFamily.current),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                task.isActive -> TextButton(onClick = { actions.onCancelTask(task) }) { Text("取消") }
                task.canRetry -> {
                    TextButton(onClick = { actions.onRemoveTask(task) }) { Text("移除") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { actions.onRetryTask(task) }) { Text("重试") }
                }
                task.status == JobStatus.SUCCEEDED -> {
                    TextButton(onClick = { actions.onRemoveTask(task) }) { Text("移除") }
                    Spacer(Modifier.weight(1f))
                    androidx.compose.material3.FilledTonalButton(onClick = { actions.onShareTask(task) }) {
                        Text("分享")
                    }
                    Button(onClick = { actions.onOpenTask(task) }) { Text("打开") }
                }
            }
        }
    }
}
