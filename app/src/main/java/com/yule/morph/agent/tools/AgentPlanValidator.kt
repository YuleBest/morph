package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.conversion.TargetPreset
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.ConversionTaskFactory
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.PresetOptionsSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class PlanValidationResult(
    val valid: Boolean,
    val tasks: List<ConversionTask>,
    val summaryText: String,
    val errors: List<String>,
    val adjustments: List<String>
)

class AgentPlanValidator(private val env: AgentToolEnv) {

    suspend fun validate(jobs: JsonArray): PlanValidationResult {
        val errors = mutableListOf<String>()
        val adjustments = mutableListOf<String>()
        val tasks = mutableListOf<ConversionTask>()
        val summaryLines = mutableListOf<String>()

        if (jobs.isEmpty()) {
            errors += "没有需要执行的任务项（jobs 不能为空）"
        }

        for (element in jobs) {
            if (element !is JsonObject) {
                errors += "任务项格式不正确：jobs 中每一项必须是 JSON 对象"
                continue
            }
            val beforeErrors = errors.size
            val presetId = (element["presetId"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (presetId.isEmpty()) {
                errors += "任务项缺少 presetId"
                continue
            }
            val preset = TargetCatalog.byId(presetId)
            if (preset == null) {
                val suggestions = TargetCatalog.search(presetId).take(5).map { it.id }
                val suffix = if (suggestions.isNotEmpty()) "（建议：${suggestions.joinToString("、")}）" else ""
                errors += "未知预设：$presetId$suffix"
                continue
            }

            val rawIds = mutableListOf<String>()
            val fileIdsEl = element["fileIds"]
            if (fileIdsEl is JsonArray) {
                for (el in fileIdsEl) {
                    val id = (el as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (id.isNotEmpty()) rawIds += id
                }
            } else {
                val singleId = (element["fileId"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (singleId.isNotEmpty()) rawIds += singleId
            }
            val distinctIds = rawIds.distinct()
            if (rawIds.size != distinctIds.size) {
                adjustments += "已去除重复选择的文件编号"
            }

            if (distinctIds.isEmpty()) {
                errors += "预设 $presetId 未指定输入文件 fileIds"
            }

            val resolvedRefs = if (distinctIds.isNotEmpty()) env.resolveInputRefs(distinctIds).associateBy { it.ref } else emptyMap()
            val expandedInputs = mutableListOf<InputFileInfo>()
            for (id in distinctIds) {
                val r = resolvedRefs[id]
                if (r == null || r.error != null) {
                    errors += (r?.error ?: "文件编号 $id 不在当前会话附件中，也不是可识别的已完成任务产物引用")
                } else {
                    expandedInputs += r.inputs
                }
            }
            val dedupedInputs = expandedInputs.distinctBy { it.uri }
            if (dedupedInputs.size != expandedInputs.size) {
                adjustments += "已去除同一组内重复指向同一产物的引用"
            }
            val inputs = dedupedInputs

            val reportedIncompatible = mutableSetOf<String>()
            for ((infoIdx, info) in inputs.withIndex()) {
                val detected = env.detectInputFormat(info, distinctIds.getOrElse(infoIdx) { info.displayName })
                    ?: SourceFormat.forExtension(info.extension)
                    ?: SourceFormat.UNKNOWN
                if (!TargetCatalog.isCompatible(preset, detected) && reportedIncompatible.add(info.uri)) {
                    val alternatives = TargetCatalog.compatibleTargets(detected).take(8)
                    val altText = if (alternatives.isEmpty()) {
                        "无直接兼容预设，可先解压或转换中间格式"
                    } else {
                        alternatives.joinToString("、") { "${it.id}(${it.shortName})" }
                    }
                    errors += "文件「${info.displayName}」（识别为 ${detected.label}）不支持直接转为「${preset.label}」，可尝试的兼容目标：$altText"
                }
            }

            val minInputs = PresetOptionsSpec.minInputCount(preset)
            if (distinctIds.isNotEmpty() && inputs.size < minInputs) {
                if (preset.id == "img_gif") {
                    errors += "合成 GIF 至少需要 $minInputs 张图片，当前只有 ${inputs.size} 张"
                } else {
                    errors += "「${preset.label}」至少需要 $minInputs 个文件，当前只有 ${inputs.size} 个"
                }
            }

            val rawOptions = (element["options"] as? JsonObject) ?: JsonObject(emptyMap<String, JsonElement>())
            val ov = PresetOptionsSpec.validate(preset, rawOptions)
            ov.errors.forEach { errors += "[${preset.id}] $it" }
            ov.adjustments.forEach { adjustments += "${preset.id}: $it" }

            if (errors.size == beforeErrors) {
                val outputBaseNameOverride = (element["outputBaseName"] as? JsonPrimitive)
                    ?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                val created = runCatching {
                    ConversionTaskFactory.createTasks(
                        preset = preset,
                        inputs = inputs,
                        options = ov.options,
                        outputBaseNameOverride = outputBaseNameOverride
                    )
                }.getOrElse { e ->
                    errors += "预设 ${preset.id} 构建任务失败：${e.message ?: "未知错误"}"
                    emptyList()
                }
                if (errors.size == beforeErrors && created.isNotEmpty()) {
                    tasks += created
                    summaryLines += buildSummaryLine(preset, inputs, rawOptions, created.first().outputBaseName)
                }
            }
        }

        val lines = mutableListOf<String>()
        lines += summaryLines.take(10)
        if (summaryLines.size > 10) lines += "…等共 ${summaryLines.size} 组任务"
        if (tasks.isNotEmpty()) {
            lines += "共将创建 ${tasks.size} 个后台转换任务，完成后交付产物。"
        }
        if (adjustments.isNotEmpty()) {
            lines += "参数调整：" + adjustments.take(5).joinToString("；")
        }
        if (errors.isNotEmpty()) {
            lines += "发现 ${errors.size} 个问题需要修正："
            errors.take(5).forEach { lines += "✗ $it" }
            if (errors.size > 5) lines += "…等共 ${errors.size} 个问题"
        }
        val summaryText = lines.joinToString("\n").ifBlank { "没有可执行的转换任务" }

        return PlanValidationResult(
            valid = errors.isEmpty(),
            tasks = tasks.toList(),
            summaryText = summaryText,
            errors = errors.toList(),
            adjustments = adjustments.toList()
        )
    }

    private fun buildSummaryLine(
        preset: TargetPreset,
        inputs: List<InputFileInfo>,
        rawOptions: JsonObject,
        outputBaseName: String
    ): String {
        val fileDesc = if (inputs.size <= 2) {
            inputs.joinToString("、") { it.displayName }
        } else {
            inputs.take(2).joinToString("、") { it.displayName } + " 等 ${inputs.size} 个文件"
        }
        val combineSuffix = if (preset.combineInputs) "（合并为 1 个输出）" else ""
        val relevant = PresetOptionsSpec.relevantKeys(preset)
        val optionPairs = rawOptions.entries
            .filter { it.key in relevant }
            .joinToString(", ") { "${it.key}=${it.value}" }
        val optionSuffix = if (optionPairs.isNotEmpty()) {
            val clipped = if (optionPairs.length > 120) optionPairs.take(120) + "…" else optionPairs
            "（参数：$clipped）"
        } else {
            ""
        }
        return "• $fileDesc → ${preset.label}$combineSuffix$optionSuffix（输出：$outputBaseName）"
    }

    companion object {
        /**
         * Extracts jobs from tool arguments: prefers the "jobs" JsonArray, falls back to wrapping
         * arguments itself when it is a single-job object carrying a top-level "presetId".
         */
        fun extractJobs(arguments: JsonObject): JsonArray {
            val jobs = arguments["jobs"]
            if (jobs is JsonArray) return jobs
            if (arguments.containsKey("presetId")) {
                return JsonArray(listOf(arguments))
            }
            return JsonArray(emptyList<JsonElement>())
        }
    }
}
