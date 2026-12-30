package com.yule.morph.agent

import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.ChatRow
import com.yule.morph.agent.core.ChatRowsBuilder
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.tools.DeliveryUiItem
import com.yule.morph.agent.tools.SessionDeliveryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRowsBuilderTest {
    @Test
    fun buildsFlatRowsInStableOrderWithUniqueKeys() {
        val u1 = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("转图片")))
        val a1 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(ChatPart.Reasoning("想想"), ChatPart.Tool("t1", "inspect_files", "{}", outputJson = "{}"))
        )
        val a2 = ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(ChatPart.Text("**转好了**")))
        val u2 = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("还能干啥")))
        val a3 = ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(ChatPart.Text("我可以帮你")))

        val rows = ChatRowsBuilder.build(
            nonInternalMessages = listOf(u1, a1, a2, u2, a3),
            isRunning = false,
            awaitingUser = false,
            draftParts = emptyList(),
            delivery = null,
            showNotConfigured = false
        )
        assertTrue(rows[0] is ChatRow.UserMsg)
        assertTrue(rows[1] is ChatRow.Process)
        assertTrue(rows[2] is ChatRow.ProcessSummary)
        assertTrue(rows[3] is ChatRow.Answer)
        assertEquals(u2.id, (rows[4] as ChatRow.UserMsg).message.id)
        assertEquals("我可以帮你", (rows[5] as ChatRow.Answer).finalText)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)

        val d = SessionDeliveryState(
            items = listOf(DeliveryUiItem("task", "x", "a.png", "PNG", "p", 1, "content://x")),
            note = "",
            sourceMessageId = a3.id
        )
        val rowsDelivery = ChatRowsBuilder.build(listOf(u2, a3), false, false, emptyList(), d, false)
        assertTrue(rowsDelivery.last() is ChatRow.Delivery)

        val u3 = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("新问题")))
        val runningRows = ChatRowsBuilder.build(listOf(u2, a3, u3), true, false, emptyList(), d, false)
        assertTrue("Old delivery must not appear after new user prompt", runningRows.none { it is ChatRow.Delivery })
        assertTrue(runningRows.last() is ChatRow.UserMsg || runningRows.last() is ChatRow.Process || runningRows.last() is ChatRow.Answer)
    }

    @Test
    fun intermediateSpeechIsStandaloneAndMultipleProcessCardsSplitInOrder() {
        val u = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("转成 mp3")))
        val m1 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                ChatPart.Reasoning("先看格式"),
                ChatPart.Text("我先识别一下这个文件的格式。"),
                ChatPart.Tool("t1", "inspect_files", "{}", outputJson = "{}")
            )
        )
        val m2 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                ChatPart.Reasoning("开始转换"),
                ChatPart.Text("识别好了，现在开始转码。"),
                ChatPart.Tool("t2", "submit_conversion_jobs", "{}", outputJson = "{}")
            )
        )
        val finalMsg = ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(ChatPart.Text("已转换完成。")))

        val rows = ChatRowsBuilder.build(listOf(u, m1, m2, finalMsg), false, false, emptyList(), null, false)
        // Turn sequence: Process1 -> SegmentText1 -> Process2 -> SegmentText2 -> ProcessSummary -> Answer
        assertTrue(rows[0] is ChatRow.UserMsg)
        assertTrue(rows[1] is ChatRow.Process)
        assertEquals("我先识别一下这个文件的格式。", (rows[2] as ChatRow.SegmentText).text)
        assertTrue(rows[3] is ChatRow.Process)
        assertEquals("识别好了，现在开始转码。", (rows[4] as ChatRow.SegmentText).text)
        val summary = rows[5] as ChatRow.ProcessSummary
        assertEquals(2, summary.thinkingCount)
        assertEquals(2, summary.toolCount)
        assertEquals("已转换完成。", (rows[6] as ChatRow.Answer).finalText)
        assertFalse(rows.any { it is ChatRow.Process && it.reasoning.any { r -> r.contains("开始转换") } && it.tools.any { t -> t.toolCallId == "t1" } })

        // Streaming live text stays in unified Answer row while live reasoning appears in trailing Process segment.
        val liveDraft = listOf(ChatPart.Reasoning("正在想下一句"), ChatPart.Text("正在生成最终总结"))
        val liveRows = ChatRowsBuilder.build(listOf(u, m1, m2), true, false, liveDraft, null, false)
        val lastAnswer = liveRows.last()
        assertTrue(lastAnswer is ChatRow.Answer && lastAnswer.isLive)
        assertTrue(liveRows[liveRows.size - 2] is ChatRow.ProcessSummary)
        assertTrue(liveRows.filterIsInstance<ChatRow.Process>().last().reasoning.contains("正在想下一句"))
    }

    @Test
    fun answerElapsedMsSumsAllModelRoundsOfTurn() {
        val u = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("你好")))
        val a1 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(ChatPart.Tool("t1", "get_current_time", "{}", outputJson = "{}")),
            elapsedMs = 700L
        )
        val a2 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(ChatPart.Text("你好！")),
            elapsedMs = 1300L
        )
        val rows = ChatRowsBuilder.build(listOf(u, a1, a2), false, false, emptyList(), null, false)
        val answer = rows.filterIsInstance<ChatRow.Answer>().single()
        assertEquals(2000L, answer.elapsedMs)
    }

    @Test
    fun answerTraceContainsOrderedModelAndToolStages() {
        val u = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("查时间")))
        val a1 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                ChatPart.Reasoning("先看时间"),
                ChatPart.Tool("t1", "get_current_time", "{}", outputJson = "{}", summary = "已获取", elapsedMs = 40L)
            ),
            elapsedMs = 900L
        )
        val a2 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(ChatPart.Text("现在是 12 点。")),
            elapsedMs = 600L
        )
        val rows = ChatRowsBuilder.build(listOf(u, a1, a2), false, false, emptyList(), null, false)
        val answer = rows.filterIsInstance<ChatRow.Answer>().single()
        assertEquals(1540L, answer.elapsedMs)
        assertEquals(3, answer.trace.size)
        assertEquals(com.yule.morph.agent.core.AnswerTraceKind.MODEL, answer.trace[0].kind)
        assertEquals("思考", answer.trace[0].title)
        assertEquals(0L, answer.trace[0].startMs)
        assertEquals(com.yule.morph.agent.core.AnswerTraceKind.TOOL, answer.trace[1].kind)
        assertEquals(900L, answer.trace[1].startMs)
        assertEquals(40L, answer.trace[1].durationMs)
        assertEquals("回复", answer.trace[2].title)
        assertEquals(940L, answer.trace[2].startMs)
        assertEquals(600L, answer.trace[2].durationMs)
    }

    @Test
    fun legacyToolWithoutTimingStillAppearsAsUnknownStage() {
        val u = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("转图")))
        val a = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                ChatPart.Tool("t1", "inspect_files", "{}", outputJson = "{}", summary = "已检查"),
                ChatPart.Text("完成")
            ),
            elapsedMs = 500L
        )
        val rows = ChatRowsBuilder.build(listOf(u, a), false, false, emptyList(), null, false)
        val trace = rows.filterIsInstance<ChatRow.Answer>().single().trace
        assertEquals(2, trace.size)
        assertEquals(com.yule.morph.agent.core.AnswerTraceKind.MODEL, trace[0].kind)
        assertEquals(com.yule.morph.agent.core.AnswerTraceKind.TOOL, trace[1].kind)
        assertEquals(false, trace[1].durationKnown)
        assertEquals("工具 · inspect_files", trace[1].title)
    }

    @Test
    fun thinkingAndToolsStayInterleavedInOriginalOrderInsideOneSegment() {
        val u = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("查一下")))
        val m = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                ChatPart.Reasoning("先想第一步"),
                ChatPart.Tool("call_a", "unit_convert", "{}", outputJson = "{}"),
                ChatPart.Reasoning("拿到结果再想第二步"),
                ChatPart.Tool("call_b", "calculate", "{}", outputJson = "{}")
            )
        )
        val rows = ChatRowsBuilder.build(listOf(u, m), false, false, emptyList(), null, false)
        val proc = rows.filterIsInstance<ChatRow.Process>().single()
        assertEquals(4, proc.items.size)
        assertTrue(proc.items[0] is com.yule.morph.agent.core.ProcessItem.Reasoning)
        assertEquals("先想第一步", (proc.items[0] as com.yule.morph.agent.core.ProcessItem.Reasoning).text)
        assertEquals("call_a", (proc.items[1] as com.yule.morph.agent.core.ProcessItem.ToolCall).tool.toolCallId)
        assertEquals("拿到结果再想第二步", (proc.items[2] as com.yule.morph.agent.core.ProcessItem.Reasoning).text)
        assertEquals("call_b", (proc.items[3] as com.yule.morph.agent.core.ProcessItem.ToolCall).tool.toolCallId)
        val sum = rows.filterIsInstance<ChatRow.ProcessSummary>().single()
        assertEquals(2, sum.thinkingCount)
        assertEquals(2, sum.toolCount)
    }
}
