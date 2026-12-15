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
    fun accentColorBecomesFrostedGray() {
        // 2.22.13-beta：用户要求「所有黄色图标文字改为灰色半透明，滑块同理」。
        // 金黄强调色映射成**中性灰**半透明（三通道相等、无色相），不再是白色。
        val accent = 0xFFFFC93C.toInt()
        val c = GlassForeground.frostedColor(accent, 1f)
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        assertEquals(r, g)
        assertEquals(g, b)
        // 灰阶落在中灰区间：明显不是白（< 0xF0），也不是深灰（> 0x80）。
        assertEquals(true, r in 0x80..0xF0)
        // 仍是半透明，能透出背景。
        val alpha = (c ushr 24) and 0xFF
        assertEquals(true, alpha in 0x40..0xFF)
        // 强度降低只降 alpha，灰阶 RGB 不变。
        val half = GlassForeground.frostedColor(accent, 0.5f)
        assertEquals(r, (half ushr 16) and 0xFF)
        assertEquals(true, alpha > ((half ushr 24) and 0xFF))
    }

    @Test
    fun neutralTextStaysFrostedWhite() {
        // 白色/灰色前景不受「黄色改灰」影响，仍是白色半透明。
        val c = GlassForeground.frostedColor(0xFF9AA0A6.toInt())
        assertEquals(0xFF, c and 0xFF)
        assertEquals(0xFF, (c ushr 8) and 0xFF)
        assertEquals(0xFF, (c ushr 16) and 0xFF)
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
    fun glassAccentBlocksAreTranslucentGlass() {
        // 2.22.9：金黄实心块（选集格/清晰度档/播放大圆/立即播放）整体替换为通透玻璃，
        // 透出背景、给上面的白色半透明文字留对比度。
        val selected = glassAccentColor(true)
        val normal = glassAccentColor(false)
        // 中性灰阶（三通道相等，无色相）。
        val rs = (selected ushr 16) and 0xFF
        val gs = (selected ushr 8) and 0xFF
        val bs = selected and 0xFF
        assertEquals(rs, gs)
        assertEquals(gs, bs)
        // 都是半透明（alpha < 0xFF），能透出背景。
        assertEquals(true, ((selected ushr 24) and 0xFF) < 0xFF)
        assertEquals(true, ((normal ushr 24) and 0xFF) < 0xFF)
        // 选中态比未选中态更实、更亮，保留层级。
        assertEquals(true, ((selected ushr 24) and 0xFF) > ((normal ushr 24) and 0xFF))
        assertEquals(true, rs > ((normal ushr 16) and 0xFF))
    }

    @Test
    fun accentTintIsDetected() {
        // 首页「搜索」按钮用 backgroundTint=@color/accent，需被识别并替换成玻璃。
        assertEquals(true, isAccentColorInt(0xFFFFC93C.toInt()))
        assertEquals(true, isAccentColorInt(0xFFD9A800.toInt())) // accent_dim
        assertEquals(false, isAccentColorInt(0xFFFFFFFF.toInt()))
        assertEquals(false, isAccentColorInt(0xFF1C1C1E.toInt()))
    }

    @Test
    fun solidFillColorsIgnoresNullAndNonSolidDrawables() {
        // 2.22.10-beta 根因修复的边界：色值匹配遇到「无填充」必须返回空列表，
        // 否则会把视频渐变遮罩 / 无背景的 View 误判成需要玻璃化的实心块。
        assertEquals(emptyList<Int>(), solidFillColors(null))
    }

    @Test
    fun rippleFeedbackYieldsToGlassAccentBlock() {
        // 2.22.23-beta 回归：首页「搜索」按钮打过强调玻璃标记后，玻璃风格的水波纹反馈
        // 必须放手，不能把已挂好的 GlassAccentDrawable 又写回原生水波纹（否则按钮变回金黄）。
        val yield = GlassForeground.shouldYieldRippleToGlass(
            accentTagged = true, slotIsRipple = false, white = true,
        )
        assertEquals(true, yield)
    }

    @Test
    fun rippleFeedbackYieldsWhenSlotIsNotRippleInEitherStyle() {
        // 槽位已非 RippleDrawable（玻璃强调块/面板）时，两种风格都不得写回。
        assertEquals(
            true,
            GlassForeground.shouldYieldRippleToGlass(
                accentTagged = false, slotIsRipple = false, white = true,
            ),
        )
        assertEquals(
            true,
            GlassForeground.shouldYieldRippleToGlass(
                accentTagged = false, slotIsRipple = false, white = false,
            ),
        )
    }

    @Test
    fun rippleFeedbackStillRestoresNativeRippleForAccentBlock() {
        // 原生风格下，打过强调标记但槽位已是原生 RippleDrawable 时仍要照常还原金黄水波纹，
        // 不能因 accentTagged 放手（否则原生反馈丢失）。
        assertEquals(
            false,
            GlassForeground.shouldYieldRippleToGlass(
                accentTagged = true, slotIsRipple = true, white = false,
            ),
        )
    }

    @Test
    fun rippleFeedbackTakesPlainRippleInGlassStyle() {
        // 普通可点控件（非强调块）在玻璃风格下仍要接管成白色水波纹。
        assertEquals(
            false,
            GlassForeground.shouldYieldRippleToGlass(
                accentTagged = false, slotIsRipple = true, white = true,
            ),
        )
    }

    @Test
    fun edgeGlowIsWhiteInGlassAndRestoresNativeColor() {
        // 2.22.24-beta：滚动到边缘的过度滚动发光，玻璃风格改半透明白，
        // 原生风格还原为记录的金黄主题色。用户反馈玻璃 UI 下拉到边缘仍是黄色。
        val accentGold = 0xFFFFC93C.toInt()
        val glass = GlassForeground.edgeGlowColor(true, accentGold)
        val native = GlassForeground.edgeGlowColor(false, accentGold)
        // 玻璃：纯白 RGB + 半透明 alpha。
        assertEquals(0xFF, glass and 0xFF)
        assertEquals(0xFF, (glass ushr 8) and 0xFF)
        assertEquals(0xFF, (glass ushr 16) and 0xFF)
        assertEquals(true, ((glass ushr 24) and 0xFF) in 0x01..0xFE)
        // 原生：原样返回金黄主题色。
        assertEquals(accentGold, native)
    }

    @Test
    fun refreshSpinnerIsWhiteInGlassAndGoldInNative() {
        // 2.22.25-beta：下拉刷新圈 / 转圈加载圈，玻璃风格改不透明白（转圈需清晰），
        // 原生风格还原为金黄主题色。用户反馈"下拉刷新和各个位置的刷新圆圈也要随 UI 变"。
        val accentGold = 0xFFFFC93C.toInt()
        val glass = GlassForeground.refreshSpinnerColor(true, accentGold)
        val native = GlassForeground.refreshSpinnerColor(false, accentGold)
        // 玻璃：不透明白。
        assertEquals(0xFFFFFFFF.toInt(), glass)
        // 原生：原样返回金黄主题色。
        assertEquals(accentGold, native)
    }
}
