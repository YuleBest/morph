package com.yule.morph.agent

import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.tools.CancelTasksTool
import com.yule.morph.agent.tools.EnhancedUnitConvertTool
import com.yule.morph.agent.tools.GetTaskStatusTool
import com.yule.morph.agent.tools.TaskToolSupport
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
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTaskAndUnitsToolsTest {
    private class EnvWithTasks(val tasks: List<ConversionTask>) : AgentToolEnv {
        var cancelledIds: List<String> = emptyList()
        override fun sessionFiles(): List<SessionFileEntry> = emptyList()
        override fun findTasksByIds(taskIds: List<String>): List<ConversionTask> {
            val set = taskIds.toSet()
            return tasks.filter { it.id in set }
        }
        override fun recentTasks(limit: Int): List<ConversionTask> = tasks.take(limit)
        override fun cancelTasks(taskIds: List<String>) { cancelledIds = taskIds }
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult =
            EnvSubmitResult("{}", "", emptyList())
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult("{}", "")
    }

    private fun parse(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test
    fun enhancedUnitConvertSupportsDataUnitsAndFullIdCatalog() = runBlocking {
        val tool = EnhancedUnitConvertTool()
        assertTrue(tool.description.contains("GiB"))
        assertTrue(tool.description.contains("kWh"))
        assertTrue(tool.description.contains("kg"))
        assertTrue(tool.description.contains("data"))

        val out = tool.execute(parse("""{"category":"data","value":"1","fromUnit":"MiB","toUnit":"MB"}"""), EnvWithTasks(emptyList()))
        val obj = parse(out.payloadJson)
        assertTrue(obj["ok"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(0, BigDecimal("1.048576").compareTo(BigDecimal(obj["result"]!!.jsonPrimitive.content)))

        val angle = tool.execute(parse("""{"category":"angle","value":"180","fromUnit":"deg","toUnit":"rad"}"""), EnvWithTasks(emptyList()))
        assertTrue(parse(angle.payloadJson)["ok"]!!.jsonPrimitive.content.toBoolean())

        val bad = tool.execute(parse("""{"category":"weight","value":"1","fromUnit":"kk","toUnit":"g"}"""), EnvWithTasks(emptyList()))
        val badObj = parse(bad.payloadJson)
        assertFalse(badObj["ok"]!!.jsonPrimitive.content.toBoolean())
        assertTrue(badObj["message"]!!.jsonPrimitive.content.contains("kg"))
    }

    @Test
    fun statusAndCancelToolsReportAppliedOptionsAndCancelActiveOnly() = runBlocking {
        val running = ConversionTask(
            mode = ConversionMode.AUDIO,
            inputs = listOf(InputFileInfo("content://a/1", "song.flac", sizeBytes = 10_000_000L)),
            outputBaseName = "song",
            status = JobStatus.RUNNING,
            progress = 0.4f
        )
        val done = running.copy(id = "done-task-id", status = JobStatus.SUCCEEDED, progress = 1f, outputSizeBytes = 4_000_000L)
        val env = EnvWithTasks(listOf(running, done))

        val statusOut = GetTaskStatusTool().execute(parse("""{"taskIds":[]}"""), env)
        assertEquals(2, parse(statusOut.payloadJson)["count"]!!.jsonPrimitive.content.toInt())
        assertTrue(statusOut.payloadJson.contains("appliedOptions"))

        val cancelOut = CancelTasksTool().execute(parse("""{"taskIds":["${running.id}","done-task-id"]}"""), env)
        assertTrue(parse(cancelOut.payloadJson)["ok"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(listOf(running.id), env.cancelledIds)
        assertTrue(cancelOut.taskIds.contains(running.id))
    }

    @Test
    fun appliedOptionsAndSizeChangeAreConcreteAndAccurate() {
        val task = ConversionTask(
            mode = ConversionMode.AUDIO,
            inputs = listOf(InputFileInfo("content://a/1", "in.wav", sizeBytes = 10_000_000L)),
            outputBaseName = "out",
            status = JobStatus.SUCCEEDED,
            outputSizeBytes = 5_000_000L
        )
        val opts = TaskToolSupport.appliedOptionsText(task)
        assertTrue(opts.contains("192k"))
        val change = TaskToolSupport.sizeChangeText(task).orEmpty()
        assertTrue(change.contains("50") && change.contains("缩小"))
    }
}
