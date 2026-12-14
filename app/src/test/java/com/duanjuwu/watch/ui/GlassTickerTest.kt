// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 玻璃节拍器的纯逻辑单测（JVM，不碰 Choreographer / Drawable）。
 */
class GlassTickerTest {

    @Test
    fun animationsRequireGlassStyleLiveAndTransitions() {
        val style = PersonalGlassMode.style
        val live = PersonalGlassMode.liveEnabled
        val transitions = PageAnim.transitionsEnabled
        try {
            PersonalGlassMode.style = PersonalGlassMode.STYLE_ORIGINAL
            PersonalGlassMode.liveEnabled = true
            PageAnim.transitionsEnabled = true
            assertFalse(GlassTicker.animationsEnabled())

            PersonalGlassMode.style = PersonalGlassMode.STYLE_GLASS
            assertTrue(GlassTicker.animationsEnabled())

            PersonalGlassMode.liveEnabled = false
            assertFalse(GlassTicker.animationsEnabled())

            PersonalGlassMode.liveEnabled = true
            PageAnim.transitionsEnabled = false
            assertFalse(GlassTicker.animationsEnabled())
        } finally {
            PersonalGlassMode.style = style
            PersonalGlassMode.liveEnabled = live
            PageAnim.transitionsEnabled = transitions
        }
    }

    @Test
    fun glassEnabledForMatchesStyleConstants() {
        assertFalse(PersonalGlassMode.glassEnabledFor(PersonalGlassMode.STYLE_ORIGINAL))
        assertTrue(PersonalGlassMode.glassEnabledFor(PersonalGlassMode.STYLE_GLASS))
        assertTrue(PersonalGlassMode.glassEnabledFor(PersonalGlassMode.STYLE_BLUR))
    }

    @Test
    fun restPhaseIsStableMidBand() {
        // 静态玻璃停在流光中段；停摆时各卡片应回到同一相位，避免同屏流光错位。
        val phase = GlassTicker.restPhase()
        assertTrue(phase > 0.2f && phase < 0.5f)
        assertEquals(phase, GlassTicker.restPhase(), 0f)
    }

    @Test
    fun animatedBudgetKeepsListScrollingCheap() {
        // 同屏参与流光的卡片有上限，超出的保持静态玻璃（设置页 6 张卡片同屏时不掉帧）。
        assertTrue(GlassTicker.MAX_ANIMATED in 2..6)
    }
}
