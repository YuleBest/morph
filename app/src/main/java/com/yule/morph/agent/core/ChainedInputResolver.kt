package com.yule.morph.agent.core

import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.JobStatus
import com.yule.morph.job.OutputFileHelper

data class ResolvedInputRef(
    val ref: String,
    val inputs: List<InputFileInfo> = emptyList(),
    val error: String? = null
)

/**
 * Resolves mixed input references for Agent tools:
 * - session attachment ids: "f1", "f2"
 * - succeeded task ids: "<taskId>" (expands to ALL its output files in order)
 * - specific task output index: "<taskId>:2" (1-based output index)
 */
object ChainedInputResolver {
    fun resolve(
        refs: List<String>,
        sessionFiles: List<SessionFileEntry>,
        tasks: List<ConversionTask>
    ): List<ResolvedInputRef> {
        val sessionMap = sessionFiles.associateBy { it.fileId }
        val taskMap = tasks.associateBy { it.id }
        return refs.map { rawRef ->
            val ref = rawRef.trim()
            sessionMap[ref]?.let { entry ->
                return@map ResolvedInputRef(ref = ref, inputs = listOf(entry.input))
            }
            val colon = ref.lastIndexOf(':')
            val taskIdPart = if (colon > 0) ref.substring(0, colon) else ref
            val indexSuffix = if (colon > 0) ref.substring(colon + 1) else null

            val task = taskMap[taskIdPart]
            if (task == null) {
                val extra = if (colon > 0 && indexSuffix != null && indexSuffix.all { it.isDigit() }) {
                    "（任务 $taskIdPart 也未找到）"
                } else ""
                ResolvedInputRef(
                    ref = ref,
                    error = "文件引用 $ref 不在当前会话附件中，也不是已知的任务 ID$extra。支持 f1 等会话附件编号、已完成任务 taskId（取全部产物）或 taskId:序号。"
                )
            } else if (task.status != JobStatus.SUCCEEDED) {
                ResolvedInputRef(
                    ref = ref,
                    error = "任务产物 $taskIdPart 尚未成功完成（当前状态 ${task.status.name}${task.errorMessage?.let { "：$it" } ?: ""}）。请先调用 await_tasks 等待完成并确认状态为 SUCCEEDED，再把 taskId 作为下一步输入。"
                )
            } else {
                val entries = OutputFileHelper.taskOutputEntries(task)
                val allInputs = entries.map { e -> InputFileInfo(uri = e.uri, displayName = e.name, sizeBytes = e.sizeBytes) }
                if (allInputs.isEmpty() || allInputs.all { it.uri.isBlank() }) {
                    ResolvedInputRef(ref = ref, error = "任务 $taskIdPart 没有可读取的产物 URI，无法作为下一步输入")
                } else if (indexSuffix != null) {
                    val idx = indexSuffix.toIntOrNull()
                    if (idx == null || idx !in 1..allInputs.size) {
                        ResolvedInputRef(
                            ref = ref,
                            error = "产物序号超出范围：$ref。该任务共有 ${allInputs.size} 个产物，序号从 1 开始（例如 ${task.id}:1 表示第一个产物）。"
                        )
                    } else {
                        ResolvedInputRef(ref = ref, inputs = listOf(allInputs[idx - 1]))
                    }
                } else {
                    ResolvedInputRef(ref = ref, inputs = allInputs)
                }
            }
        }
    }
}
