package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import kotlinx.serialization.json.buildJsonArray
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.job.JobStatus
import com.yule.morph.job.PresetOptionsSpec
import com.yule.morph.job.formatFilterTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

private val deliveryJson = Json { ignoreUnknownKeys = true }

/**
 * Lets the model explicitly mark which completed files are delivered to the user.
 * The chat UI renders a consolidated delivery tray at the bottom of the conversation once the turn finishes.
 */
class DeliverFilesTool : AgentTool {
    override val name: String = "deliver_files"

    override val description: String =
        "正式向用户交付文件。当后台转换任务已完成（SUCCEEDED）并准备交给用户结果时调用。" +
            "传入最终要交付给用户的 taskIds（来自 submit_conversion_jobs 或 await_tasks 返回的真实任务 ID），可附一句交付说明 note。" +
            "被标记的文件会在对话结束后集中显示在聊天最底部的交付托盘里（带打开/分享按钮）。" +
            "只交付用户要的成功产物；失败的中间任务、重试淘汰的旧任务不要放进去。纯文字/换算问答没有文件时不要调用。"

    override val systemPromptHint: String =
        "文件转换完成后用 deliver_files 标记最终成功任务的 taskIds 交付给用户；交付物会在对话最底部托盘展示"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("taskIds", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put("description", "已成功完成的任务 ID 列表（必须是 SUCCEEDED 状态），可包含多个任务")
            })
            put("fileIds", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put("description", "可选：需要直接回传给用户的会话原始附件编号（如 f1）。一般只用于用户明确要回原文件时")
            })
            put("note", buildJsonObject {
                put("type", "string")
                put("description", "可选：简短交付备注，展示在交付托盘顶部，例如「两张图都已转为 WebP，体积更小」")
            })
        })
    }

    override fun needsApproval(arguments: JsonObject): Boolean = false

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val taskIds = PresetOptionsSpec.rawStringArray(arguments["taskIds"]).distinct()
        val fileIds = PresetOptionsSpec.rawStringArray(arguments["fileIds"]).distinct()
        val note = (arguments["note"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

        if (taskIds.isEmpty() && fileIds.isEmpty()) {
            return ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "EMPTY_DELIVERY")
                    put("message", "taskIds 和 fileIds 不能都为空。请传入 await_tasks 返回的成功任务 taskIds。")
                }.toString(),
                summary = "未标记任何交付文件"
            )
        }

        val foundTasks = env.findTasksByIds(taskIds).associateBy { it.id }
        val deliverableTasks = taskIds.mapNotNull { id ->
            val t = foundTasks[id]
            if (t != null && t.status == JobStatus.SUCCEEDED) t else null
        }
        val rejectedTasks = taskIds.mapNotNull { id ->
            val t = foundTasks[id]
            when {
                t == null -> buildJsonObject { put("taskId", id); put("reason", "未找到该 taskId，禁止交付编造或未知 ID") }
                t.status != JobStatus.SUCCEEDED -> buildJsonObject {
                    put("taskId", id)
                    put("reason", "当前状态为 ${t.status.name}，只有 SUCCEEDED 的任务才能交付；${t.errorMessage ?: ""}")
                }
                else -> null
            }
        }

        val sessionMap = env.sessionFiles().associateBy { it.fileId }
        val deliverableFiles = fileIds.mapNotNull { fid -> sessionMap[fid]?.let { fid to it.input } }
        val rejectedFiles = fileIds.mapNotNull { fid -> if (sessionMap[fid] == null) fid else null }

        if (deliverableTasks.isEmpty() && deliverableFiles.isEmpty()) {
            val detail = buildString {
                rejectedTasks.take(3).forEach { appendLine((it as JsonObject)["reason"]?.jsonPrimitive?.contentOrNull ?: "任务不可交付") }
                if (rejectedFiles.isNotEmpty()) appendLine("未知附件编号：${rejectedFiles.joinToString(",")}")
                append("若任务仍在后台运行请先调用 await_tasks 等待完成；若任务失败请向用户说明原因或换方案重试，不要交付未成功的任务。")
            }
            return ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "NO_SUCCEEDED_TASKS")
                    put("message", detail)
                    put("rejectedTasks", JsonArray(rejectedTasks))
                }.toString(),
                summary = "交付被拒绝：没有已成功的任务"
            )
        }

        val entries = mutableListOf<JsonObject>()
        deliverableTasks.forEach { t ->
            entries.add(
                buildJsonObject {
                    put("kind", "task")
                    put("taskId", t.id)
                    put("name", t.outputBaseName)
                    put("format", t.formatFilterTag())
                    put("path", t.outputDisplayPath ?: "")
                    put("sizeBytes", t.outputSizeBytes ?: -1L)
                    put("uri", t.outputUri ?: "")
                }
            )
        }
        deliverableFiles.forEach { (fid, info) ->
            entries.add(
                buildJsonObject {
                    put("kind", "file")
                    put("fileId", fid)
                    put("name", info.displayName)
                    put("format", info.extension.uppercase())
                    put("path", info.displayName)
                    put("sizeBytes", info.sizeBytes)
                    put("uri", info.uri)
                }
            )
        }

        val payload = buildJsonObject {
            put("ok", true)
            put("count", entries.size)
            put("note", note)
            put("deliveries", JsonArray(entries))
            if (rejectedTasks.isNotEmpty()) put("rejectedTasks", JsonArray(rejectedTasks))
            put("message", "已标记交付，文件将在对话最底部的交付托盘展示。请用一两句话总结交付内容并提醒用户查看对话底部的交付文件卡（可直接打开或分享），不要让用户往上翻找上面的工具卡片。")
        }.toString()

        return ToolOutput(
            payloadJson = payload,
            summary = "已标记 ${entries.size} 个文件交付（展示在对话底部）"
        )
    }
}

