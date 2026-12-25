package com.yule.morph

import com.yule.morph.ui.components.PredictiveBackMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveBackMathTest {
    @Test
    fun predictiveForegroundSlidesLeftConsistentlyAndProgressClamped() {
        val left = PredictiveBackMath.compute(0.5f, 1f, 1000f)
        assertEquals(-500f, left.foregroundTranslationX, 0.01f)
        assertEquals(0.98f, left.foregroundScale, 0.001f)
        assertEquals(0.965f, left.backgroundScale, 0.001f)
        assertEquals(12f, left.cornerRadiusDp, 0.01f)

        val zero = PredictiveBackMath.compute(0f, 1f, 1000f)
        assertEquals(0f, zero.foregroundTranslationX, 0f)
        assertEquals(1f, zero.foregroundScale, 0f)

        val over = PredictiveBackMath.compute(1.5f, -1f, 1000f)
        assertEquals(-1000f, over.foregroundTranslationX, 0.01f)
        assertEquals(1f, over.backgroundAlpha, 0.001f)
    }
}
