package com.yule.morph.agent

import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.ConversationGroup
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.groupAgentConversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationGroupingTest {
    @Test
    fun groupsOneUserPromptWithFollowingAssistantAndToolMessages() {
        val u1 = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("转换图片")))
        val a1 = ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(ChatPart.Text("先识别"), ChatPart.Tool("c1", "inspect_files", "{}", outputJson = "{}"))
        )
        val a2 = ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(ChatPart.Text("转好了")))
        val groups = groupAgentConversation(listOf(u1, a1, a2), isRunning = false)
        assertEquals(2, groups.size)
        assertTrue(groups[0] is ConversationGroup.User)
        val turn = groups[1] as ConversationGroup.AgentTurn
        assertEquals(2, turn.messages.size)
        assertFalse(turn.isActiveTurn)

        val u2 = ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text("你还可以干什么")))
        val a3 = ChatMessage(role = MessageRole.ASSISTANT, parts = listOf(ChatPart.Text("我可以……")))
        val groups2 = groupAgentConversation(listOf(u1, a1, a2, u2, a3), isRunning = true)
        assertEquals(4, groups2.size)
        assertFalse((groups2[1] as ConversationGroup.AgentTurn).isActiveTurn)
        assertTrue((groups2[3] as ConversationGroup.AgentTurn).isActiveTurn)

        // User just sent message before any assistant chunk arrives: synthetic active turn still preserves user index
        val groups3 = groupAgentConversation(listOf(u1, a1, u2), isRunning = true)
        assertEquals(4, groups3.size)
        assertTrue(groups3[2] is ConversationGroup.User)
        assertTrue(groups3[3] is ConversationGroup.AgentTurn)
        val userRowIndex = groups3.indexOfFirst { it.groupKey == u2.id || it.groupKey == "user_${u2.id}" }
        assertEquals(2, userRowIndex)
    }
}
