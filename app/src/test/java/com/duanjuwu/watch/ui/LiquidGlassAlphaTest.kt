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

    @Test
    fun frostedBoost_keepsLiquidAtZeroAndReadableAtFullBlur() {
        // 通透（模糊 0%）时页面卡片不加实，保持原观感
        assertEquals(0, frostedBoostFor(0, 0f))
        // 模糊调满时页面卡片抬到 80，磨砂底约 77–84% 不透明，白字不再透底
        assertEquals(FROST_READABILITY_BOOST, frostedBoostFor(0, 1f))
        val top = boostedAlpha(0x66, 0xE6, frostedBoostFor(0, 1f))
        val mid = boostedAlpha(0x52, 0xD8, frostedBoostFor(0, 1f))
        assertTrue(top >= 0xC0)
        assertTrue(mid >= 0xB8)
        // 弹窗（100）始终比页面卡片更实，不受模糊强度影响
        assertEquals(100, frostedBoostFor(100, 0f))
        assertEquals(100, frostedBoostFor(100, 1f))
        // 中间强度线性过渡且单调
        assertEquals(40, frostedBoostFor(0, 0.5f))
        assertTrue(frostedBoostFor(0, 0.8f) > frostedBoostFor(0, 0.3f))
    }

    @Test
    fun pickGlassRadiusPrefersOriginalOverFallback() {
        // 指纹胶囊圆角：原生多少，玻璃就用多少，避免「原生 14dp → 玻璃 10dp」变形
        assertEquals(14f, pickGlassRadiusDp(14f, 10f), 0f)
        assertEquals(8f, pickGlassRadiusDp(8f, 10f), 0f)
        // 原生读不到圆角（Button 靠 tint、水波纹等）才回退调用方传入值
        assertEquals(10f, pickGlassRadiusDp(null, 10f), 0f)
        assertEquals(10f, pickGlassRadiusDp(0f, 10f), 0f)
    }

    @Test
    fun cornerRadiusDp_nullDrawableOrInvalidDensityReturnsNull() {
        assertEquals(null, cornerRadiusDpOf(null, 2f))
        assertEquals(null, cornerRadiusDpOf(null, 0f))
    }
}