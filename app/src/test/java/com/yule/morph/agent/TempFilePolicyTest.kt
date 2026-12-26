package com.yule.morph.agent

import com.yule.morph.agent.core.ChatMessage
import com.yule.morph.agent.core.ChatPart
import com.yule.morph.agent.core.MessageRole
import com.yule.morph.agent.core.TempCandidate
import com.yule.morph.agent.core.TempFilePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TempFilePolicyTest {
    private fun userMsg(turnText: String, files: List<String> = emptyList()) =
        ChatMessage(role = MessageRole.USER, parts = listOf(ChatPart.Text(turnText)), attachedFileIds = files)

    private fun toolMsg(toolName: String, args: String, out: String, taskIds: List<String> = emptyList()) =
        ChatMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(ChatPart.Tool("tc_${turnTextId()}", toolName, args, outputJson = out, taskIds = taskIds))
        )

    private fun turnTextId(): String = java.util.UUID.randomUUID().toString().take(6)

    private val deliverKeep = toolMsg(
        "deliver_files", "{}",
        """{"ok":true,"deliveries":[{"kind":"task","taskId":"tKeep","uri":"content://keep/a.jpg","name":"a.jpg"}]}"""
    )

    private val candidates = listOf(
        TempCandidate("content://user/pic.png", "pic.png", 1000, fileId = "f1"),
        TempCandidate("content://temp/mid1.jpg", "mid1.jpg", 2000, taskId = "tKeep"), // belongs to DELIVERED task -> protected
        TempCandidate("content://temp/mid2.jpg", "mid2.jpg", 3000, taskId = "tDrop"), // non-delivered output
        TempCandidate("content://keep/a.jpg", "copy.png", 4000, fileId = "f2") // exact delivered uri -> protected
    )

    @Test
    fun deliveredProtectionExtractsUrisTasksAndFileIds() {
        val msgs = listOf(userMsg("转图", listOf("f2")), deliverKeep)
        val prot = TempFilePolicy.computeDeliveredProtection(msgs)
        assertTrue("content://keep/a.jpg" in prot.uris)
        assertTrue("tKeep" in prot.taskIds)

        val manual = TempFilePolicy.selectManualCleanup(candidates, prot)
        // Only f1 (user pic, not delivered) and mid2 (task tDrop) should be cleaned
        assertEquals(setOf("content://user/pic.png", "content://temp/mid2.jpg"), manual.map { it.uri }.toSet())
        assertEquals(2, manual.size)
    }

    @Test
    fun manualCleanProtectsDeliveredFileId() {
        val prot = TempFilePolicy.computeDeliveredProtection(listOf(userMsg("x", listOf("f2"))))
        // Build deliver_files with kind=file fileId=f2
        val deliveredFileMsg = toolMsg("deliver_files", "{}", """{"ok":true,"deliveries":[{"kind":"file","fileId":"f2","uri":"content://user/pic2.png"}]}""")
        val p2 = TempFilePolicy.computeDeliveredProtection(listOf(deliveredFileMsg))
        assertTrue(TempFilePolicy.isProtected(TempCandidate("u", "x", 1, fileId = "f2"), p2))
        assertFalse(TempFilePolicy.isProtected(TempCandidate("u", "x", 1, fileId = "f3"), p2))
        assertTrue(prot.taskIds.isEmpty())
    }

    @Test
    fun autoCleanupTriggersAfterNIdleTurnsAndClampsRange() {
        // f1 attached in turn 1; never referenced later. tDrop task called in turn 1 then idle.
        val baseMsgs = listOf(
            userMsg("第一轮", listOf("f1")),
            toolMsg("submit_conversion_jobs", "{}", """{"ok":true}""", listOf("tDrop")),
            deliverKeep
        )
        assertEquals(3, TempFilePolicy.clampIdleTurns(1))
        assertEquals(10, TempFilePolicy.DEFAULT_IDLE_TURNS)
        assertEquals(3, TempFilePolicy.clampIdleTurns(3))
        assertEquals(50, TempFilePolicy.clampIdleTurns(99))

        // T=3 turns, N=3 -> idle gap 2, not cleaned
        val threeTurns = baseMsgs + listOf(userMsg("第二轮"), userMsg("第三轮"))
        val autoAt3 = TempFilePolicy.selectAutoCleanup(candidates, threeTurns, 3)
        assertFalse(autoAt3.any { it.fileId == "f1" })

        // T=4 turns, N=3 -> idle gap 3, f1 stale; tDrop last used turn 1 -> stale too; delivered mid1 protected
        val fourTurns = threeTurns + userMsg("第四轮")
        val autoAt4 = TempFilePolicy.selectAutoCleanup(candidates, fourTurns, 3)
        val autoUris = autoAt4.map { it.uri }.toSet()
        assertTrue("content://user/pic.png" in autoUris)
        assertTrue("content://temp/mid2.jpg" in autoUris)
        assertFalse("content://temp/mid1.jpg" in autoUris) // tKeep delivered
        assertFalse("content://keep/a.jpg" in autoUris) // exact delivered uri

        // Referencing f1 in tool arguments in turn 4 resets idle count
        val refIn4 = fourTurns + toolMsg("inspect_files", """{"fileIds":["f1"]}""", """{"ok":true}""")
        // Note tool msg after user turn 4 still belongs to turn 4 -> f1 referenced at turn 4 -> not idle 3
        assertFalse(TempFilePolicy.selectAutoCleanup(candidates, refIn4, 3).any { it.fileId == "f1" })

        // Exact quote token matching: f1 must not match f10 in args
        val refF10 = fourTurns + toolMsg("inspect_files", """{"fileIds":["f10"]}""", """{"ok":true}""")
        assertTrue(TempFilePolicy.selectAutoCleanup(candidates, refF10, 3).any { it.fileId == "f1" })
    }
}
