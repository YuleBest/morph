package com.yule.morph

import com.yule.morph.data.SettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class ConcurrencyAndScaleClampTest {
    @Test
    fun concurrencyClampSupportsOneToEight() {
        assertEquals(1, SettingsRepository.clampTaskConcurrency(0))
        assertEquals(1, SettingsRepository.clampTaskConcurrency(1))
        assertEquals(5, SettingsRepository.clampTaskConcurrency(5))
        assertEquals(8, SettingsRepository.clampTaskConcurrency(8))
        assertEquals(8, SettingsRepository.clampTaskConcurrency(16))
    }

    @Test
    fun uiScalePercentClampsBetween85And115() {
        assertEquals(85, SettingsRepository.clampUiScalePercent(70))
        assertEquals(85, SettingsRepository.clampUiScalePercent(85))
        assertEquals(100, SettingsRepository.clampUiScalePercent(100))
        assertEquals(115, SettingsRepository.clampUiScalePercent(115))
        assertEquals(115, SettingsRepository.clampUiScalePercent(130))
    }
}
