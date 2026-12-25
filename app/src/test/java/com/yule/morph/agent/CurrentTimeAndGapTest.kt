package com.yule.morph.agent

import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.ContextTimeNote
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.OpenAiMessageProjector
import com.yule.morph.agent.tools.GetCurrentTimeTool
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class CurrentTimeAndGapTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val fixedInstant: Instant = Instant.parse("2026-12-25T16:30:45Z") // 2026-12-26 00:30:45 +08:00 Saturday

    @Test
    fun currentTimeToolReturnsLocalDateWeekdayAndEpoch() = runBlocking {
        val tool = GetCurrentTimeTool(instantProvider = { fixedInstant }, defaultZoneProvider = { ZoneId.of("Asia/Shanghai") })
        assertFalse(tool.needsApproval(buildJsonObject {}))
        val root = json.parseToJsonElement(tool.execute(buildJsonObject {}, object : com.yule.morph.agent.core.AgentToolEnv {
            override fun sessionFiles() = emptyList<com.yule.morph.agent.core.SessionFileEntry>()
            override suspend fun inspectFilesJson(fileIds: List<String>) = "{}"
            override suspend fun detectSourceFormat(fileId: String) = null
            override suspend fun submitJobs(tasks: List<com.yule.morph.job.ConversionTask>, humanSummary: String) =
                com.yule.morph.agent.core.EnvSubmitResult("{}", "", emptyList())
            override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long) =
                com.yule.morph.agent.core.EnvAwaitResult("{}", "")
        }).payloadJson).jsonObject
        assertEquals(true, root["ok"]?.jsonPrimitive?.booleanOrNull)
        assertEquals("2026-12-26 00:30:45", root["datetime"]?.jsonPrimitive?.content)
        assertEquals("星期六", root["weekday"]?.jsonPrimitive?.content)
        assertEquals("+08:00", root["utcOffset"]?.jsonPrimitive?.content)
        assertEquals(fixedInstant.epochSecond.toString(), root["epochSeconds"]?.jsonPrimitive?.content)

        // Explicit UTC timezone override
        val utcRoot = json.parseToJsonElement(
            tool.execute(buildJsonObject { put("timezone", "UTC") }, FakeNoopEnv).payloadJson
        ).jsonObject
        assertEquals("2026-12-25 16:30:45", utcRoot["datetime"]?.jsonPrimitive?.content)
        assertEquals("+00:00", utcRoot["utcOffset"]?.jsonPrimitive?.content)

        val bad = json.parseToJsonElement(
            tool.execute(buildJsonObject { put("timezone", "Mars/Olympus") }, FakeNoopEnv).payloadJson
        ).jsonObject
        assertEquals(false, bad["ok"]?.jsonPrimitive?.booleanOrNull)
        assertEquals("INVALID_TIMEZONE", bad["code"]?.jsonPrimitive?.content)
    }

    private object FakeNoopEnv : com.yule.morph.agent.core.AgentToolEnv {
        override fun sessionFiles() = emptyList<com.yule.morph.agent.core.SessionFileEntry>()
        override suspend fun inspectFilesJson(fileIds: List<String>) = "{}"
        override suspend fun detectSourceFormat(fileId: String) = null
        override suspend fun submitJobs(tasks: List<com.yule.morph.job.ConversionTask>, humanSummary: String) =
            com.yule.morph.agent.core.EnvSubmitResult("{}", "", emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long) =
            com.yule.morph.agent.core.EnvAwaitResult("{}", "")
    }

    @Test
    fun gapNoteTriggersOnlyOverThirtyMinutes() {
        val now = fixedInstant.toEpochMilli()
        val zone = ZoneId.of("Asia/Shanghai")
        assertNull(ContextTimeNote.computeGapNote(null, now, zone))
        assertNull(ContextTimeNote.computeGapNote(now - 20 * 60_000L, now, zone))
        val note = ContextTimeNote.computeGapNote(now - 45 * 60_000L, now, zone)
        assertNotNull(note)
        assertTrue(note!!.contains("当前本地时间 2026-12-26 00:30:45"))
        assertTrue(note.contains("45 分钟"))
        assertTrue(note.contains("Asia/Shanghai"))
    }

    @Test
    fun contextNoteInjectedForModelButHiddenFromUserTextAndCompatibleWithOldJson() {
        val note = "当前本地时间 2026-12-26 00:30:45 星期六"
        val msg = ChatMessage(
            role = MessageRole.USER,
            parts = listOf(ChatPart.Text("现在几点")),
            contextNote = note
        )
        assertEquals("现在几点", msg.textContent) // user bubble text untouched
        val projected = json.parseToJsonElement(OpenAiMessageProjector.project(listOf(msg)) { it })
            as JsonArray
        val content = projected[0].jsonObject["content"]?.jsonPrimitive?.content.orEmpty()
        assertTrue(content.contains("现在几点"))
        assertTrue(content.contains("[系统时间提示] $note"))

        // Old persisted message JSON without contextNote decodes cleanly
        val legacy = """{"id":"m1","role":"USER","parts":[{"type":"text","text":"hi"}]}"""
        val decoded = json.decodeFromString(ChatMessage.serializer(), legacy)
        assertNull(decoded.contextNote)
    }
}
