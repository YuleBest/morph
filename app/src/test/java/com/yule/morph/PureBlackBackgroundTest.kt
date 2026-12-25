package com.yule.morph

import androidx.compose.ui.graphics.Color
import com.yule.morph.ui.theme.resolvePageBackgroundColor
import org.junit.Assert.assertEquals
import org.junit.Test

class PureBlackBackgroundTest {
    @Test
    fun pureBlackOnlyAppliesToDarkModePageBackground() {
        val defaultSurface = Color(0xFF1C1B1F)
        assertEquals(Color(0xFF000000uL), resolvePageBackgroundColor(isDark = true, pureBlackEnabled = true, defaultPageColor = defaultSurface))
        // Light mode stays unchanged even when toggle enabled
        assertEquals(defaultSurface, resolvePageBackgroundColor(isDark = false, pureBlackEnabled = true, defaultPageColor = defaultSurface))
        // Toggle off in dark mode stays default surface
        assertEquals(defaultSurface, resolvePageBackgroundColor(isDark = true, pureBlackEnabled = false, defaultPageColor = defaultSurface))
    }
}
