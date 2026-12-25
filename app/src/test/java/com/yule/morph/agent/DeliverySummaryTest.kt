package com.yule.morph.agent

import com.yule.morph.agent.tools.DeliveryUiItem
import com.yule.morph.agent.tools.summarizeDeliveryFormats
import org.junit.Assert.assertEquals
import org.junit.Test

class DeliverySummaryTest {
    @Test
    fun groupsByFormatAndJoinsChinesePhraseLikeExample() {
        val items = mutableListOf<DeliveryUiItem>()
        repeat(6) { i -> items.add(item("f$i.jpg", "JPG")) }
        items.add(item("a.mp3", "MP3"))
        repeat(2) { i -> items.add(item("p$i.zip", "zip")) }

        assertEquals("Agent 交付了 6 个 jpg 文件、1 个 mp3 文件和 2 个 zip 文件", summarizeDeliveryFormats(items))
    }

    @Test
    fun singleAndTwoFormatPhrasingReadsNaturally() {
        assertEquals("Agent 交付了 1 个 png 文件", summarizeDeliveryFormats(listOf(item("a.png", "PNG"))))
        assertEquals(
            "Agent 交付了 2 个 jpg 文件和 1 个 zip 文件",
            summarizeDeliveryFormats(listOf(item("a.jpg", "jpg"), item("b.jpg", "JPG"), item("c.zip", "ZIP")))
        )
    }

    private fun item(name: String, fmt: String) = DeliveryUiItem(
        kind = "task", refId = name, name = name, format = fmt, path = "p/$name", sizeBytes = 1, uri = "content://$name"
    )
}
