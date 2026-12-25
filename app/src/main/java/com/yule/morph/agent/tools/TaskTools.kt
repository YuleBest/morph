package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.job.AudioParams
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.FileActions
import com.yule.morph.job.JobStatus
import com.yule.morph.job.formatFilterTag
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Pure JVM helpers describing the exact effective parameters of an enqueued ConversionTask. */
object TaskToolSupport {
    fun appliedOptionsObject(task: ConversionTask): JsonObject = buildJsonObject {
        when (task.mode) {
            ConversionMode.AUDIO -> {
                val ap = task.audioParams ?: AudioParams()
                put("format", ap.format.shortName)
                if (ap.format.supportsBitrate) put("bitrate", ap.effectiveBitrate ?: "默认")
                put("sampleRate", ap.sampleRate?.toString() ?: "保持原采样率")
                put("channels", ap.channels?.toString() ?: "保持原声道")
            }
            ConversionMode.IMAGE -> {
                val ip = task.imageParams
                put("format", ip?.format?.shortName ?: "JPG")
                if (ip?.format?.supportsQuality != false) put("quality", ip?.quality ?: 90)
                put("maxDimension", ip?.maxDimension?.toString() ?: "不缩放保持原尺寸")
            }
            ConversionMode.IMAGES_TO_GIF, ConversionMode.GIF_TO_WEBP, ConversionMode.GIF_TO_APNG -> {
                val gp = task.gifParams
                put("maxDimension", gp?.maxDimension?.toString() ?: "原尺寸")
                put("fps", gp?.fps ?: 12)
                if (task.mode != ConversionMode.GIF_TO_APNG) put("loop", gp?.loopForever ?: true)
            }
            ConversionMode.VIDEO_TO_GIF -> {
                put("maxDimension", task.videoParams?.maxDimension?.toString() ?: task.gifParams?.maxDimension?.toString() ?: "480")
                put("fps", task.videoParams?.fps ?: task.gifParams?.fps ?: 10)
            }
            ConversionMode.IMAGES_TO_PDF -> {
                put("a4Page", task.pdfParams?.a4Page ?: true)
                put("marginPreset", when (task.pdfParams?.marginPreset ?: 1) { 0 -> "无边距"; 1 -> "窄边距"; else -> "宽边距" })
            }
            ConversionMode.PDF_TO_IMAGES -> {
                put("pageRange", task.pdfParams?.pageRange?.ifBlank { "全部页" } ?: "全部页")
                put("renderWidthPx", task.pdfParams?.renderWidthPx ?: 1440)
                put("format", if (task.pdfParams?.jpgOutput == true || task.targetToken == "jpg") "JPG" else "PNG")
            }
            ConversionMode.PDF_EXTRACT -> put("pageRange", task.pdfParams?.pageRange?.ifBlank { "全部页" } ?: "全部页")
            ConversionMode.PDF_ROTATE -> put("rotationDegrees", task.pdfParams?.rotationDegrees ?: 90)
            ConversionMode.PDF_SPLIT -> put("pagesPerPart", task.pdfParams?.splitPages ?: 1)
            ConversionMode.SUBTITLE -> {
                put("format", (task.targetToken ?: "srt").uppercase())
                put("stripTags", task.subtitleParams?.stripTags ?: true)
                put("fps", task.subtitleParams?.fps ?: 25.0)
            }
            ConversionMode.AUDIO_TOOL -> {
                put("tool", task.targetToken ?: "")
                task.audioToolParams?.let { at ->
                    when (task.targetToken) {
                        "speed_m4a" -> put("speed", at.speed)
                        "trim_m4a" -> { put("start", at.startTime); put("end", at.endTime.ifBlank { "末尾" }) }
                        "gain_m4a" -> put("gainDb", at.gainDb)
                        "fade_m4a" -> { put("fadeInSec", at.fadeInSec); put("fadeOutSec", at.fadeOutSec) }
                    }
                }
            }
            ConversionMode.QR -> {
                put("mode", if (task.targetToken == "qr_txt") "识码" else "生成二维码")
                if (task.qrText.isNotBlank()) put("qrTextLength", task.qrText.length)
            }
            else -> {
                task.targetToken?.let { put("targetToken", it) }
            }
        }
    }

