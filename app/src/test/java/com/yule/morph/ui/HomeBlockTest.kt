package com.yule.morph.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBlockTest {
    @Test
    fun searchAndFeaturesCannotBeHiddenOrRemoved() {
        val order = HomeBlock.defaultOrder()
        assertEquals(5, order.size)
        assertEquals(listOf(HomeBlock.SEARCH, HomeBlock.FAVORITES, HomeBlock.POPULAR, HomeBlock.FEATURES), normalizeHomeBlockOrder(listOf("favorites", "popular")))
        assertFalse(normalizeHomeBlockOrder(listOf("favorites", "popular")).contains(HomeBlock.QUICK))

        val withoutSearch = removeHomeBlock(order, HomeBlock.SEARCH)
        val withoutFeatures = removeHomeBlock(order, HomeBlock.FEATURES)
        assertEquals(order, withoutSearch)
        assertEquals(order, withoutFeatures)
        assertFalse(HomeBlock.SEARCH.canHide)
        assertFalse(HomeBlock.FEATURES.canHide)
        assertTrue(HomeBlock.QUICK.canHide)
    }

    @Test
    fun moveAndRemoveAndRestoreRoundTrips() {
        val base = HomeBlock.defaultOrder()
        val moved = moveHomeBlock(base, 0, 2)
        assertEquals(HomeBlock.FAVORITES, moved[0])
        assertEquals(HomeBlock.QUICK, moved[1])
        assertEquals(HomeBlock.SEARCH, moved[2])
        assertEquals(base, moveHomeBlock(base, 0, -1)) // out of bounds ignored

        val hidden = removeHomeBlock(removeHomeBlock(base, HomeBlock.QUICK), HomeBlock.POPULAR)
        assertEquals(listOf(HomeBlock.SEARCH, HomeBlock.FAVORITES, HomeBlock.FEATURES), hidden)

        // Restoring brings blocks back in canonical relative positions among currently visible ones.
        val restoredPopular = restoreHomeBlock(hidden, HomeBlock.POPULAR)
        assertEquals(listOf(HomeBlock.SEARCH, HomeBlock.FAVORITES, HomeBlock.POPULAR, HomeBlock.FEATURES), restoredPopular)
        val restoredAll = restoreHomeBlock(restoredPopular, HomeBlock.QUICK)
        assertEquals(base, restoredAll)
        assertEquals(restoredAll, restoreHomeBlock(restoredAll, HomeBlock.QUICK))
    }

    @Test
    fun normalizeDeduplicatesAndIgnoresUnknownIds() {
        val normalized = normalizeHomeBlockOrder(listOf("bogus", "popular", "popular", "quick"))
        assertEquals(listOf(HomeBlock.SEARCH, HomeBlock.POPULAR, HomeBlock.QUICK, HomeBlock.FEATURES), normalized)
        assertEquals(4, normalized.size)
        assertTrue(HomeBlock.FAVORITES !in normalized)
        assertTrue(normalized.contains(HomeBlock.SEARCH) && normalized.contains(HomeBlock.FEATURES))
    }
}
