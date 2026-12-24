package com.yule.morph.ui.screens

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.JobStatus
import com.yule.morph.ui.components.MiuixPageScaffold
import com.yule.morph.ui.theme.LocalMonoFontFamily
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import com.yule.morph.ui.components.MiuixSegmentedControl
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun TasksMiuix(
    state: TasksUiState,
    actions: TasksActions
) {
    MiuixPageScaffold(
        title = "任务",
        actions = {
            if (state.hasFinishedTasks) {
                Text(
                    text = "清空",
                    modifier = Modifier
                        .clickable(onClick = actions.onClearFinished)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.body2
                )
            }
        }
    ) {
        item(key = "status_filter") {
            MiuixSegmentedControl(
                options = TaskFilter.entries.map { it.label },
                selectedIndex = TaskFilter.entries.indexOf(state.statusFilter).coerceAtLeast(0),
                onSelect = { idx -> actions.onStatusFilterChange(TaskFilter.entries[idx]) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        if (state.totalCount > 0) {
            item(key = "format_filter") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiuixSmallPill(
                        text = "全部",
                        selected = state.effectiveFormatTag == null,
                        onClick = { actions.onFormatTagChange(null) }
                    )
                    state.availableFormatTags.forEach { tag ->
                        MiuixSmallPill(
                            text = tag,
                            selected = state.effectiveFormatTag == tag,
                            onClick = { actions.onFormatTagChange(tag) }
                        )
                    }
                }
            }
        }

        if (state.visibleTasks.isEmpty()) {
            item(key = "empty") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    insideMargin = PaddingValues(24.dp)
                ) {
                    Text(
                        text = if (state.totalCount == 0) "暂无任务" else "没有符合筛选条件的任务",
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
            return@MiuixPageScaffold
        }

        items(state.visibleTasks.size, key = { state.visibleTasks[it].id }) { index ->
            MiuixTaskCard(
                task = state.visibleTasks[index],
                actions = actions,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun MiuixSmallPill(text: String, selected: Boolean, onClick: () -> Unit) {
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
            style = MiuixTheme.textStyles.footnote1.copy(fontFamily = LocalMonoFontFamily.current),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
private fun MiuixTaskCard(
    task: ConversionTask,
    actions: TasksActions,
    modifier: Modifier = Modifier
) {
    val statusColor = when (task.status) {
        JobStatus.QUEUED, JobStatus.CANCELLED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        JobStatus.RUNNING -> MiuixTheme.colorScheme.primary
        JobStatus.SUCCEEDED -> MiuixTheme.colorScheme.primary
        JobStatus.FAILED -> MiuixTheme.colorScheme.error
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
                    text = "${task.mode.label} · ${taskFormatLabel(task)}",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = taskStatusLabel(task),
                style = MiuixTheme.textStyles.footnote1.copy(fontFamily = LocalMonoFontFamily.current),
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
        taskOutputDetail(task)?.let { detail ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = detail,
                style = MiuixTheme.textStyles.footnote2.copy(fontFamily = LocalMonoFontFamily.current),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                task.isActive -> MiuixSmallButton(text = "取消", onClick = { actions.onCancelTask(task) })
                task.canRetry -> {
                    MiuixSmallButton(text = "重试", primary = true, onClick = { actions.onRetryTask(task) })
                    MiuixSmallButton(text = "移除", onClick = { actions.onRemoveTask(task) })
                }
                task.status == JobStatus.SUCCEEDED -> {
                    MiuixSmallButton(text = "打开", primary = true, onClick = { actions.onOpenTask(task) })
                    MiuixSmallButton(text = "分享", onClick = { actions.onShareTask(task) })
                    MiuixSmallButton(text = "移除", onClick = { actions.onRemoveTask(task) })
                }
            }
        }
    }
}

@Composable
private fun MiuixSmallButton(text: String, onClick: () -> Unit, primary: Boolean = false) {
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
