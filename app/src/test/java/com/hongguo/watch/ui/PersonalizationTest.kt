// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 个性化背景 / 玻璃前景纯函数单测（JVM，无需 Android 运行时）。
 * 注意：测试包沿用 com.hongguo.watch.ui（历史原因，源码已迁 com.duanjuwu.watch），
 * 被测对象通过完全限定名引用。
 */
class PersonalizationTest {

    private val bg = com.duanjuwu.watch.ui.PersonalBackground
    private val layer = com.duanjuwu.watch.ui.PersonalBackgroundLayer
    private val fg = com.duanjuwu.watch.ui.GlassForeground

    @Test
    fun sampleSize_noDownscaleWhenWithinLimit() {
        assertEquals(1, bg.sampleSize(800, 600, 1600))
        assertEquals(1, bg.sampleSize(1600, 900, 1600))
    }

    @Test
    fun sampleSize_powersOfTwo() {
        // 最长边 3200，限制 1600 → /2
        assertEquals(2, bg.sampleSize(3200, 1800, 1600))
        // 最长边 6400，限制 1600 → /4
        assertEquals(4, bg.sampleSize(6400, 3600, 1600))
        // 最长边 7000，限制 1600 → /4=1750>1600 继续，/8=875<1600 但循环条件在 sample=4 时
        // longest/(4*2)=875<1600 停，故返回 4
        assertEquals(4, bg.sampleSize(7000, 100, 1600))
    }

    @Test
    fun sampleSize_invalidDimensionsReturnOne() {
        assertEquals(1, bg.sampleSize(0, 100, 1600))
        assertEquals(1, bg.sampleSize(-10, 100, 1600))
        assertEquals(1, bg.sampleSize(100, 100, 0))
    }

    @Test
    fun centerCrop_coversDestination() {
        // 照片 1000x1000 铺到 400x800（竖屏表）→ 按高度缩放 0.8，宽 800，左右各裁 200
        val r = layer.centerCrop(1000, 1000, 400, 800)
        assertEquals(0.8f, r[0], 0.0001f)
        assertEquals(-200f, r[1], 0.0001f)
        assertEquals(0f, r[2], 0.0001f)
    }

    @Test
    fun centerCrop_widePhotoOnTallScreen() {
        // 1600x900 → 400x800：按高度 800/900=0.888..，宽 1422，左右裁
        val r = layer.centerCrop(1600, 900, 400, 800)
        assertTrue(r[0] > 0.88f && r[0] < 0.89f)
        assertTrue(r[1] < 0f)
        assertEquals(0f, r[2], 0.0001f)
    }

    @Test
    fun centerCrop_invalidReturnsIdentity() {
        val r = layer.centerCrop(0, 100, 400, 800)
        assertEquals(1f, r[0], 0f)
        assertEquals(0f, r[1], 0f)
        assertEquals(0f, r[2], 0f)
    }

    @Test
    fun strokeRadius_clampedToRange() {
        val d = 2f
        // 极小字号 → clamp 到 1.5*density
        assertEquals(3f, fg.strokeRadiusPx(4f, d), 0.0001f)
        // 极大字号 → clamp 到 4.5*density
        assertEquals(9f, fg.strokeRadiusPx(100f, d), 0.0001f)
        // 中等字号 → 0.16*size，落在区间内
        assertEquals(16f * 0.16f, fg.strokeRadiusPx(16f, 1f), 0.0001f)
    }

    @Test
    fun strokeColor_alphaScalesWithStrengthAndStaysDark() {
        val weak = fg.strokeColor(0f)
        val strong = fg.strokeColor(1f)
        val alphaOf = { c: Int -> (c ushr 24) and 0xFF }
        // alpha 随强度增大
        assertTrue(alphaOf(strong) > alphaOf(weak))
        // RGB 恒为黑（低 24 位为 0）
        assertEquals(0, strong and 0x00FFFFFF)
        // 超范围输入被 clamp
        assertEquals(fg.strokeColor(1f), fg.strokeColor(5f))
        assertEquals(fg.strokeColor(0f), fg.strokeColor(-1f))
    }
}
