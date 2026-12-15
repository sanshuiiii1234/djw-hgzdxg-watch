// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.22.26-beta：刷剧页圆屏精简几何单测。
 *
 * 覆盖：圆屏隐藏次要信息、方屏全保留；圆弧内收随离底距离变化且受上限封顶；
 * 非圆屏（半径 ≤0）一律不内收。
 */
class SwipeRoundLayoutTest {

    @Test
    fun roundHidesAvatarAndHeatButKeepsActions() {
        val vis = SwipeRoundLayout.visibility(round = true)
        // 圆屏：头像与热度让位给真正要点的操作。
        assertEquals(false, vis.avatar)
        assertEquals(false, vis.heat)
        // 简介与展开仍保留：读得全比省空间重要。
        assertEquals(true, vis.desc)
        assertEquals(true, vis.expand)
    }

    @Test
    fun squareKeepsEverything() {
        val vis = SwipeRoundLayout.visibility(round = false)
        assertEquals(true, vis.avatar)
        assertEquals(true, vis.heat)
        assertEquals(true, vis.desc)
        assertEquals(true, vis.expand)
    }

    @Test
    fun noInsetWhenNotRound() {
        // 方屏 / 半径未知：一律不内收，保持现有布局。
        assertEquals(0, SwipeRoundLayout.bottomSideInset(radius = 0, distanceFromBottom = 10, maxInsetPx = 100))
        assertEquals(0, SwipeRoundLayout.railInset(radius = -1, railBottomGapPx = 10, maxInsetPx = 100))
        assertEquals(0, SwipeRoundLayout.captionInset(radius = 0, captionBottomPadPx = 10, maxInsetPx = 100))
    }

    @Test
    fun insetShrinksAsElementMovesAwayFromBottomEdge() {
        // 离底边越近（越靠下），圆弧吃掉的宽度越多；离得远则几乎不内收。
        val radius = 200
        val near = SwipeRoundLayout.bottomSideInset(radius, distanceFromBottom = 20, maxInsetPx = 1000)
        val far = SwipeRoundLayout.bottomSideInset(radius, distanceFromBottom = 180, maxInsetPx = 1000)
        assertTrue("贴底处应内收", near > 0)
        assertTrue("远离底边处内收应更小", near > far)
    }

    @Test
    fun insetIsCappedByMaxInset() {
        // 贴底处内收量很大，但必须被上限封顶，避免把窄表盘内容挤没。
        val radius = 300
        val cap = 40
        val inset = SwipeRoundLayout.bottomSideInset(radius, distanceFromBottom = 5, maxInsetPx = cap)
        assertTrue("内收不得超过上限", inset <= cap)
        assertEquals(cap, inset)
    }

    @Test
    fun maxInsetScalesWithDiameter() {
        // 上限按直径 22% 取整；极小表盘也不为负。
        assertEquals(44, SwipeRoundLayout.maxInset(200))
        assertEquals(0, SwipeRoundLayout.maxInset(0))
    }

    @Test
    fun railAndCaptionInsetAgreeWithBottomSideInset() {
        // 两个便捷入口必须与底层同一口径，避免右栏与文案区内收不一致。
        val radius = 220
        val cap = 60
        assertEquals(
            SwipeRoundLayout.bottomSideInset(radius, 18, cap),
            SwipeRoundLayout.railInset(radius, 18, cap),
        )
        assertEquals(
            SwipeRoundLayout.bottomSideInset(radius, 26, cap),
            SwipeRoundLayout.captionInset(radius, 26, cap),
        )
    }
}
