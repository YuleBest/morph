package com.yule.morph.agent.session

import com.yule.morph.agent.core.ApprovalState
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.tools.TaskToolSupport
import com.yule.morph.job.ConversionTask
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Builds diagnostic logs for debugging Morph Agent runs.
 * NEVER includes API keys (no key parameter exists on this class by design).
 */
object ConversationLogExporter {
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rawJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun buildMarkdown(
        session: AgentSessionData,
        appVersion: String,
        model: String,
        baseUrl: String,
        sdkInt: Int,
        relatedTasks: List<ConversionTask>
    ): String {
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("# Morph Agent 对话诊断日志")
        sb.appendLine()
        sb.appendLine("> 本日志由 Morph 本地导出，**不包含 API Key**。仅包含对话文字、思考过程、工具入参与工具返回、关联任务状态，供排查问题使用。")
        sb.appendLine()
        sb.appendLine("## 1. 环境与模型信息")
        sb.appendLine()
        sb.appendLine("- App 版本：`$appVersion`")
        sb.appendLine("- Android SDK：API $sdkInt")
        sb.appendLine("- BYOK 模型：`$model`")
        sb.appendLine("- Base URL：`$baseUrl`（已注意此处不含 Key）")
        sb.appendLine("- 会话标题：${session.title}")
        sb.appendLine("- 会话 ID：`${session.id}`")
        sb.appendLine("- 导出时间：${timeFmt.format(Date())}")
        sb.appendLine("- 累计 tokens（会话计数）：prompt=${session.promptTokens}，completion=${session.completionTokens}")
        sb.appendLine()

        sb.appendLine("## 2. 会话附件编号映射")
        sb.appendLine()
        if (session.files.isEmpty()) {
            sb.appendLine("（无用户附加文件）")
        } else {
            sb.appendLine("| 编号 | 文件名 | 扩展名 | 大小（字节） |")
            sb.appendLine("|---|---|---|---|")
            session.files.forEach { f ->
                sb.appendLine("| `${f.fileId}` | ${f.input.displayName.replace("|", "\\|")} | ${f.input.extension} | ${f.input.sizeBytes} |")
            }
        }
        sb.appendLine()

        sb.appendLine("## 3. 对话与工具调用时间线")
        sb.appendLine()
        val visibleMessages = session.messages
        if (visibleMessages.isEmpty()) sb.appendLine("（暂无消息）")
        visibleMessages.forEachIndexed { index, msg ->
            val role = when (msg.role) {
                MessageRole.USER -> if (msg.isInternal) "USER (内部提醒)" else "USER"
                MessageRole.ASSISTANT -> "ASSISTANT"
            }
            sb.appendLine("### #${index + 1} $role · ${timeFmt.format(Date(msg.createdAt))} · id=`${msg.id}`")
            sb.appendLine()
            msg.attachedFileIds.forEach { fid ->
                val f = session.files.firstOrNull { it.fileId == fid }
                sb.appendLine("- 引用附件：`$fid`（${f?.input?.displayName ?: "未知"}）")
            }
            if (msg.attachedFileIds.isNotEmpty()) sb.appendLine()
            msg.usage?.let { u ->
                sb.appendLine("> usage: prompt=${u.promptTokens}, completion=${u.completionTokens}, total=${u.totalTokens}")
                sb.appendLine()
            }
            msg.parts.forEach { part ->
                when (part) {
                    is ChatPart.Text -> {
                        sb.appendLine("**文本**：")
                        sb.appendLine()
                        appendCodeBlock(sb, part.text, "text")
                    }
                    is ChatPart.Reasoning -> {
                        sb.appendLine("<details><summary>思考过程 Reasoning</summary>")
                        sb.appendLine()
                        appendCodeBlock(sb, part.text, "text")
                        sb.appendLine("</details>")
                        sb.appendLine()
                    }
                    is ChatPart.Tool -> {
                        sb.appendLine("#### 工具调用 `${part.toolName}`（toolCallId=`${part.toolCallId}`）")
                        sb.appendLine()
                        sb.appendLine("- 审批状态：`${part.approvalState}` · 执行状态：`${part.state}`")
                        if (part.summary.isNotBlank()) sb.appendLine("- UI 摘要：${part.summary.replace("\n", " ")}")
                        if (part.taskIds.isNotEmpty()) sb.appendLine("- 关联任务 taskIds：`${part.taskIds.joinToString("`, `")}`")
                        sb.appendLine()
                        sb.appendLine("**入参 arguments**：")
                        sb.appendLine()
                        appendCodeBlock(sb, prettyOrRaw(part.argumentsJson, 30_000), "json")
                        sb.appendLine("**返回 output**：")
                        sb.appendLine()
                        appendCodeBlock(sb, prettyOrRaw(part.outputJson ?: "（尚未完成，无 outputJson）", 30_000), "json")
                    }
                }
            }
        }

        sb.appendLine("## 4. 关联后台任务当前快照（含完整 errorMessage 与实际生效参数）")
        sb.appendLine()
        if (relatedTasks.isEmpty()) {
            sb.appendLine("（未在对话工具中引用到仍在历史记录里的后台任务）")
        } else {
            relatedTasks.forEach { t ->
                sb.appendLine("### 任务 `${t.id}` — ${t.mode} / targetToken=`${t.targetToken}`")
                sb.appendLine()
                sb.appendLine("- 状态：`${t.status}` · progress=${t.progress}")
                sb.appendLine("- outputBaseName：${t.outputBaseName}")
                if (t.outputDisplayPath != null) sb.appendLine("- 输出路径：${t.outputDisplayPath}")
                t.errorMessage?.let { sb.appendLine("- **errorMessage（完整）**：") ; appendCodeBlock(sb, it, "text") }
                val opts = TaskToolSupport.appliedOptionsObject(t).toString()
                sb.appendLine("- appliedOptions：`$opts`")
                val outs = t.outputFiles.map { o -> "- 产物：`${o.name}` -> `${o.uri}`（${o.sizeBytes} B）" }
                if (outs.isNotEmpty()) sb.appendLine(outs.joinToString("\n"))
                sb.appendLine()
            }
        }

        sb.appendLine("---")
        sb.appendLine("日志结束。发送给开发者排查时，可直接说明「第几步 / 哪个工具的表现不对」。")
        return sb.toString()
    }

    fun buildJson(session: AgentSessionData): String =
        rawJson.encodeToString(AgentSessionData.serializer(), session).let { jsonStr ->
            runCatching { prettyJson.encodeToString(JsonElement.serializer(), prettyJson.parseToJsonElement(jsonStr)) }.getOrDefault(jsonStr)
        }

    private fun prettyOrRaw(raw: String, maxChars: Int): String {
        val trimmed = raw.trim()
        val pretty = runCatching { prettyJson.encodeToString(JsonElement.serializer(), prettyJson.parseToJsonElement(trimmed)) }.getOrDefault(raw)
        return if (pretty.length > maxChars) {
            pretty.take(maxChars) + "\n…（日志此处截断，原始长度 ${pretty.length} 字符）"
        } else pretty
    }

    private fun appendCodeBlock(sb: StringBuilder, content: String, lang: String) {
        // Use 4-backtick fences so triple-backtick snippets inside content never break the fence
        sb.appendLine("````$lang")
        sb.appendLine(content)
        sb.appendLine("````")
        sb.appendLine()
    }
}