    fun appliedOptionsText(task: ConversionTask): String {
        val o = appliedOptionsObject(task)
        return o.entries.joinToString("，") { (k, v) -> "$k=${(v as? JsonPrimitive)?.contentOrNull ?: v.toString()}" }
    }

    fun effectiveOutputSize(task: ConversionTask): Long? =
        if (task.outputFiles.isNotEmpty()) task.outputFiles.sumOf { it.sizeBytes.coerceAtLeast(0L) } else task.outputSizeBytes

    fun sizeChangeText(task: ConversionTask): String? {
        val outSize = effectiveOutputSize(task) ?: return null
        if (task.mode == com.yule.morph.job.ConversionMode.ARCHIVE_EXTRACT || outSize <= 0) return null
        val inSizes = task.inputs.map { it.sizeBytes }.filter { it > 0 }
        if (inSizes.isEmpty() || task.mode in setOf(ConversionMode.ARCHIVE_PACK, ConversionMode.PDF_SPLIT)) return null
        val totalIn = inSizes.sum()
        if (totalIn <= 0) return null
        val ratioPct = ((outSize.toDouble() - totalIn.toDouble()) / totalIn.toDouble() * 100.0)
        val absPct = kotlin.math.abs(ratioPct).let { kotlin.math.round(it * 10) / 10.0 }
        val dir = if (ratioPct > 0) "增大" else if (ratioPct < 0) "缩小" else "持平"
        return "输入合计 ${FileActions.formatBytes(totalIn)} → 输出 ${FileActions.formatBytes(outSize)}（体积$dir $absPct%）"
    }

    fun statusJson(task: ConversionTask, extraMediaSummary: String? = null): JsonObject = buildJsonObject {
        put("taskId", task.id)
        put("outputName", task.outputBaseName)
        put("format", task.formatFilterTag())
        put("status", task.status.name)
        put("statusLabel", when (task.status) {
            JobStatus.QUEUED -> "排队中"
            JobStatus.RUNNING -> if (task.indeterminate) "运行中（不确定进度）" else "运行中 ${(task.progress * 100).toInt()}%"
            JobStatus.SUCCEEDED -> "已完成"
            JobStatus.FAILED -> "失败"
            JobStatus.CANCELLED -> "已取消"
        })
        put("progressPercent", (task.progress * 100).toInt())
        put("inputCount", task.inputs.size)
        put("appliedOptions", appliedOptionsObject(task))
        put("appliedOptionsText", appliedOptionsText(task))
        sizeChangeText(task)?.let { put("sizeChange", it) }
        extraMediaSummary?.takeIf { it.isNotBlank() }?.let { put("outputMediaInfo", it) }
        task.outputDisplayPath?.let { put("outputDisplayPath", it) }
        effectiveOutputSize(task)?.let { put("outputSizeBytes", it) }
        task.errorMessage?.let { put("errorMessage", it) }
        if (task.status == JobStatus.SUCCEEDED) {
            val outs = com.yule.morph.agent.core.ChainedInputResolver.resolve(
                listOf(task.id), emptyList(), listOf(task)
            ).firstOrNull()?.inputs.orEmpty()
            if (outs.isNotEmpty()) {
                put("taskInputRef", task.id)
                put("outputFileRefs", buildJsonArray {
                    outs.forEachIndexed { idx, o ->
                        add(buildJsonObject {
                            put("ref", if (outs.size == 1) task.id else "${task.id}:${idx + 1}")
                            put("name", o.displayName)
                            put("sizeBytes", o.sizeBytes)
                        })
                    }
                })
                put("chainHint", "将 taskInputRef 或 outputFileRefs 中的 ref 放进下一步 submit_conversion_jobs 的 fileIds，即可把本任务产物直接作为下一阶段输入（无需用户重新选文件）。")
            }
        }
    }
}

