// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTapGestureTest {

    @Test
    fun `first tap starts a chain`() {
        assertEquals(1, SwipeTapGesture.nextChain(lastTapAt = 0L, now = 1_000L, chain = 0))
        assertEquals(1, SwipeTapGesture.nextChain(lastTapAt = 1_000L, now = 2_000L, chain = 3))
    }

    @Test
    fun `tap inside window chains`() {
        assertEquals(2, SwipeTapGesture.nextChain(lastTapAt = 1_000L, now = 1_100L, chain = 1))
        assertEquals(3, SwipeTapGesture.nextChain(lastTapAt = 1_000L, now = 1_050L, chain = 2))
    }

    @Test
    fun `window boundary counts as chained`() {
        val window = SwipeTapGesture.WINDOW_MS
        assertEquals(2, SwipeTapGesture.nextChain(1_000L, 1_000L + window, chain = 1))
    }

    @Test
    fun `one millisecond past window restarts`() {
        val window = SwipeTapGesture.WINDOW_MS
        assertEquals(1, SwipeTapGesture.nextChain(1_000L, 1_000L + window + 1, chain = 1))
    }

    @Test
    fun `two or more taps mean favorite`() {
        assertFalse(SwipeTapGesture.isFavorite(1))
        assertTrue(SwipeTapGesture.isFavorite(2))
        assertTrue(SwipeTapGesture.isFavorite(3))
    }

    @Test
    fun `suppress window covers the tail of a burst`() {
        assertEquals(SwipeTapGesture.WINDOW_MS * 2, SwipeTapGesture.suppressMs())
    }
}
