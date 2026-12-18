// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import kotlin.math.max
import kotlin.math.min

/**
 * 液态玻璃「光学层」参数（纯逻辑，JVM 单测友好，不碰 Canvas/Android）。
 *
 * 参考 Kasumi 1.4.2 / NEORUAA-Glasmio 对 iOS 27 Liquid Glass 的拆解，提炼出四类
 * 可用 Canvas 近似的光学特征（真折射需 AGSL/GLES + API 33+，本项目 minSdk 24 只能画观感）：
 *
 *  1. **Fresnel 边缘高光**：一条很窄的亮线（顶/左最强，右下更弱）——玻璃切边受光。
 *  2. **内侧暗边（内阴影）**：紧挨亮线内侧一条更窄的暗线——玻璃"切入"的厚度。
 *     亮线与暗线相邻，两者对比即厚度错觉；中间大片区域保持通透。
 *  3. **底部反射带**：底缘一道集中的柔光（iOS 玻璃的"底部聚光"）。
 *  4. **顶部聚焦高光**：顶面一条更集中的高光，模拟光从上方进入玻璃。
 *
 * 2.26.4 调整：用户反馈"边缘不透明、整体发灰"。本版目标是**尽可能透明**：
 * 亮边收窄（[RIM_BAND_DP] 6→3dp）、alpha 大幅下调，让壁纸清楚透出；厚度改由
 * 「细亮线 + 细暗线」的对比承担，而不是靠大面积白边。底色/柔光/聚光在
 * `LiquidGlassDrawable` 同步压低。
 *
 * 所有值是 0..255 的 alpha。函数按 [style]（原生态恒 0）、[alphaBoost]（弹窗加实）、
 * [blur]（高斯风格）分流，保证与现有 `LiquidGlassDrawable.baseAlphas` 同源、可回退。
 */
object GlassOptics {

    /** 一条边的光学高光 alpha 集合。 */
    data class Edge(
        val top: Int,
        val left: Int,
        val right: Int,
        val bottom: Int,
    ) {
        internal val maxAlpha: Int get() = maxOf(top, left, right, bottom)
    }

    /**
     * Fresnel 轮廓高光（画在描边内侧一圈的**细亮线**）。
     * 顶边最亮，其次左边（光从左上打来），右边与底边更弱。
     * 2.26.4：alpha 从顶 0xBC 压到 0x78、带宽从 6dp 收到 3dp——从"宽白框"变成"细亮线"。
     * 高斯风格整体收敛一点（毛玻璃的镜面高光更散），弹窗加实时同步衰减，避免盖住文字。
     */
    fun fresnelEdge(style: Int, alphaBoost: Int): Edge {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return Edge(0, 0, 0, 0)
        val blur = style == PersonalGlassMode.STYLE_BLUR
        // 弹窗 alphaBoost 越大，装饰高光越弱：0x40..0xFF 线性压到 ~35%。
        val k = decorScale(alphaBoost)
        fun a(v: Int) = (v * k).toInt().coerceIn(0, 0xFF)
        // 2.26.5：过渡再收敛——峰值压低约 1/3、带宽 3→2.5dp，边界不再是一条明显亮带。
        return Edge(
            top = a(if (blur) 0x40 else 0x50),
            left = a(if (blur) 0x2C else 0x38),
            right = a(if (blur) 0x1A else 0x20),
            bottom = a(if (blur) 0x14 else 0x18),
        )
    }

    /**
     * 内侧暗边 alpha（紧挨亮线内侧的一条更窄暗线，暗示玻璃厚度）。
     * 只有顶/左两条受光边才配暗边——有明有暗才有"切入"的体积感。
     * 2.26.4：底色变透后，这条暗线是厚度的主要来源，alpha 相对略提（0x2E→0x38）。
     */
    fun innerShade(style: Int, alphaBoost: Int): Edge {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return Edge(0, 0, 0, 0)
        val k = decorScale(alphaBoost)
        fun a(v: Int) = (v * k).toInt().coerceIn(0, 0xFF)
        // 2.26.5：暗边同步压低，避免亮线收细后暗边反而显得突兀。
        return Edge(
            top = a(0x22),
            left = a(0x16),
            right = 0,
            bottom = 0,
        )
    }

    /**
     * 底部反射带三段 alpha（透明 → 峰值 → 透明），画在卡片底部约 [BOTTOM_SPECULAR_FRACTION] 高度。
     * 2.26.4：峰值 0x32→0x20，范围收窄，避免底缘发白。
     */
    fun bottomReflectionStops(style: Int, alphaBoost: Int): IntArray {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return intArrayOf(0, 0, 0)
        val blur = style == PersonalGlassMode.STYLE_BLUR
        val k = decorScale(alphaBoost)
        val peak = ((if (blur) 0x12 else 0x18) * k).toInt().coerceIn(0, 0xFF)
        return intArrayOf(0, peak, 0)
    }

    /**
     * 顶部聚焦高光两段 alpha：起始更亮、向下收敛。
     * 与现有顶部柔光叠加，让"顶面"更聚焦。
     * 2.26.4：起始 0x66→0x3C，收敛更快，保持通透。
     */
    fun topFocusStops(style: Int, alphaBoost: Int): IntArray {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return intArrayOf(0, 0)
        val blur = style == PersonalGlassMode.STYLE_BLUR
        val k = decorScale(alphaBoost)
        val start = ((if (blur) 0x22 else 0x2A) * k).toInt().coerceIn(0, 0xFF)
        val end = ((if (blur) 0x06 else 0x08) * k).toInt().coerceIn(0, 0xFF)
        return intArrayOf(start, end)
    }

    /** 装饰高光随弹窗加实的衰减系数：alphaBoost=0 → 1.0；=255 → 0.35。 */
    private fun decorScale(alphaBoost: Int): Float {
        val b = max(0, min(255, alphaBoost))
        return 1f - (b / 255f) * 0.65f
    }

    /** 底部反射带占卡片高度比例（2.26.4：0.24→0.16，更集中）。 */
    const val BOTTOM_SPECULAR_FRACTION = 0.16f
    /** 内侧暗边/高光带的宽度（dp）（2.26.5：3→2.5，进一步收细过渡带）。 */
    const val RIM_BAND_DP = 2.5f
    /** 内侧暗边相对高光带的宽度系数（更窄）。 */
    const val INNER_SHADE_RATIO = 0.5f
}
