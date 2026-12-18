// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 雾面玻璃「背景预模糊」纯函数单测（JVM，无需 Android 运行时）。 */
class BackdropBlurTest {

    @Test
    fun scaleFor_clampsToMaxEdgeAndNeverUpscales() {
        // 480 长边 → 缩到 160：160/480
        assertEquals(160f / 480f, BackdropBlur.scaleFor(480, 480), 0.0001f)
        // 小图不放大
        assertEquals(1f, BackdropBlur.scaleFor(100, 50), 0f)
        // 非法尺寸 / 非法上限安全退回 1
        assertEquals(1f, BackdropBlur.scaleFor(0, 100), 0f)
        assertEquals(1f, BackdropBlur.scaleFor(480, 480, 0), 0f)
    }

    @Test
    fun radiusFor_scalesWithDensityAndClamps() {
        // 160px 缩略图、2x 屏、缩放 1/3：12dp*2*1/3 = 8px
        assertEquals(8, BackdropBlur.radiusFor(160, 160, 2f, 1f / 3f))
        // 极小缩略图：半径不超过短边 1/3，也不小于 2
        assertEquals(6, BackdropBlur.radiusFor(20, 20, 3f, 1f))
        assertEquals(2, BackdropBlur.radiusFor(160, 160, 0f, 0.01f))
    }

    @Test
    fun radiusFor_scalesWithBlurStrengthAndZeroDisables() {
        // 同一尺寸/密度下，强度减半半径减半
        assertEquals(8, BackdropBlur.radiusFor(160, 160, 2f, 1f / 3f, strength = 1f))
        assertEquals(4, BackdropBlur.radiusFor(160, 160, 2f, 1f / 3f, strength = 0.5f))
        // 0% 完全不模糊
        assertEquals(0, BackdropBlur.radiusFor(160, 160, 2f, 1f / 3f, strength = 0f))
        // 越界强度被 clamp
        assertEquals(8, BackdropBlur.radiusFor(160, 160, 2f, 1f / 3f, strength = 5f))
    }

    @Test
    fun resolveBlurStrength_defaultsByStyleAndHonorsSavedValue() {
        // 未自定义：通透 0%，雾面 100%
        assertEquals(0f, PersonalGlassMode.resolveBlurStrength(PersonalGlassMode.BLUR_UNSET, PersonalGlassMode.STYLE_GLASS), 0f)
        assertEquals(1f, PersonalGlassMode.resolveBlurStrength(PersonalGlassMode.BLUR_UNSET, PersonalGlassMode.STYLE_BLUR), 0f)
        // 已自定义：两档共用同一强度，越界 clamp
        assertEquals(0.42f, PersonalGlassMode.resolveBlurStrength(0.42f, PersonalGlassMode.STYLE_GLASS), 0.0001f)
        assertEquals(0.42f, PersonalGlassMode.resolveBlurStrength(0.42f, PersonalGlassMode.STYLE_BLUR), 0.0001f)
        assertEquals(1f, PersonalGlassMode.resolveBlurStrength(2f, PersonalGlassMode.STYLE_GLASS), 0f)
        // 原生风格不算模糊
        assertTrue(!PersonalGlassMode.hasBlurFor(PersonalGlassMode.STYLE_ORIGINAL, 1f))
        assertTrue(PersonalGlassMode.hasBlurFor(PersonalGlassMode.STYLE_GLASS, 0.5f))
        assertTrue(!PersonalGlassMode.hasBlurFor(PersonalGlassMode.STYLE_BLUR, 0f))
    }

