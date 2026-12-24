package com.yule.morph.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UiModeTest {
    @Test
    fun uiModeParsingDefaultsToMaterial() {
        assertEquals(UiMode.Material, UiMode.fromValue(null))
        assertEquals(UiMode.Material, UiMode.fromValue("material"))
        assertEquals(UiMode.Material, UiMode.fromValue("unknown_legacy_value"))
        assertEquals(UiMode.Miuix, UiMode.fromValue("miuix"))
    }
}
