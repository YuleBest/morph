package com.yule.morph.agent

import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ChainedInputResolver
import com.yule.morph.agent.core.EnvAwaitResult
import com.yule.morph.agent.core.EnvSubmitResult
import com.yule.morph.agent.core.SessionFileEntry
import com.yule.morph.agent.tools.AgentPlanValidator
import com.yule.morph.agent.tools.SubmitConversionJobsTool
import com.yule.morph.agent.tools.TaskToolSupport
import com.yule.morph.conversion.SourceFormat
import com.yule.morph.job.ConversionMode
import com.yule.morph.job.ConversionTask
import com.yule.morph.job.InputFileInfo
import com.yule.morph.job.JobStatus
import com.yule.morph.job.OutputFileEntry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChainedInputsTest {
    private fun donePngTask(id: String, baseName: String, uri: String, path: String): ConversionTask = ConversionTask(
        id = id,
        mode = ConversionMode.IMAGE,
        inputs = listOf(InputFileInfo("content://in/$id", "src.webp")),
        outputBaseName = baseName,
        status = JobStatus.SUCCEEDED,
        outputUri = uri,
        outputDisplayPath = path,
        outputSizeBytes = 1024L,
        targetToken = "PNG"
    )

    @Test
    fun resolverHandlesSessionRefsTaskIdsIndicesAndExpansion() {
        val t1 = donePngTask("task-aaa", "pic1", "content://media/1", "Download/Morph/pic1.png")
        val tMulti = t1.copy(
            id = "task-multi",
            outputFiles = listOf(
                OutputFileEntry("content://media/p1", "Pictures/Morph/p1.png", "p1.png", 100),
                OutputFileEntry("content://media/p2", "Pictures/Morph/p2.png", "p2.png", 200),
                OutputFileEntry("content://media/p3", "Pictures/Morph/p3.png", "p3.png", 300)
            )
        )
        val running = t1.copy(id = "task-run", status = JobStatus.RUNNING, outputUri = null)
        val tasks = listOf(t1, tMulti, running)
        val session = listOf(SessionFileEntry("f1", InputFileInfo("content://user/f1", "orig.jpg")))

        val r = ChainedInputResolver.resolve(listOf("f1", "task-aaa", "task-multi", "task-multi:2", "task-run", "bad-ref"), session, tasks)
        assertEquals(listOf("orig.jpg"), r[0].inputs.map { it.displayName })
        assertEquals("pic1.png", r[1].inputs.single().displayName)
        assertEquals(3, r[2].inputs.size)
        assertEquals("p2.png", r[3].inputs.single().displayName)
        assertTrue(r[4].error!!.contains("SUCCEEDED") && r[4].error!!.contains("await_tasks"))
        assertTrue(r[5].error!!.contains("不在当前会话附件"))

        val outOfRange = ChainedInputResolver.resolve(listOf("task-multi:9"), session, tasks).single()
        assertTrue(outOfRange.error!!.contains("3") && outOfRange.error!!.contains("序号"))
    }

    private class ChainEnv(
        private val storedTasks: List<ConversionTask>,
        private val session: List<SessionFileEntry>
    ) : AgentToolEnv {
        val enqueued = mutableListOf<List<ConversionTask>>()
        override fun sessionFiles(): List<SessionFileEntry> = session
        override fun findTasksByIds(taskIds: List<String>): List<ConversionTask> {
            val set = taskIds.toSet()
            return storedTasks.filter { it.id in set }
        }
        override suspend fun resolveInputRefs(refs: List<String>) =
            ChainedInputResolver.resolve(refs, session, storedTasks)
        override suspend fun detectInputFormat(input: InputFileInfo, refKey: String): SourceFormat? =
            SourceFormat.forExtension(input.extension) ?: SourceFormat.UNKNOWN
        override suspend fun inspectFilesJson(fileIds: List<String>): String = "{\"ok\":true}"
        override suspend fun detectSourceFormat(fileId: String): SourceFormat? = null
        override suspend fun submitJobs(tasks: List<ConversionTask>, humanSummary: String): EnvSubmitResult {
            enqueued += tasks
            val ids = tasks.map { it.id }
            return EnvSubmitResult("{\"ok\":true}", "ok", ids)
        }
        override suspend fun awaitTasks(taskIds: List<String>, timeoutMs: Long): EnvAwaitResult =
            EnvAwaitResult("{}", "")
    }

    @Test
    fun validatorAndSubmitSupportChainingTaskIdsIntoZipAndMixedMultiExpansion() = runBlocking {
        val a = donePngTask("t-a", "a", "content://m/a.png", "Download/Morph/a.png")
        val b = donePngTask("t-b", "b", "content://m/b.png", "Download/Morph/b.png")
        val packZip = com.yule.morph.conversion.TargetCatalog.byId("pack_zip")
        assertTrue(packZip != null)

        val session = listOf(SessionFileEntry("f1", InputFileInfo("content://u/1", "cover.jpg")))
        val env = ChainEnv(listOf(a, b), session)

        // Chain: step1 produced a.png & b.png (taskIds t-a, t-b) -> pack_zip them into 1 ZIP
        val tool = SubmitConversionJobsTool(autoApproveProvider = { true })
        val args = buildJsonObject {
            put("jobs", buildJsonArray {
                add(buildJsonObject {
                    put("presetId", "pack_zip")
                    put("fileIds", buildJsonArray {
                        add(JsonPrimitive("t-a"))
                        add(JsonPrimitive("t-b"))
                    })
                })
            })
        }
        val out = tool.execute(args, env)
        assertTrue(out.payloadJson.contains("\"ok\":true"))
        assertEquals(1, env.enqueued.size)
        assertEquals(1, env.enqueued.first().size)
        assertEquals(2, env.enqueued.first().first().inputs.size)
        assertEquals(listOf("a.png", "b.png"), env.enqueued.first().first().inputs.map { it.displayName })

        // Multi-output task expansion with :2 index into image_jpg single conversion
        val multi = a.copy(
            id = "t-pages",
            outputFiles = listOf(
                OutputFileEntry("content://m/p1", "p1.png", "p1.png", 100),
                OutputFileEntry("content://m/p2", "p2.png", "p2.png", 100)
            )
        )
        val env2 = ChainEnv(listOf(multi), session)
        val singlePage = Json.parseToJsonElement(
            """{"jobs":[{"presetId":"image_jpg","fileIds":["t-pages:2"]}]}"""
        ) as JsonObject
        val res = AgentPlanValidator(env2).validate(AgentPlanValidator.extractJobs(singlePage))
        assertTrue(res.valid)
        assertEquals("p2.png", res.tasks.single().inputs.single().displayName)

        // Not finished step1 task rejected with PLAN_INVALID (not USER_DENIED) and not enqueued
        val pendingTask = a.copy(id = "t-not-done", status = JobStatus.QUEUED)
        val env3 = ChainEnv(listOf(pendingTask), session)
        val badArgs = Json.parseToJsonElement(
            """{"jobs":[{"presetId":"image_jpg","fileIds":["t-not-done"]}]}"""
        ) as JsonObject
        val failOut = SubmitConversionJobsTool({ true }).execute(badArgs, env3)
        assertTrue(failOut.payloadJson.contains("PLAN_INVALID"))
        assertFalse(failOut.payloadJson.contains("USER_DENIED"))
        assertEquals(0, env3.enqueued.size)
    }

    @Test
    fun statusJsonIncludesOutputRefsForNextHop() {
        val t = donePngTask("task-xyz", "x", "content://m/x.png", "Download/Morph/x.png")
        val js = TaskToolSupport.statusJson(t).toString()
        assertTrue(js.contains("taskInputRef") && js.contains("task-xyz") && js.contains("chainHint"))
    }
}
