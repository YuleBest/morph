package com.yule.morph.agent

import com.yule.morph.agent.core.computeAppendDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamAppendTest {
    @Test
    fun prefixGrowthReturnsOnlySuffix() {
        assertEquals("世界", computeAppendDelta("你好", "你好世界"))
        assertEquals("", computeAppendDelta("abc", "abc"))
        assertEquals("", computeAppendDelta("你好\n", "你好"))
        assertNull(computeAppendDelta("abc", "xyz"))
    }
}
