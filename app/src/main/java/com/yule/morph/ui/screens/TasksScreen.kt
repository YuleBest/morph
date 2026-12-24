package com.yule.morph.ui.screens

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import com.yule.morph.job.formatFilterTag
import com.yule.morph.ui.LocalUiMode
import com.yule.morph.ui.UiMode

internal enum class TaskFilter(val label: String) {
    ALL("全部"),
    ACTIVE("进行中"),
    DONE("已完成"),
    FAILED("未完成")
}

internal data class TasksUiState(
    val statusFilter: TaskFilter,
    val effectiveFormatTag: String?,
    val availableFormatTags: List<String>,
    val visibleTasks: List<ConversionTask>,
    val hasFinishedTasks: Boolean,
    val totalCount: Int
)

internal class TasksActions(
    val onStatusFilterChange: (TaskFilter) -> Unit,
    val onFormatTagChange: (String?) -> Unit,
    val onClearFinished: () -> Unit,
    val onOpenTask: (ConversionTask) -> Unit,
    val onShareTask: (ConversionTask) -> Unit,
    val onCancelTask: (ConversionTask) -> Unit,
    val onRetryTask: (ConversionTask) -> Unit,
    val onRemoveTask: (ConversionTask) -> Unit
)

internal fun taskStatusLabel(task: ConversionTask): String = when (task.status) {
    JobStatus.QUEUED -> "排队中"
    JobStatus.RUNNING -> if (task.indeterminate) "转换中" else "转换中 ${(task.progress * 100).toInt()}%"
    JobStatus.SUCCEEDED -> "已完成"
    JobStatus.FAILED -> "失败"
    JobStatus.CANCELLED -> "已取消"
}

internal fun taskFormatLabel(task: ConversionTask): String = when (task.mode) {
    ConversionMode.AUDIO -> task.audioParams?.format?.label ?: "音频"
    ConversionMode.IMAGE -> task.imageParams?.format?.label ?: "图片"
    else -> task.formatFilterTag()
}

internal fun taskOutputDetail(task: ConversionTask): String? {
    if (task.status != JobStatus.SUCCEEDED || task.outputDisplayPath.isNullOrBlank()) return null
    val sizeText = task.outputSizeBytes
        ?.takeIf { task.mode != ConversionMode.ARCHIVE_EXTRACT }
        ?.let { "（${FileActions.formatBytes(it)}）" }
        .orEmpty()
    return task.outputDisplayPath + sizeText
}

@Composable
fun TasksScreen() {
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

    val state = TasksUiState(
        statusFilter = statusFilter,
        effectiveFormatTag = effectiveFormatTag,
        availableFormatTags = availableFormatTags,
        visibleTasks = visibleTasks,
        hasFinishedTasks = tasks.any { !it.isActive },
        totalCount = tasks.size
    )
    val actions = remember(context) {
        TasksActions(
            onStatusFilterChange = { statusFilter = it },
            onFormatTagChange = { tag -> selectedFormatTag = if (selectedFormatTag == tag) null else tag },
            onClearFinished = { TaskQueueRepository.clearFinished() },
            onOpenTask = { task ->
                if (!FileActions.openOutput(context, task)) {
                    Toast.makeText(context, "未找到可打开此文件的应用", Toast.LENGTH_SHORT).show()
                }
            },
            onShareTask = { task ->
                if (!FileActions.shareOutput(context, task)) {
                    Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show()
                }
            },
            onCancelTask = { task -> TaskQueueRepository.cancelTask(task.id) },
            onRetryTask = { task -> TaskQueueRepository.retryTask(task.id) },
            onRemoveTask = { task -> TaskQueueRepository.removeTask(task.id) }
        )
    }

    when (LocalUiMode.current) {
        UiMode.Material -> TasksMaterial(state = state, actions = actions)
        UiMode.Miuix -> TasksMiuix(state = state, actions = actions)
    }
}
