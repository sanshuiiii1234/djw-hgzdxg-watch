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
    fun accentColorKeepsItsHue() {
        // 强调色（金黄 #FFC93C）：保留原色相，不被抹成灰白。
        val accent = 0xFFFFC93C.toInt()
        val c = GlassForeground.frostedColor(accent, 1f)
        assertEquals(0x3C, c and 0xFF)
        assertEquals(0xC9, (c ushr 8) and 0xFF)
        assertEquals(0xFF, (c ushr 16) and 0xFF)
        // 强度降低只降 alpha，不改色相。
        val half = GlassForeground.frostedColor(accent, 0.5f)
        assertEquals(0x3C, half and 0xFF)
        assertEquals(true, ((c ushr 24) and 0xFF) >= ((half ushr 24) and 0xFF))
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
}
