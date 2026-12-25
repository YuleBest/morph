package com.yule.morph.agent

import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.session.AgentSessionData
import com.yule.morph.agent.session.ConversationLogExporter
import com.yule.morph.agent.session.StoredSessionFile
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.JobStatus
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationLogExporterTest {
    @Test
    fun markdownLogIncludesToolArgsResultsAndTaskErrorsButNoSecrets() {
        val toolPart = ChatPart.Tool(
            toolCallId = "call_1",
            toolName = "submit_conversion_jobs",
            argumentsJson = """{"jobs":[{"presetId":"pack_zip"}]}""",
            outputJson = """{"ok":false,"code":"PLAN_INVALID"}""",
            summary = "预检失败"
        )
        val msg = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(toolPart, ChatPart.Text("排查说明"), ChatPart.Reasoning("思考细节")),
            usage = com.yule.morph.agent.core.TokenUsage(120, 40, 160)
        )
        val session = AgentSessionData(
            id = "sess-1",
            title = "测试会话",
            files = listOf(StoredSessionFile("f1", InputFileInfo("content://a/1", "原图.png", sizeBytes = 1024L))),
            messages = listOf(msg)
        )
        val failedTask = ConversionTask(
            id = "task-9",
            mode = ConversionMode.ARCHIVE_PACK,
            inputs = listOf(InputFileInfo("content://a/1", "原图.png")),
            outputBaseName = "打包",
            status = JobStatus.FAILED,
            errorMessage = "ExceptionInInitializerError ← NoClassDefFoundError: cp0"
        )
        val md = ConversationLogExporter.buildMarkdown(session, "0.1.0", "group/kimi", "https://example.com/v1", 36, listOf(failedTask))
        assertTrue(md.contains("pack_zip"))
        assertTrue(md.contains("PLAN_INVALID"))
        assertTrue(md.contains("思考细节"))
        assertTrue(md.contains("task-9"))
        assertTrue(md.contains("NoClassDefFoundError: cp0"))
        assertFalse(md.contains("sk-supersecretkey"))

        val jsonText = ConversationLogExporter.buildJson(session)
        assertFalse(jsonText.contains("sk-supersecretkey"))
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(AgentSessionData.serializer(), jsonText)
        assertEquals(session.id, decoded.id)
        assertEquals(session.messages, decoded.messages)
    }
}