    @Test
    fun unifiedGlassStyle_migratesLegacyBlurAndDrivesFrostByStrength() {
        // 旧「雾面」风格值 2 迁移为玻璃风格 1
        assertEquals(PersonalGlassMode.STYLE_GLASS, PersonalGlassMode.normalizeStyleFor(PersonalGlassMode.STYLE_BLUR))
        assertEquals(PersonalGlassMode.STYLE_GLASS, PersonalGlassMode.normalizeStyleFor(PersonalGlassMode.STYLE_GLASS))
        assertEquals(PersonalGlassMode.STYLE_ORIGINAL, PersonalGlassMode.normalizeStyleFor(PersonalGlassMode.STYLE_ORIGINAL))
        // 卡片磨砂程度跟滑块强度走：0 = 通透，1 = 雾面，中间连续过渡
        assertEquals(0f, PersonalGlassMode.frostAmountFor(PersonalGlassMode.STYLE_GLASS, 0f), 0f)
        assertEquals(1f, PersonalGlassMode.frostAmountFor(PersonalGlassMode.STYLE_GLASS, 1f), 0f)
        assertEquals(0.35f, PersonalGlassMode.frostAmountFor(PersonalGlassMode.STYLE_GLASS, 0.35f), 0.0001f)
        assertEquals(0f, PersonalGlassMode.frostAmountFor(PersonalGlassMode.STYLE_ORIGINAL, 1f), 0f)
    }

    @Test
    fun blurArgb_uniformImageUnchanged() {
        val w = 9
        val h = 7
        val color = 0xFF3C4A5A.toInt()
        val pixels = IntArray(w * h) { color }
        BackdropBlur.blurArgb(pixels, w, h, radius = 3)
        assertTrue(pixels.all { it == color })
    }

    @Test
    fun blurArgb_radiusZeroOrInvalidDoesNothing() {
        val pixels = intArrayOf(0xFF102030.toInt(), 0xFF405060.toInt(), 0xFF708090.toInt(), 0xFFA0B0C0.toInt())
        val copy = pixels.copyOf()
        BackdropBlur.blurArgb(pixels, 2, 2, radius = 0)
        assertTrue(pixels.contentEquals(copy))
        BackdropBlur.blurArgb(pixels, 0, 0, radius = 3)
        assertTrue(pixels.contentEquals(copy))
        // 数组比声明尺寸短：直接跳过，不越界
        BackdropBlur.blurArgb(pixels, 4, 4, radius = 3)
        assertTrue(pixels.contentEquals(copy))
    }

    @Test
    fun blurArgb_smoothsHardEdgeKeepsAlphaAndEdges() {
        val w = 21
        val h = 21
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            if (x < 10) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        }
        BackdropBlur.blurArgb(pixels, w, h, radius = 2)
        val row = 10
        // 边界 clamp：最左列仍是纯白、最右列仍是纯黑（不出现暗边）
        assertEquals(0xFFFFFFFF.toInt(), pixels[row * w + 0])
        assertEquals(0xFF000000.toInt(), pixels[row * w + (w - 1)])
        // 交界处被平滑成灰阶
        val edge = pixels[row * w + 10] and 0xFF
        assertTrue("edge should be smoothed, got $edge", edge in 1..254)
        // 整张图 alpha 仍为不透明
        assertTrue(pixels.all { ((it ushr 24) and 0xFF) == 0xFF })
    }

    @Test
    fun backdropKeyDistinguishesSizeAndStyle() {
        val glass = PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_GLASS)
        val blur = PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_BLUR)
        val original = PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_ORIGINAL)
        val bigger = PersonalBackgroundLayer.backdropKeyOf(540, 480, PersonalGlassMode.STYLE_BLUR)
        assertNotEquals(glass, blur)
        assertNotEquals(glass, original)
        assertNotEquals(blur, bigger)
        // 模糊强度变化需要重算背景缓存
        val half = PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_BLUR, 50)
        assertNotEquals(blur, half)
        assertEquals(
            PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_BLUR, 100),
            PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_BLUR, 100),
        )
        assertNotEquals(
            blur,
            PersonalBackgroundLayer.backdropKeyOf(480, 480, PersonalGlassMode.STYLE_BLUR, 100),
        )
        // 越界风格值被 clamp 成同一 key
        assertEquals(blur, PersonalBackgroundLayer.backdropKeyOf(480, 480, 99))
    }
}
