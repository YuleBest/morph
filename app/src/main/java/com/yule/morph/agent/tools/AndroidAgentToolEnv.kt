package com.yule.morph.agent.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.data.SettingsRepository
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputInspector
import com.yule.morph.job.JobStatus
import com.yule.morph.job.TaskQueueRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AndroidAgentToolEnv(
    context: Context,
    private val filesProvider: () -> List<SessionFileEntry>
) : AgentToolEnv {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    override fun sessionFiles(): List<SessionFileEntry> = filesProvider()

    override suspend fun inspectFilesJson(fileIds: List<String>): String {
        val map = sessionFiles().associateBy { it.fileId }
        val validIds = fileIds.distinct().filter { it in map }
        val missingIds = fileIds.distinct().filter { it !in map }
        if (validIds.isEmpty()) {
            return buildJsonObject {
                put("ok", false)
                put("code", "FILE_NOT_FOUND")
                put("message", "没有找到这些文件编号，请核对会话中的附件编号（如 f1、f2）")
                put("availableFileIds", buildJsonArray { sessionFiles().forEach { add(kotlinx.serialization.json.JsonPrimitive(it.fileId)) } })
            }.toString()
        }

        val fileObjects = withContext(Dispatchers.IO) {
            validIds.map { id ->
                val entry = map.getValue(id)
                val info = entry.input
                val detected = InputInspector.inspectCached(appContext, info)
                val compatible = TargetCatalog.compatibleTargets(detected.format)
                val recommended = TargetCatalog.recommendedTargets(listOf(detected.format))
                buildJsonObject {
                    put("fileId", id)
                    put("displayName", info.displayName)
                    put("extension", info.extension)
                    put("sizeBytes", info.sizeBytes)
                    put("sizeText", formatSize(info.sizeBytes))
                    put("detectedFormat", detected.format.name)
                    put("detectedLabel", detected.format.label)
                    put("detectedByContentHeader", detected.byContent)
                    put("recommendedPresetIds", buildJsonArray { recommended.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.id)) } })
                    put("compatiblePresetCount", compatible.size)
                    // Compact full list of compatible presets: "id: 短名" strings are tiny and avoid a second lookup
                    put("compatiblePresets", buildJsonArray {
                        compatible.take(70).forEach { p ->
                            add(kotlinx.serialization.json.JsonPrimitive("${p.id}（${p.shortName}·${p.label}）"))
                        }
                    })
                }
            }
        }
        return buildJsonObject {
            put("ok", true)
            put("files", buildJsonArray { fileObjects.forEach { add(it) } })
            if (missingIds.isNotEmpty()) {
                put("missingFileIds", buildJsonArray { missingIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            }
            put("hint", "compatiblePresets 已列出全部兼容预设（id（短名·中文名））。需要确认质量/码率等参数或多文件合一规则时，用 get_preset_schema 批量查这些 id 的 optionsNotes 与 multiFileBehavior。")
        }.toString()
    }

    override suspend fun detectSourceFormat(fileId: String): SourceFormat? {
        val entry = sessionFiles().firstOrNull { it.fileId == fileId } ?: return null
        return withContext(Dispatchers.IO) {
            InputInspector.inspectCached(appContext, entry.input).format
        }
    }

    override fun findTasksByIds(taskIds: List<String>): List<ConversionTask> {
        val set = taskIds.toSet()
        return TaskQueueRepository.tasks.value.filter { it.id in set }
    }

    override fun recentTasks(limit: Int): List<ConversionTask> = TaskQueueRepository.tasks.value.take(limit)

    override fun cancelTasks(taskIds: List<String>) {
        taskIds.forEach { id -> TaskQueueRepository.cancelTask(id) }
    }

    override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult {
        if (tasks.isEmpty()) {
            return EnvSubmitResult(
                payloadJson = """{"ok":false,"code":"NO_TASKS","message":"没有可提交的任务"}""",
                summary = "没有可提交的任务",
                taskIds = emptyList()
            )
        }
        val needsStorage = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            SettingsRepository.outputTreeUri.value.isNullOrBlank() &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needsStorage) {
            return EnvSubmitResult(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "STORAGE_PERMISSION_REQUIRED")
                    put("message", "当前 Android 版本写入公共目录需要存储权限。请提示用户手动确认一次转换以触发系统权限申请，或去设置中改自定义输出目录。")
                }.toString(),
                summary = "缺少存储权限，暂未提交任务",
                taskIds = emptyList()
            )
        }

        TaskQueueRepository.enqueue(tasks)
        val ids = tasks.map { it.id }
        val payload = buildJsonObject {
            put("ok", true)
            put("enqueuedCount", tasks.size)
            put("taskIds", buildJsonArray { ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            put("appliedTasks", JsonArray(tasks.map { TaskToolSupport.statusJson(it) }))
            put("message", "任务已进入后台队列。appliedTasks 里的 appliedOptions 是本次实际生效的默认/指定参数，向用户汇报参数时请以此为准。请接着调用 await_tasks 等待完成并获取产物与体积变化。")
        }.toString()
        return EnvSubmitResult(
            payloadJson = payload,
            summary = "已提交 ${tasks.size} 个转换任务到后台队列",
            taskIds = ids
        )
    }

    override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult {
        if (taskIds.isEmpty()) {
            return EnvAwaitResult("""{"ok":false,"code":"EMPTY_TASK_IDS","message":"taskIds 为空"}""", "未指定任务")
        }
        val distinctIds = taskIds.distinct()
        val finishedSnapshot = withTimeoutOrNull(timeoutMs.coerceIn(5_000L, 300_000L)) {
            TaskQueueRepository.tasks.first { list ->
                val map = list.associateBy { it.id }
                distinctIds.all { id -> map[id]?.let { !it.isActive } == true }
            }
        }
        val timedOut = finishedSnapshot == null
        val current = TaskQueueRepository.tasks.value.associateBy { it.id }
        val items = distinctIds.mapNotNull { current[it] }
        val okCount = items.count { it.status == JobStatus.SUCCEEDED }
        val failCount = items.count { it.status == JobStatus.FAILED }

        val taskJsons = items.map { t ->
            val mediaInfo = if (t.status == JobStatus.SUCCEEDED) probeOutputInfo(t) else null
            TaskToolSupport.statusJson(t, mediaInfo)
        }

        val payload = buildJsonObject {
            put("ok", true)
            put("allFinished", !timedOut && items.size == distinctIds.size)
            put("timedOut", timedOut)
            put("allSucceeded", !timedOut && items.size == distinctIds.size && okCount == items.size)
            put("succeededCount", okCount)
            put("failedCount", failCount)
            put("tasks", JsonArray(taskJsons))
            put(
                "hint",
                when {
                    timedOut -> "部分任务仍在后台执行。请告知用户任务继续在后台进行，之后可用 get_task_status 或让用户到「任务」页查看；不要反复频繁调用本工具，也不要交付未完成文件。"
                    failCount > 0 -> "部分任务失败，请根据 errorMessage 用通俗中文向用户解释失败原因，并给出下一步建议；不要对相同原因盲目重试。可用 deliver_files 只交付其中成功的任务。"
                    else -> "全部任务已完成。下一步请调用 deliver_files 传入要交付给用户的成功 taskIds（剔除中途失败重试的废任务），然后简要汇报实际生效参数与结果。若体积增大（如 GIF），结合 appliedOptions 解释原因并给出下次缩小建议（如降低 gifMaxDim 或 gifFps）。"
                }
            )
        }.toString()

        val summary = when {
            timedOut -> "任务仍在后台执行中（已完成 $okCount/${distinctIds.size}）"
            failCount > 0 -> "转换结束：成功 $okCount 个，失败 $failCount 个"
            else -> "全部 ${okCount} 个任务已完成"
        }
        return EnvAwaitResult(payload, summary)
    }

    private fun probeOutputInfo(task: ConversionTask): String? {
        val uriStr = task.outputUri ?: return null
        return runCatching {
            val uri = Uri.parse(uriStr)
            when (task.mode) {
                ConversionMode.IMAGE -> {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    if (opts.outWidth > 0 && opts.outHeight > 0) "尺寸 ${opts.outWidth}×${opts.outHeight} 像素" else null
                }
                ConversionMode.AUDIO, ConversionMode.AUDIO_TOOL, ConversionMode.VIDEO_TO_GIF, ConversionMode.GIF_TO_WEBP -> {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(appContext, uri)
                        val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        val bitrateBps = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                        buildString {
                            durMs?.let { append("时长 %.2f 秒".format(java.util.Locale.US, it / 1000.0)) }
                            bitrateBps?.takeIf { it > 0 }?.let {
                                if (isNotEmpty()) append("，")
                                append("平均码率约 ${it / 1000} kbps")
                            }
                        }.ifBlank { null }
                    } finally {
                        mmr.release()
                    }
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 0 -> "未知"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(java.util.Locale.US, bytes / 1024.0)
        else -> "%.2f MB".format(java.util.Locale.US, bytes / (1024.0 * 1024.0))
    }
}
