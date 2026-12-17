// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.26.1 光学层参数的纯逻辑单测（JVM，不碰 Canvas/View）。
 * 验证：原生态关闭、Fresnel 四边强弱顺序、内阴影只在受光边、底部反射/顶部聚焦、
 * 以及弹窗加实（alphaBoost）对装饰高光的衰减。
 */
class GlassOpticsTest {

    private val glass = PersonalGlassMode.STYLE_GLASS
    private val blur = PersonalGlassMode.STYLE_BLUR
    private val original = PersonalGlassMode.STYLE_ORIGINAL

    @Test
    fun originalStyleDisablesEveryLayer() {
        val edge = GlassOptics.fresnelEdge(original, 0)
        assertEquals(0, edge.maxAlpha)
        assertEquals(0, GlassOptics.innerShade(original, 0).maxAlpha)
        assertEquals(intArrayOf(0, 0, 0).toList(), GlassOptics.bottomReflectionStops(original, 0).toList())
        assertEquals(intArrayOf(0, 0).toList(), GlassOptics.topFocusStops(original, 0).toList())
    }

    @Test
    fun fresnelTopAndLeftAreBrightest() {
        val e = GlassOptics.fresnelEdge(glass, 0)
        assertTrue("top > left", e.top > e.left)
        assertTrue("left > right", e.left > e.right)
        assertTrue("right > bottom", e.right > e.bottom)
        assertTrue("top is visible", e.top in 1..255)
    }

    @Test
    fun blurStyleHasSofterHighlightThanClearGlass() {
        val clear = GlassOptics.fresnelEdge(glass, 0)
        val frosted = GlassOptics.fresnelEdge(blur, 0)
        assertTrue("blur top softer", frosted.top < clear.top)
        assertTrue("blur left softer", frosted.left < clear.left)
    }

    @Test
    fun innerShadeOnlyOnLitEdges() {
        val s = GlassOptics.innerShade(glass, 0)
        assertTrue("top shade present", s.top > 0)
        assertTrue("left shade present", s.left > 0)
        assertEquals(0, s.right)
        assertEquals(0, s.bottom)
        assertTrue("shade weaker than highlight", s.top < GlassOptics.fresnelEdge(glass, 0).top)
    }

    @Test
    fun bottomReflectionIsCenterPeaked() {
        val r = GlassOptics.bottomReflectionStops(glass, 0)
        assertEquals(3, r.size)
        assertEquals(0, r[0])
        assertEquals(0, r[2])
        assertTrue("peak visible", r[1] in 1..255)
    }

    @Test
    fun topFocusFadesDownward() {
        val f = GlassOptics.topFocusStops(glass, 0)
        assertEquals(2, f.size)
        assertTrue("start brighter than end", f[0] > f[1])
        assertTrue(f[0] in 1..255)
    }

    @Test
    fun alphaBoostAttenuatesDecorativeHighlights() {
        val clearEdge = GlassOptics.fresnelEdge(glass, 0)
        val dialogEdge = GlassOptics.fresnelEdge(glass, 200)
        assertTrue("dialog fresnel weaker", dialogEdge.top < clearEdge.top)
        assertTrue("attenuation is meaningful", dialogEdge.top * 2 < clearEdge.top * 3)
        val dialogShade = GlassOptics.innerShade(glass, 200)
        assertTrue("dialog shade weaker", dialogShade.top < GlassOptics.innerShade(glass, 0).top)
        assertTrue(
            "dialog reflection weaker",
            GlassOptics.bottomReflectionStops(glass, 200)[1] < GlassOptics.bottomReflectionStops(glass, 0)[1],
        )
    }

    @Test
    fun alphaBoostIsClamped() {
        // 极端 alphaBoost 不应产生负 alpha 或超过 255。
        val low = GlassOptics.fresnelEdge(glass, -50)
        val high = GlassOptics.fresnelEdge(glass, 10_000)
        assertEquals(GlassOptics.fresnelEdge(glass, 0).top, low.top)
        assertTrue("clamped non-negative", high.top in 0..255)
    }
}
