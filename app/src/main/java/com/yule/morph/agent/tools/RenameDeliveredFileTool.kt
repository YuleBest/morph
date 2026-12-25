package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ToolOutput
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Lets the model rename generated task output files (governed by tool permissions like any other tool). */
class RenameDeliveredFileTool : AgentTool {
    override val name: String = "rename_delivered_file"

    override val description: String =
        "重命名已生成的任务交付产物文件名（保留原扩展名，同时更新底层文件和交付记录）。" +
            "ref 传 deliver_files 返回中的 uri（最准确），或任务 taskId（多产物任务可用 taskId:序号，序号从 1 开始）。" +
            "newName 传新文件名（可不带扩展名）。不要用于重命名用户原始上传的附件。"

    override val systemPromptHint: String =
        "用户要求修改交付文件名时调用 rename_delivered_file（ref 传产物 uri 或 taskId，newName 传新文件名）；改名成功后若底部交付托盘尚未刷新，可再次调用 deliver_files 交付该任务"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("ref", buildJsonObject {
                put("type", "string")
                put("description", "目标产物定位：deliver_files 返回的 uri、taskId 或 taskId:序号")
            })
            put("newName", buildJsonObject {
                put("type", "string")
                put("description", "新文件名（可省略扩展名，会自动保留原扩展名）")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("ref")); add(JsonPrimitive("newName")) })
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val ref = (arguments["ref"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val newName = (arguments["newName"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (ref.isEmpty() || newName.isEmpty()) {
            return ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "INVALID_ARGUMENT")
                    put("message", "ref 与 newName 均不能为空")
                }.toString(),
                summary = "重命名参数为空"
            )
        }
        val res = env.renameDeliveredFile(ref, newName)
        val payload = buildJsonObject {
            put("ok", res.ok)
            if (!res.ok) put("code", res.code.ifBlank { "RENAME_FAILED" })
            if (res.oldName.isNotBlank()) put("oldName", res.oldName)
            if (res.newName.isNotBlank()) put("newName", res.newName)
            if (res.oldUri.isNotBlank()) put("oldUri", res.oldUri)
            if (res.newUri.isNotBlank()) put("uri", res.newUri)
            res.taskId?.let { put("taskId", it) }
            if (res.sizeBytes >= 0) put("sizeBytes", res.sizeBytes)
            put(
                "message",
                if (res.ok) {
                    "已将「${res.oldName}」重命名为「${res.newName}」，底层文件与任务记录已同步更新。"
                } else {
                    "重命名失败：${res.message.ifBlank { "未知原因" }}"
                }
            )
        }.toString()
        return ToolOutput(
            payloadJson = payload,
            summary = if (res.ok) "已重命名为 ${res.newName}" else "重命名失败：${res.message.take(40)}"
        )
    }
}
