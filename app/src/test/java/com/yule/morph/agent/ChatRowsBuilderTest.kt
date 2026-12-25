package com.yule.morph.agent

import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.ChatRow
import com.yule.morph.agent.core.ChatRowsBuilder
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.tools.DeliveryUiItem
import com.yule.morph.agent.tools.SessionDeliveryState
import org.junit.Assert.assertEquals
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
        assertTrue(rows[2] is ChatRow.FinalAnswer)
        assertEquals(u2.id, (rows[3] as ChatRow.UserMsg).message.id)
        assertEquals("我可以帮你", (rows[4] as ChatRow.FinalAnswer).text)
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
        assertTrue("Streaming draft row should follow user", runningRows.last() is ChatRow.UserMsg || runningRows.last() is ChatRow.Process)
    }
}