class GetTaskStatusTool : AgentTool {
    override val name: String = "get_task_status"
    override val description: String =
        "查询转换任务的实时状态、进度、实际生效参数与产物信息。传入 taskIds 按 ID 精确查询；当用户问「刚才那个转好了没」或不记得 taskIds 时，" +
            "taskIds 传空数组 [] 即可返回当前活跃任务与最近任务列表（最多 12 条）。只查询不会修改任务。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("taskIds", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put("description", "要查询的任务 ID 列表；传空数组查询最近/活跃任务")
            })
        })
    }

    override fun needsApproval(arguments: JsonObject): Boolean = false

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val ids = com.yule.morph.job.PresetOptionsSpec.rawStringArray(arguments["taskIds"]).distinct()
        val tasks = if (ids.isEmpty()) env.recentTasks(12) else ids.mapNotNull { id -> env.findTasksByIds(listOf(id)).firstOrNull { it.id == id } }
        val listJson = JsonArray(tasks.map { TaskToolSupport.statusJson(it) })
        val payload = buildJsonObject {
            put("ok", true)
            put("count", tasks.size)
            put("tasks", listJson)
            if (tasks.isEmpty()) put("message", "没有找到匹配的任务（如果刚提交可能尚未刷新，可用 await_tasks 或稍后再查）")
        }.toString()
        val activeCount = tasks.count { it.isActive }
        return ToolOutput(
            payloadJson = payload,
            summary = if (tasks.isEmpty()) "未查到相关任务" else "共 ${tasks.size} 个任务（进行中 $activeCount 个）",
            taskIds = tasks.map { it.id }
        )
    }
}

class CancelTasksTool : AgentTool {
    override val name: String = "cancel_tasks"
    override val description: String =
        "按 taskIds 立即取消正在排队或正在运行的后台转换任务（强杀对应子进程并标记为已取消，用户之后可在任务页重试）。" +
            "只有在用户明确要求取消、停止或撤销这些任务时才调用；不要随意取消用户其他不相关的任务。调用前可先 get_task_status 确认要取消的对象。"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("taskIds", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put("description", "要取消的任务 ID 列表")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("taskIds")) })
    }

    override fun needsApproval(arguments: JsonObject): Boolean = false

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val ids = com.yule.morph.job.PresetOptionsSpec.rawStringArray(arguments["taskIds"]).distinct()
        if (ids.isEmpty()) {
            return ToolOutput(
                payloadJson = buildJsonObject { put("ok", false); put("code", "EMPTY_TASK_IDS"); put("message", "taskIds 不能为空，请先确认要取消的任务 ID") }.toString(),
                summary = "未指定取消任务"
            )
        }
        val before = ids.mapNotNull { id -> env.findTasksByIds(listOf(id)).firstOrNull { it.id == id } }
        val activeTargets = before.filter { it.isActive }
        if (activeTargets.isNotEmpty()) env.cancelTasks(activeTargets.map { it.id })

        val tasksJson = JsonArray(before.map { TaskToolSupport.statusJson(it) })
        val payload = buildJsonObject {
            put("ok", true)
            put("requestedCancelCount", activeTargets.size)
            put("requestedCancelTaskIds", buildJsonArray { activeTargets.forEach { add(JsonPrimitive(it.id)) } })
            put("snapshotTasks", tasksJson)
            put("message", if (activeTargets.isEmpty()) "这些任务当前不在排队或运行中（可能已结束或 ID 不存在），未执行取消" else "已对 ${activeTargets.size} 个活跃任务发出取消指令（界面与任务状态会立即更新为已取消）")
        }.toString()
        return ToolOutput(
            payloadJson = payload,
            summary = if (activeTargets.isEmpty()) "没有正在运行的匹配任务可取消" else "已请求取消 ${activeTargets.size} 个进行中的任务",
            taskIds = before.map { it.id }
        )
    }
}
