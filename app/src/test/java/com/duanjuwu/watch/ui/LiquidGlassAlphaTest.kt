package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassAlphaTest {
    @Test
    fun boostedAlpha_keepsCardLookWhenNoBoost() {
        assertEquals(0x54, boostedAlpha(0x54, 0xEA, 0))
        assertEquals(0x30, boostedAlpha(0x30, 0xDA, 0))
    }

    @Test
    fun boostedAlpha_reachesDialogTargetAtFullBoost() {
        // boost=100（弹窗）抬到目标不透明度，正文在虚化背景上可读
        assertEquals(0xEA, boostedAlpha(0x54, 0xEA, 100))
        assertEquals(0xDA, boostedAlpha(0x30, 0xDA, 100))
        assertEquals(0xE6, boostedAlpha(0x66, 0xE6, 100))
        assertEquals(0xD8, boostedAlpha(0x52, 0xD8, 100))
        // 磨砂底在弹窗下不低于 ~85% 不透明（此前只有 32–43%，底下文字整片透出）
        assertTrue(boostedAlpha(0x66, 0xE6, 100) >= 0xD8)
        assertTrue(boostedAlpha(0x52, 0xD8, 100) >= 0xD0)
        assertTrue(boostedAlpha(0x6E, 0xE8, 100) >= 0xD8)
    }

    @Test
    fun boostedAlpha_isMonotonicAndClamped() {
        assertEquals(0x9F, boostedAlpha(0x54, 0xEA, 50))
        assertEquals(0xEA, boostedAlpha(0x54, 0xEA, 250))
        assertTrue(boostedAlpha(0x54, 0xEA, 80) > boostedAlpha(0x54, 0xEA, 40))
    }
}
