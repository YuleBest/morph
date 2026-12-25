package com.yule.morph.agent

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.core.ToolOutput
import com.yule.morph.agent.tools.AgentPlanValidator
import com.yule.morph.agent.tools.createMorphAgentTools
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.conversion.TargetCatalog
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputFileInfo
import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MorphAgentToolsTest {

    private class FakeEnv(
        private val entries: List<SessionFileEntry> = emptyList(),
        private val formats: Map<String, SourceFormat> = emptyMap()
    ) : AgentToolEnv {
        val submittedTasks = mutableListOf<List<ConversionTask>>()
        var submitCount = 0

        override fun sessionFiles(): List<SessionFileEntry> = entries

        override suspend fun inspectFilesJson(fileIds: List<String>): String {
            val files = buildJsonArray {
                fileIds.forEach { id ->
                    val entry = entries.firstOrNull { it.fileId == id }
                    add(buildJsonObject {
                        put("fileId", id)
                        put("name", entry?.input?.displayName ?: id)
                        put("format", formats[id]?.name ?: entry?.knownFormat ?: "UNKNOWN")
                    })
                }
            }
            return buildJsonObject {
                put("ok", true)
                put("files", files)
            }.toString()
        }

        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = formats[fileId]

        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult {
            submitCount++
            submittedTasks += tasks
            val ids = tasks.indices.map { "task_$it" }
            val payload = buildJsonObject {
                put("ok", true)
                put("taskIds", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } })
                put("summary", humanSummary)
            }.toString()
            return EnvSubmitResult(payload, "已提交 ${tasks.size} 个任务", ids)
        }

        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult {
            val tasks = buildJsonArray {
                taskIds.forEach { id ->
                    add(buildJsonObject {
                        put("taskId", id)
                        put("status", "SUCCEEDED")
                        put("output", "/tmp/$id.png")
                    })
                }
            }
            val payload = buildJsonObject {
                put("ok", true)
                put("tasks", tasks)
            }.toString()
            return EnvAwaitResult(payload, "等待完成（${taskIds.size} 个任务）")
        }
    }

    private fun tools(autoApprove: () -> Boolean = { false }): Map<String, AgentTool> =
        createMorphAgentTools(autoApprove).associateBy { it.name }

    private fun file(id: String, name: String): SessionFileEntry =
        SessionFileEntry(
            fileId = id,
            input = InputFileInfo(uri = "content://test/$id", displayName = name)
        )

    private fun argsOf(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    private fun runTool(tool: AgentTool, args: String, env: FakeEnv): ToolOutput = runBlocking {
        tool.execute(argsOf(args), env)
    }

    private fun parse(payload: String): JsonObject = Json.parseToJsonElement(payload).jsonObject

    private fun isOk(payload: JsonObject): Boolean = payload["ok"]!!.jsonPrimitive.content == "true"

    @Test
    fun allToolsHaveUniqueNamesAndObjectSchemas() {
        val list = createMorphAgentTools()
        assertEquals(17, list.size)
        assertEquals(17, list.map { it.name }.toSet().size)
        assertEquals(
            setOf(
                "inspect_files", "get_preset_schema", "search_presets", "unit_convert",
                "convert_base", "convert_timestamp", "validate_plan", "submit_conversion_jobs",
                "await_tasks", "ask_user",
                "calculate", "deliver_files", "get_task_status", "cancel_tasks", "rename_delivered_file", "get_current_time", "exchange_rate"
            ),
            list.map { it.name }.toSet()
        )
        list.forEach { tool ->
            val schema = tool.parametersSchema()
            assertEquals(tool.name, "object", schema["type"]?.jsonPrimitive?.content)
            assertNull(tool.name, schema["oneOf"])
            assertNull(tool.name, schema["anyOf"])
        }
    }

    @Test
    fun validatePlanReportsUnknownPresetWithSuggestions() {
        val env = FakeEnv(listOf(file("f1", "a.pdf")), mapOf("f1" to SourceFormat.PDF))
        val out = runTool(
            tools().getValue("validate_plan"),
            """{"jobs":[{"presetId":"pdf","fileIds":["f1"]}]}""",
            env
        )
        val payload = parse(out.payloadJson)
        assertFalse(isOk(payload))
        val errors = payload["errors"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue(errors.any { it.contains("未知预设") })
        assertTrue(errors.any { it.contains("建议") && it.contains("pdf_") })
    }

    @Test
    fun validatePlanRejectsIncompatibleFormatAndSubmitDoesNotCallEnv() {
        assertNotNull(TargetCatalog.byId("psd_png"))
        val env = FakeEnv(listOf(file("f1", "doc.pdf")), mapOf("f1" to SourceFormat.PDF))
        val args = """{"jobs":[{"presetId":"psd_png","fileIds":["f1"]}]}"""

        val validateOut = runTool(tools().getValue("validate_plan"), args, env)
        val validatePayload = parse(validateOut.payloadJson)
        assertFalse(isOk(validatePayload))
        val joined = validatePayload["errors"]!!.jsonArray.joinToString("\n") { it.jsonPrimitive.content }
        assertTrue(joined.contains("不支持直接转为"))
        assertTrue(joined.contains("可尝试的兼容目标"))
        assertTrue(joined.contains("pdf_"))

        val submitOut = runTool(tools().getValue("submit_conversion_jobs"), args, env)
        val submitPayload = parse(submitOut.payloadJson)
        assertFalse(isOk(submitPayload))
        assertEquals("PLAN_INVALID", submitPayload["code"]!!.jsonPrimitive.content)
        assertEquals(0, env.submitCount)
        assertTrue(env.submittedTasks.isEmpty())
    }

    @Test
    fun validatePlanEnforcesMinimumInputCount() {
        assertNotNull(TargetCatalog.byId("img_gif"))
        val env = FakeEnv(listOf(file("f1", "photo.png")), mapOf("f1" to SourceFormat.PNG))
        val out = runTool(
            tools().getValue("validate_plan"),
            """{"jobs":[{"presetId":"img_gif","fileIds":["f1"]}]}""",
            env
        )
        val payload = parse(out.payloadJson)
        assertFalse(isOk(payload))
        val errors = payload["errors"]!!.jsonArray.joinToString("\n") { it.jsonPrimitive.content }
        assertTrue(errors.contains("至少需要 2"))
    }

    @Test
    fun validatePlanClampsOptionsAndCombinesInputs() {
        assertNotNull(TargetCatalog.byId("image_jpg"))
        val imageEnv = FakeEnv(
            listOf(file("f1", "a.jpg"), file("f2", "b.png")),
            mapOf("f1" to SourceFormat.JPG, "f2" to SourceFormat.PNG)
        )
        val imageArgs = argsOf(
            """{"jobs":[{"presetId":"image_jpg","fileIds":["f1","f2"],"options":{"quality":500}}]}"""
        )
        val imageResult = runBlocking {
            AgentPlanValidator(imageEnv).validate(AgentPlanValidator.extractJobs(imageArgs))
        }
        assertTrue(imageResult.valid)
        assertTrue(imageResult.adjustments.isNotEmpty())
        assertEquals(2, imageResult.tasks.size)
        assertTrue(imageResult.tasks.all { it.imageParams?.quality == 100 })

        val imageToolOut = runTool(
            tools().getValue("validate_plan"),
            imageArgs.toString(),
            imageEnv
        )
        val imagePayload = parse(imageToolOut.payloadJson)
        assertTrue(isOk(imagePayload))
        assertEquals(2, imagePayload["taskCount"]!!.jsonPrimitive.int)
        assertTrue(imagePayload["adjustments"]!!.jsonArray.isNotEmpty())

        assertNotNull(TargetCatalog.byId("pdf_merge"))
        val pdfEnv = FakeEnv(
            listOf(file("p1", "one.pdf"), file("p2", "two.pdf")),
            mapOf("p1" to SourceFormat.PDF, "p2" to SourceFormat.PDF)
        )
        val pdfArgs = argsOf("""{"jobs":[{"presetId":"pdf_merge","fileIds":["p1","p2"]}]}""")
        val pdfResult = runBlocking {
            AgentPlanValidator(pdfEnv).validate(AgentPlanValidator.extractJobs(pdfArgs))
        }
        assertTrue(pdfResult.valid)
        assertEquals(1, pdfResult.tasks.size)
        assertEquals(2, pdfResult.tasks[0].inputs.size)
        assertTrue(pdfResult.summaryText.contains("合并为 1 个输出"))
    }

    @Test
    fun submitConversionJobsValidCallsEnvAndApprovalReflectsAutoApprove() {
        val env = FakeEnv(listOf(file("f1", "a.jpg")), mapOf("f1" to SourceFormat.JPG))
        val args = """{"jobs":[{"presetId":"image_jpg","fileIds":["f1"]}]}"""

        val manualTool = tools { false }.getValue("submit_conversion_jobs")
        assertTrue(manualTool.needsApproval(JsonObject(emptyMap())))
        val autoTool = tools { true }.getValue("submit_conversion_jobs")
        assertFalse(autoTool.needsApproval(JsonObject(emptyMap())))

        val out = runTool(manualTool, args, env)
        val payload = parse(out.payloadJson)
        assertTrue(isOk(payload))
        assertEquals(1, env.submitCount)
        assertEquals(1, env.submittedTasks.size)
        assertEquals(1, env.submittedTasks[0].size)
        assertTrue(out.taskIds.isNotEmpty())
        assertTrue(out.summary.isNotBlank())
    }

    @Test
    fun unitConvertLengthTemperatureAndInvalidUnit() {
        val tool = tools().getValue("unit_convert")

        val lengthOut = runTool(
            tool,
            """{"category":"length","value":"1","fromUnit":"m","toUnit":"cm"}""",
            FakeEnv()
        )
        val lengthPayload = parse(lengthOut.payloadJson)
        assertTrue(isOk(lengthPayload))
        assertEquals(
            0,
            BigDecimal("100").compareTo(BigDecimal(lengthPayload["result"]!!.jsonPrimitive.content))
        )
        assertTrue(lengthOut.summary.contains("100"))

        val tempOut = runTool(
            tool,
            """{"category":"temperature","value":"0","fromUnit":"c","toUnit":"f"}""",
            FakeEnv()
        )
        val tempPayload = parse(tempOut.payloadJson)
        assertTrue(isOk(tempPayload))
        assertEquals(
            0,
            BigDecimal("32").compareTo(BigDecimal(tempPayload["result"]!!.jsonPrimitive.content))
        )

        val badOut = runTool(
            tool,
            """{"category":"length","value":"1","fromUnit":"zzz","toUnit":"m"}""",
            FakeEnv()
        )
        val badPayload = parse(badOut.payloadJson)
        assertFalse(isOk(badPayload))
        assertEquals("UNIT_ERROR", badPayload["code"]!!.jsonPrimitive.content)
        val message = badPayload["message"]!!.jsonPrimitive.content
        assertTrue(message.contains("可用单位"))
        assertTrue(message.contains("cm"))
    }

    @Test
    fun convertBaseToHexAndAllRadices() {
        val tool = tools().getValue("convert_base")

        val hexOut = runTool(
            tool,
            """{"input":"255","fromRadix":10,"toRadix":16}""",
            FakeEnv()
        )
        val hexPayload = parse(hexOut.payloadJson)
        assertTrue(isOk(hexPayload))
        assertEquals("FF", hexPayload["result"]!!.jsonPrimitive.content)

        val allOut = runTool(
            tool,
            """{"input":"255","fromRadix":10}""",
            FakeEnv()
        )
        val allPayload = parse(allOut.payloadJson)
        assertTrue(isOk(allPayload))
        val results = allPayload["results"]!!.jsonObject
        assertEquals(setOf("2", "8", "10", "16"), results.keys)
        assertEquals("FF", results["16"]!!.jsonPrimitive.content)
        assertEquals("11111111", results["2"]!!.jsonPrimitive.content)
        assertEquals("377", results["8"]!!.jsonPrimitive.content)
        assertEquals("255", results["10"]!!.jsonPrimitive.content)
    }

    @Test
    fun convertTimestampEpochAndInvalidDate() {
        val tool = tools().getValue("convert_timestamp")

        val epochOut = runTool(
            tool,
            """{"input":"0","unit":"seconds","utc":true}""",
            FakeEnv()
        )
        val epochPayload = parse(epochOut.payloadJson)
        assertTrue(isOk(epochPayload))
        assertTrue(epochPayload["datetime"]!!.jsonPrimitive.content.contains("1970-01-01"))
        assertEquals("0", epochPayload["epochSeconds"]!!.jsonPrimitive.content)
        assertEquals("0", epochPayload["epochMillis"]!!.jsonPrimitive.content)

        val badOut = runTool(
            tool,
            """{"input":"not-a-date","utc":true}""",
            FakeEnv()
        )
        val badPayload = parse(badOut.payloadJson)
        assertFalse(isOk(badPayload))
        assertEquals("TIMESTAMP_ERROR", badPayload["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun searchPresetsAndGetPresetSchema() {
        val toolMap = tools()

        val searchOut = runTool(
            toolMap.getValue("search_presets"),
            """{"query":"pdf"}""",
            FakeEnv()
        )
        val searchPayload = parse(searchOut.payloadJson)
        assertTrue(isOk(searchPayload))
        val results = searchPayload["results"]!!.jsonArray
        assertTrue(results.isNotEmpty())
        assertTrue(results.all { it.jsonObject["id"]?.jsonPrimitive?.content?.isNotBlank() == true })

        val schemaOut = runTool(
            toolMap.getValue("get_preset_schema"),
            """{"presetIds":["image_jpg"]}""",
            FakeEnv()
        )
        val schemaPayload = parse(schemaOut.payloadJson)
        assertTrue(isOk(schemaPayload))
        val presets = schemaPayload["presets"]!!.jsonArray
        assertEquals(1, presets.size)
        val notes = presets[0].jsonObject["optionsNotes"]!!.jsonPrimitive.content
        assertTrue(notes.isNotBlank())
        assertTrue(notes.contains("quality"))
        assertTrue(schemaPayload["notFound"]!!.jsonArray.isEmpty())
    }

    @Test
    fun askUserRequiresApproval() {
        val askUser = tools().getValue("ask_user")
        assertTrue(askUser.needsApproval(JsonObject(emptyMap())))
        val out = runBlocking { askUser.execute(JsonObject(emptyMap()), FakeEnv()) }
        val payload = parse(out.payloadJson)
        assertEquals("HITL_ONLY", payload["code"]!!.jsonPrimitive.content)
        assertEquals("等待用户回答", out.summary)
    }
}
