// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 玻璃前景「白色半透明」映射的纯逻辑单测（JVM，不碰 View）。
 */
class GlassForegroundTest {

    @Test
    fun neutralTextBecomesFrostedWhite() {
        // 中性灰/白正文：RGB 映射为白，只留半透明层级。
        val c = GlassForeground.frostedColor(0xFF9AA0A6.toInt())
        assertEquals(0xFF, c and 0xFF)
        assertEquals(0xFF, (c ushr 8) and 0xFF)
        assertEquals(0xFF, (c ushr 16) and 0xFF)
    }

    @Test
    fun accentColorBecomesTranslucentGray() {
        // 2.22.8 纠偏：金色/黄色强调色不再保留色相，转成中性半透明灰，避免玻璃上扎眼违和。
        val accent = 0xFFFFC93C.toInt()
        val c = GlassForeground.frostedColor(accent, 1f)
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        // RGB 三通道相等（中性灰），且落在偏亮但不过曝的区间。
        assertEquals(r, g)
        assertEquals(g, b)
        assertEquals(true, r in 0x96..0xC4)
        // alpha 半透明：低于全不透明，但仍在可读下限之上。
        val alpha = (c ushr 24) and 0xFF
        assertEquals(true, alpha in 0x40..0xE6)
        // 强度降低只降 alpha，灰阶不变。
        val half = GlassForeground.frostedColor(accent, 0.5f)
        assertEquals(r, (half ushr 16) and 0xFF)
        assertEquals(true, alpha > ((half ushr 24) and 0xFF))
    }

    @Test
    fun brighterOriginalGetsHigherAlpha() {
        val primary = GlassForeground.frostedColor(0xFFFFFFFF.toInt())
        val secondary = GlassForeground.frostedColor(0xFF9AA0A6.toInt())
        val alphaPrimary = (primary ushr 24) and 0xFF
        val alphaSecondary = (secondary ushr 24) and 0xFF
        // 纯白原色落在 alpha 上限（约 0.95）
        assertEquals(true, alphaPrimary in 0xF0..0xFF)
        assertEquals(true, alphaPrimary > alphaSecondary)
        // 次要文字仍需保持在可读下限之上
        assertEquals(true, alphaSecondary >= 0x99)
    }

    @Test
    fun nearTransparentOriginalIsUntouched() {
        val hidden = 0x10FFFFFF
        assertEquals(hidden, GlassForeground.frostedColor(hidden))
    }

    @Test
    fun strengthScalesAlpha() {
        val full = GlassForeground.frostedColor(0xFF888888.toInt(), 1f)
        val half = GlassForeground.frostedColor(0xFF888888.toInt(), 0.5f)
        assertEquals(true, ((full ushr 24) and 0xFF) > ((half ushr 24) and 0xFF))
    }

    @Test
    fun strokeRadiusIsClamped() {
        val density = 3f
        val small = GlassForeground.strokeRadiusPx(6f, density)
        val huge = GlassForeground.strokeRadiusPx(64f, density)
        // 下限 1.5*density、上限 4.5*density
        assertEquals(true, small >= 1.5f * density)
        assertEquals(true, huge <= 4.5f * density)
    }

    @Test
    fun glassChipsAreTranslucentNeutralGray() {
        // 2.22.8：选项块（选集格/清晰度档）金黄实心改成半透明中性灰，透出玻璃后面的画面。
        val selected = glassChipColor(true)
        val normal = glassChipColor(false)
        // 三通道相等（中性灰，无色相）。
        fun isNeutral(c: Int): Boolean {
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            return r == g && g == b
        }
        assertEquals(true, isNeutral(selected))
        assertEquals(true, isNeutral(normal))
        // 都是半透明（alpha < 0xFF）。
        assertEquals(true, ((selected ushr 24) and 0xFF) < 0xFF)
        assertEquals(true, ((normal ushr 24) and 0xFF) < 0xFF)
        // 选中态比未选中态更实、更亮，保留层级。
        assertEquals(true, ((selected ushr 24) and 0xFF) > ((normal ushr 24) and 0xFF))
        assertEquals(true, (selected and 0xFF) > (normal and 0xFF))
    }
}
