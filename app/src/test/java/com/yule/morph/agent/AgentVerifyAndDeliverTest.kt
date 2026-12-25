package com.yule.morph.agent

import com.yule.morph.agent.core.AgentSystemPrompt
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.core.ToolExecState
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.agent.tools.CalculateTool
import com.yule.morph.agent.tools.DeliverFilesTool
import com.yule.morph.agent.tools.findLatestDelivery
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.JobStatus
import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentVerifyAndDeliverTest {
    private val fakeEnv = object : AgentToolEnv {
        override fun sessionFiles(): List<SessionFileEntry> = emptyList()
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{\"ok\":true}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult =
            EnvSubmitResult("{\"ok\":true}", "", tasks.map { it.id })
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult("{\"ok\":true}", "done")
    }

    private fun parseObj(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test
    fun calculateToolComputesExactMultiplierWithoutMentalMath() = runBlocking {
        val tool = CalculateTool()
        val out = tool.execute(parseObj("""{"expression":"1.75 * 299792.458"}"""), fakeEnv)
        val json = parseObj(out.payloadJson)
        assertTrue(json["ok"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(0, BigDecimal("524636.8015").compareTo(BigDecimal(json["result"]!!.jsonPrimitive.content)))

        val pct = parseObj(tool.execute(parseObj("""{"expression":"(660.8 - 571) / 660.8 * 100"}"""), fakeEnv).payloadJson)
        assertTrue(pct["ok"]!!.jsonPrimitive.content.toBoolean())

        val sci = parseObj(tool.execute(parseObj("""{"expression":"2.5e3 * 2 + sqrt(144) - abs(-5)"}"""), fakeEnv).payloadJson)
        assertEquals("5007", sci["result"]!!.jsonPrimitive.content)
    }

    @Test
    fun calculateToolHandlesImplicitMultiplyAndRejectsBadInput() = runBlocking {
        val tool = CalculateTool()
        val implicit = parseObj(tool.execute(parseObj("""{"expression":"2(3 + 4)"}"""), fakeEnv).payloadJson)
        assertEquals("14", implicit["result"]!!.jsonPrimitive.content)

        val piMul = parseObj(tool.execute(parseObj("""{"expression":"2pi"}"""), fakeEnv).payloadJson)
        assertTrue(piMul["result"]!!.jsonPrimitive.content.startsWith("6.283"))

        listOf("2 + * 3", "1 / 0", "rm -rf /", "sqrt(-1)", "unknownFn(3)").forEach { bad ->
            val raw = parseObj(kotlinx.serialization.json.buildJsonObject { put("expression", bad) }.toString())
            val out = tool.execute(raw, fakeEnv)
            assertFalse("Expected failure for $bad", parseObj(out.payloadJson)["ok"]!!.jsonPrimitive.content.toBoolean())
        }
    }

    private class DeliveryEnv(private val tasks: List<ConversionTask>) : AgentToolEnv {
        override fun sessionFiles(): List<SessionFileEntry> = emptyList()
        override fun findTasksByIds(taskIds: List<String>): List<ConversionTask> = tasks.filter { it.id in taskIds.toSet() }
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult =
            EnvSubmitResult("{}", "", emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult("{}", "")
    }

    private fun taskWithStatus(name: String, status: JobStatus): ConversionTask = ConversionTask(
        mode = ConversionMode.IMAGE,
        inputs = listOf(InputFileInfo("content://a/$name", "$name.png")),
        outputBaseName = name,
        status = status,
        outputUri = "content://out/$name",
        outputDisplayPath = "Pictures/Morph/$name.webp",
        outputSizeBytes = 571_000L,
        targetToken = "WEBP"
    )

    private fun messageWithTool(toolName: String, output: ToolOutput): ChatMessage = ChatMessage(
        role = MessageRole.ASSISTANT,
        parts = listOf(
            ChatPart.Tool(
                toolCallId = "call_${toolName}_${System.nanoTime()}",
                toolName = toolName,
                argumentsJson = "{}",
                state = ToolExecState.FINISHED,
                outputJson = output.payloadJson,
                summary = output.summary
            )
        )
    )

    @Test
    fun deliverFilesMarksOnlySucceededTasksForBottomTray() = runBlocking {
        val ok1 = taskWithStatus("a", JobStatus.SUCCEEDED)
        val ok2 = taskWithStatus("b", JobStatus.SUCCEEDED)
        val failed = taskWithStatus("bad", JobStatus.FAILED)
        val env = DeliveryEnv(listOf(ok1, ok2, failed))
        val tool = DeliverFilesTool()
        assertFalse(tool.needsApproval(JsonObject(emptyMap())))

        val out = tool.execute(
            parseObj("""{"taskIds":["${ok1.id}","${ok2.id}","${failed.id}"],"note":"两张图已转好"}"""),
            env
        )
        assertTrue(parseObj(out.payloadJson)["ok"]!!.jsonPrimitive.content.toBoolean())

        val msg = messageWithTool("deliver_files", out)
        val delivery = findLatestDelivery(listOf(msg))
        assertNotNull(delivery)
        assertEquals(2, delivery!!.items.size)
        assertEquals("两张图已转好", delivery.note)
        assertEquals(ok1.id, delivery.items[0].refId)
        assertTrue(delivery.items[0].uri.startsWith("content://"))

        // Only failed task -> rejected, no delivery tray
        val failOut = tool.execute(parseObj("""{"taskIds":["${failed.id}"]}"""), env)
        assertFalse(parseObj(failOut.payloadJson)["ok"]!!.jsonPrimitive.content.toBoolean())
        assertNull(findLatestDelivery(listOf(messageWithTool("deliver_files", failOut))))

        // Second later successful deliver_files replaces bottom tray set
        val secondOut = tool.execute(parseObj("""{"taskIds":["${ok2.id}"]}"""), env)
        val m1 = msg
        val m2 = messageWithTool("deliver_files", secondOut)
        val latest = findLatestDelivery(listOf(m1, m2))
        assertNotNull(latest)
        assertEquals(1, latest!!.items.size)
        assertEquals(ok2.id, latest.items[0].refId)

        // Sending a NEW user message clears previous turn's delivery from bottom tray
        val newUser = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("你还可以干什么")))
        assertNull(findLatestDelivery(listOf(m1, m2, newUser)))
        // Pure text answer in the new turn still shows no stale tray
        val textReply = ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(ChatPart.Text("我主要能帮你转换格式")))
        assertNull(findLatestDelivery(listOf(m1, m2, newUser, textReply)))
    }

    @Test
    fun systemPromptContainsStrongVerificationAndDeliveryRules() {
        val prompt = AgentSystemPrompt.build(emptyList())
        assertTrue(prompt.contains("严禁心算"))
        assertTrue(prompt.contains("calculate"))
        assertTrue(prompt.contains("deliver_files"))
        assertTrue(prompt.contains("交付托盘"))
        assertFalse(prompt.contains("纯单位、进制、时间戳问题直接调用"))
    }
}
