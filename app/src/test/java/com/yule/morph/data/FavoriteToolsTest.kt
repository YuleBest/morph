package com.yule.morph.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteToolsTest {
    @Test
    fun toggleAddsToFrontAndRemovesWhenRepeated() {
        val first = toggleFavoriteKey(emptyList(), "音频互转")
        assertEquals(listOf("音频互转"), first)

        val second = toggleFavoriteKey(first, "图片互转")
        assertEquals(listOf("图片互转", "音频互转"), second)

        // Removing from pinned list keeps remaining order
        val removed = toggleFavoriteKey(second, "图片互转")
        assertEquals(listOf("音频互转"), removed)
    }

    @Test
    fun favoritesDeduplicateCapAndParseCleanly() {
        val capped = toggleFavoriteKey(listOf("A", "B"), "C", max = 2)
        assertEquals(listOf("C", "A"), capped)

        val parsed = parseFavoriteTitles("图片互转\n\n音频互转\n图片互转\n  \n")
        assertEquals(listOf("图片互转", "音频互转"), parsed)
        assertEquals(emptyList<String>(), parseFavoriteTitles(null))
        assertEquals(emptyList<String>(), parseFavoriteTitles(""))
    }
}