data class DeliveryUiItem(
    val kind: String,
    val refId: String,
    val name: String,
    val format: String,
    val path: String,
    val sizeBytes: Long,
    val uri: String
)

data class SessionDeliveryState(
    val items: List<DeliveryUiItem>,
    val note: String,
    val sourceMessageId: String
)

/** Reads the most recent successful deliver_files call from persisted messages (no schema migration needed). */
fun findLatestDelivery(messages: List<ChatMessage>): SessionDeliveryState? {
    // Only inspect the latest turn (messages after the last user prompt). Starting a new turn clears the previous tray.
    val lastUserIdx = messages.indexOfLast { it.role == com.yule.morph.agent.core.MessageRole.USER && !it.isInternal }
    val startIdx = (lastUserIdx + 1).coerceIn(0, messages.size)
    val segment = if (startIdx < messages.size) messages.subList(startIdx, messages.size).asReversed() else emptyList()
    for (msg in segment) {
        val part = msg.toolParts.lastOrNull { it.toolName == "deliver_files" && it.isSettled } ?: continue
        val outStr = part.outputJson ?: continue
        val root = runCatching { deliveryJson.parseToJsonElement(outStr) as? JsonObject }.getOrNull() ?: continue
        if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) continue
        val arr = root["deliveries"] as? JsonArray ?: continue
        val items = arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val kind = o["kind"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val refId = (if (kind == "task") o["taskId"] else o["fileId"])?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val uri = o["uri"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (uri.isBlank()) return@mapNotNull null
            DeliveryUiItem(
                kind = kind,
                refId = refId,
                name = o["name"]?.jsonPrimitive?.contentOrNull ?: "文件",
                format = o["format"]?.jsonPrimitive?.contentOrNull ?: "",
                path = o["path"]?.jsonPrimitive?.contentOrNull ?: "",
                sizeBytes = o["sizeBytes"]?.jsonPrimitive?.longOrNull ?: -1L,
                uri = uri
            )
        }
        if (items.isNotEmpty()) {
            return SessionDeliveryState(
                items = items,
                note = root["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                sourceMessageId = msg.id
            )
        }
    }
    return null
}

/** Propagates successful rename_delivered_file results into earlier deliver_files payloads so trays stay consistent. */
fun applyDeliveryRenames(messages: List<ChatMessage>): List<ChatMessage> {
    data class Ren(val newUri: String, val newName: String, val taskId: String?)
    val renamesByOldUri = mutableMapOf<String, Ren>()
    for (m in messages) {
        for (part in m.toolParts) {
            if (part.toolName != "rename_delivered_file" || !part.isSettled) continue
            val root = runCatching { deliveryJson.parseToJsonElement(part.outputJson.orEmpty()) as? JsonObject }.getOrNull() ?: continue
            if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) continue
            val oldUri = root["oldUri"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val newUri = root["uri"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val newName = root["newName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val taskId = root["taskId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            if (oldUri.isNotBlank() && newUri.isNotBlank() && newName.isNotBlank()) {
                renamesByOldUri[oldUri] = Ren(newUri, newName, taskId)
            }
        }
    }
    if (renamesByOldUri.isEmpty()) return messages
    var changed = false
    val out = messages.map { msg ->
        var msgChanged = false
        val newParts = msg.parts.map { part ->
            if (part !is ChatPart.Tool || part.toolName != "deliver_files" || !part.isSettled) return@map part
            val root = runCatching { deliveryJson.parseToJsonElement(part.outputJson.orEmpty()) as? JsonObject }.getOrNull() ?: return@map part
            val arr = root["deliveries"] as? JsonArray ?: return@map part
            var arrChanged = false
            val newArr = JsonArray(arr.map { el ->
                val obj = el as? JsonObject ?: return@map el
                val uri = obj["uri"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val ren = renamesByOldUri[uri] ?: return@map obj
                arrChanged = true
                val oldPath = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val newPath = oldPath.substringBeforeLast('/', "").let { dir -> if (dir.isBlank()) ren.newName else "$dir/${ren.newName}" }
                val newExt = ren.newName.substringAfterLast('.', "").uppercase()
                buildJsonObject {
                    obj.forEach { (k, v) -> put(k, v) }
                    put("uri", ren.newUri)
                    put("name", ren.newName)
                    put("path", newPath)
                    if (newExt.isNotBlank()) put("format", newExt)
                }
            })
            if (!arrChanged) part else {
                msgChanged = true
                part.copy(outputJson = JsonObject(root + ("deliveries" to newArr)).toString())
            }
        }
        if (msgChanged) { changed = true; msg.copy(parts = newParts) } else msg
    }
    return if (changed) out else messages
}
