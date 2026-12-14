// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipePagerTest {

    private val height = 600
    private val slop = 12

    @Test
    fun `small drag springs back`() {
        assertEquals(
            SwipePager.Direction.NONE,
            SwipePager.decide(dy = -60f, heightPx = height, gestureMs = 500L, touchSlop = slop, canNext = true, canPrev = true),
        )
    }

    @Test
    fun `drag past sixteen percent commits next`() {
        assertEquals(
            SwipePager.Direction.NEXT,
            SwipePager.decide(dy = -120f, heightPx = height, gestureMs = 700L, touchSlop = slop, canNext = true, canPrev = true),
        )
    }

    @Test
    fun `quick flick commits even below distance threshold`() {
        assertEquals(
            SwipePager.Direction.NEXT,
            SwipePager.decide(dy = -50f, heightPx = height, gestureMs = 120L, touchSlop = slop, canNext = true, canPrev = true),
        )
    }

    @Test
    fun `slow short drag does not count as flick`() {
        assertEquals(
            SwipePager.Direction.NONE,
            SwipePager.decide(dy = -50f, heightPx = height, gestureMs = 900L, touchSlop = slop, canNext = true, canPrev = true),
        )
    }

    @Test
    fun `downward drag on first item springs back`() {
        assertEquals(
            SwipePager.Direction.NONE,
            SwipePager.decide(dy = 400f, heightPx = height, gestureMs = 200L, touchSlop = slop, canNext = true, canPrev = false),
        )
    }

    @Test
    fun `downward drag on later item goes previous`() {
        assertEquals(
            SwipePager.Direction.PREVIOUS,
            SwipePager.decide(dy = 300f, heightPx = height, gestureMs = 500L, touchSlop = slop, canNext = true, canPrev = true),
        )
    }

    @Test
    fun `zero height never commits`() {
        assertEquals(
            SwipePager.Direction.NONE,
            SwipePager.decide(dy = -500f, heightPx = 0, gestureMs = 100L, touchSlop = slop, canNext = true, canPrev = true),
        )
    }

    @Test
    fun `edge resistance damps overscroll`() {
        assertEquals(-52f, SwipePager.dragWithEdgeResistance(-200f, canNext = false, canPrev = true, resistance = 0.26f), 0.001f)
        assertEquals(-200f, SwipePager.dragWithEdgeResistance(-200f, canNext = true, canPrev = true, resistance = 0.26f), 0.001f)
    }
}
