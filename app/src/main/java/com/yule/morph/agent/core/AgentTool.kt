package com.yule.morph.agent.core

import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputFileInfo
import kotlinx.serialization.json.JsonObject

data class ToolOutput(
    val payloadJson: String, // JSON string returned to the model as role=tool content
    val summary: String, // concise human-readable summary shown in chat UI card
    val taskIds: List<String> = emptyList()
)

data class SessionFileEntry(
    val fileId: String,
    val input: InputFileInfo,
    val knownFormat: String? = null
)

data class EnvSubmitResult(
    val payloadJson: String,
    val summary: String,
    val taskIds: List<String>
)

data class EnvAwaitResult(
    val payloadJson: String,
    val summary: String
)

/** Tool names that perform network requests (exchange rates via Frankfurter). */
val NETWORK_TOOL_NAMES: Set<String> = setOf("exchange_rate")

/** Fine-grained per-tool permission policy configured by the user. */
enum class ToolPermissionMode { ALLOW, ASK, DENY }

data class RenameFileResult(
    val ok: Boolean,
    val oldName: String = "",
    val newName: String = "",
    val oldUri: String = "",
    val newUri: String = "",
    val taskId: String? = null,
    val sizeBytes: Long = -1L,
    val code: String = "",
    val message: String = ""
)

/**
 * Bridge from pure/JVM tool logic to Android file inspection, conversion queue and task progress.
 */
interface AgentToolEnv {
    fun sessionFiles(): List<SessionFileEntry>
    suspend fun inspectFilesJson(fileIds: List<String>): String
    suspend fun detectSourceFormat(fileId: String): SourceFormat?

    suspend fun resolveInputRefs(refs: List<String>): List<ResolvedInputRef> =
        ChainedInputResolver.resolve(refs, sessionFiles(), emptyList())

    suspend fun detectInputFormat(input: InputFileInfo, refKey: String): SourceFormat? =
        detectSourceFormat(refKey)
    fun findTasksByIds(taskIds: List<String>): List<ConversionTask> = emptyList()
    fun recentTasks(limit: Int): List<ConversionTask> = emptyList()
    fun cancelTasks(taskIds: List<String>) = Unit
    suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult
    suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult

    /** Renames a generated task output file on disk / MediaStore and updates task records. */
    suspend fun renameDeliveredFile(ref: String, newName: String): RenameFileResult = RenameFileResult(
        ok = false,
        code = "UNSUPPORTED",
        message = "当前环境不支持重命名交付文件"
    )
}

interface AgentTool {
    val name: String
    val description: String
    val systemPromptHint: String get() = ""
    val alwaysRequiresUserInteraction: Boolean get() = false
    val isNetworkTool: Boolean get() = name in NETWORK_TOOL_NAMES

    fun parametersSchema(): JsonObject
    fun spec(): ToolSpec = ToolSpec(name = name, description = description, parameters = parametersSchema().toString())
    fun needsApproval(arguments: JsonObject): Boolean = false
    suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput
}
