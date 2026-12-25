package com.yule.morph.job

import com.yule.morph.agent.core.ApprovalState
import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.OpenAiMessageProjector
import com.yule.morph.conversion.TargetCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionTaskFactoryAndProjectorTest {
    @Test
    fun factoryProducesExpectedTasksForCombineAndPerFile() {
        val img = TargetCatalog.byId("image_jpg")!!
        val inputs = listOf(
            InputFileInfo("content://a/1", "a.png"),
            InputFileInfo("content://a/2", "b.png")
        )
        val tasks = ConversionTaskFactory.createTasks(
            preset = img,
            inputs = inputs,
            options = TaskOptions(quality = 80, maxDimension = 1280)
        )
        assertEquals(2, tasks.size)
        assertEquals("a", tasks[0].outputBaseName)
        assertEquals(80, tasks[0].imageParams?.quality)
        assertEquals(1280, tasks[0].imageParams?.maxDimension)
        assertEquals("mp3", tasks[0].audioParams?.format?.extension)

        val merge = TargetCatalog.byId("pdf_merge")!!
        val pdfs = listOf(InputFileInfo("content://a/3", "x.pdf"), InputFileInfo("content://a/4", "y.pdf"))
        val merged = ConversionTaskFactory.createTasks(merge, pdfs, outputBaseNameOverride = "合订本")
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].inputs.size)
        assertEquals("合订本", merged[0].outputBaseName)
    }

    @Test
    fun presetOptionsSpecClampsAndFlagsErrors() {
        val p = TargetCatalog.byId("image_jpg")!!
        val v = PresetOptionsSpec.validate(
            p,
            Json.parseToJsonElement("""{"quality": 250, "maxDimension": 100000}""").jsonObject
        )
        assertTrue(v.errors.isEmpty())
        assertTrue(v.adjustments.isNotEmpty())
        assertEquals(100, v.options.quality)
        assertEquals(16384, v.options.maxDimension)

        val pdf = TargetCatalog.byId("pdf_extract")!!
        assertNotNull(pdf)
        val badRange = PresetOptionsSpec.validate(pdf!!, Json.parseToJsonElement("""{"pdfPageRange":"abc;rm"}""").jsonObject)
        assertTrue(badRange.errors.isNotEmpty())
    }

    @Test
    fun projectorKeepsToolPairsBalancedAndDeduplicatesIds() {
        val m1 = ChatMessage(
            role = MessageRole.USER,
            parts = listOf(ChatPart.Text("帮我转一下")),
            attachedFileIds = listOf("f1")
        )
        val a1 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                ChatPart.Text("先识别文件"),
                ChatPart.Tool(
                    toolCallId = "dup_id",
                    toolName = "inspect_files",
                    argumentsJson = "{broken",
                    outputJson = "{\"ok\":true}"
                ),
                ChatPart.Tool(
                    toolCallId = "dup_id",
                    toolName = "inspect_files",
                    argumentsJson = "{\"fileIds\":[\"f1\"]}",
                    outputJson = null // simulate interrupted unsettled tool -> synthetic fill
                )
            )
        )
        val projected = OpenAiMessageProjector.project(listOf(m1, a1)) { "f1 -> test.png" }
        val arr = Json.parseToJsonElement(projected).jsonArray
        val toolCallsMsg = arr.map { it.jsonObject }.first { it.containsKey("tool_calls") }
        val toolCallArr = toolCallsMsg["tool_calls"]!!.jsonArray
        assertEquals(2, toolCallArr.size)
        val id0 = toolCallArr[0].jsonObject["id"]!!.jsonPrimitive.content
        val id1 = toolCallArr[1].jsonObject["id"]!!.jsonPrimitive.content
        assertTrue(id0 != id1)

        val toolMsgs = arr.map { it.jsonObject }.filter { it["role"]?.jsonPrimitive?.content == "tool" }
        assertEquals(2, toolMsgs.size)
        assertEquals(id0, toolMsgs[0]["tool_call_id"]!!.jsonPrimitive.content)
        assertEquals(id1, toolMsgs[1]["tool_call_id"]!!.jsonPrimitive.content)
        assertTrue(toolMsgs[1].toString().contains("TOOL_INTERRUPTED"))
        assertTrue(projected.contains("test.png"))
    }
}
