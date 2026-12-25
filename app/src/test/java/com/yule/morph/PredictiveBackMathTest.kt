package com.yule.morph

import com.yule.morph.ui.components.PredictiveBackMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveBackMathTest {
    @Test
    fun leftAndRightEdgesTranslateInNaturalDirectionAndProgressClamped() {
        // Left edge swipe: foreground moves right (+x), background slides in from left (-x)
        val left = PredictiveBackMath.compute(0.5f, 1f, 1000f)
        assertEquals(210f, left.foregroundTranslationX, 0.01f)
        assertTrue(left.backgroundTranslationX < 0f)
        assertEquals(0.95f, left.foregroundScale, 0.001f)
        assertEquals(0.95f, left.backgroundScale, 0.001f)
        assertEquals(14f, left.cornerRadiusDp, 0.01f)

        // Right edge swipe: foreground moves left (-x)
        val right = PredictiveBackMath.compute(0.5f, -1f, 1000f)
        assertEquals(-210f, right.foregroundTranslationX, 0.01f)
        assertTrue(right.backgroundTranslationX > 0f)

        // Identity at progress 0, clamped above 1 and below 0
        val zero = PredictiveBackMath.compute(0f, 1f, 1000f)
        assertEquals(0f, zero.foregroundTranslationX, 0f)
        assertEquals(1f, zero.foregroundScale, 0f)
        assertEquals(0f, zero.cornerRadiusDp, 0f)

        val over = PredictiveBackMath.compute(1.5f, 1f, 1000f)
        assertEquals(420f, over.foregroundTranslationX, 0.01f)
        assertEquals(1f, over.backgroundAlpha, 0.001f)
        val negative = PredictiveBackMath.compute(-0.4f, 1f, 1000f)
        assertEquals(0f, negative.foregroundTranslationX, 0f)
    }
}
