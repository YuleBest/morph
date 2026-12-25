package com.yule.morph

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.yule.morph.ui.theme.resolvePageBackgroundColor
import org.junit.Assert.assertEquals
import org.junit.Test

class PureBlackBackgroundTest {
    @Test
    fun pureBlackOnlyAppliesToDarkModePageBackgroundAndIsFullyOpaque() {
        val defaultSurface = Color(red = 0.1f, green = 0.06f, blue = 0.08f, alpha = 1f)

        val pureBlack = resolvePageBackgroundColor(isDark = true, pureBlackEnabled = true, defaultPageColor = defaultSurface)
        assertEquals(1f, pureBlack.alpha, 0f)
        assertEquals(0f, pureBlack.red, 0f)
        assertEquals(0f, pureBlack.green, 0f)
        assertEquals(0f, pureBlack.blue, 0f)
        assertEquals(0xFF000000.toInt(), pureBlack.toArgb())

        // Light mode stays unchanged even when toggle enabled
        assertEquals(defaultSurface, resolvePageBackgroundColor(isDark = false, pureBlackEnabled = true, defaultPageColor = defaultSurface))
        // Toggle off in dark mode stays default surface
        assertEquals(defaultSurface, resolvePageBackgroundColor(isDark = true, pureBlackEnabled = false, defaultPageColor = defaultSurface))
    }
}
