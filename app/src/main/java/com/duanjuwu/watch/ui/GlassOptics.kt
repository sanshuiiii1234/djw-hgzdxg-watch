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
 *  1. **Fresnel 边缘高光**：玻璃边缘受光比中心强，四条边亮度不同（顶/左最强，右下更弱），
 *     形成一圈"厚度受光"的轮廓。
 *  2. **内侧暗边（内阴影）**：紧挨高光内侧有一道很淡的暗线，读起来像玻璃切入底板的厚度。
 *  3. **底部反射带**：玻璃底缘会反射一道柔光（iOS 玻璃的"底部聚光"）。
 *  4. **顶部聚焦高光**：顶面一条更集中的高光，模拟光从上方进入玻璃。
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
     * Fresnel 轮廓高光（画在描边内侧一圈）。
     * 顶边最亮，其次左边（光从左上打来），右边与底边更弱。
     * 高斯风格整体收敛一点（毛玻璃的镜面高光更散），弹窗加实时同步衰减，避免盖住文字。
     */
    fun fresnelEdge(style: Int, alphaBoost: Int): Edge {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return Edge(0, 0, 0, 0)
        val blur = style == PersonalGlassMode.STYLE_BLUR
        // 弹窗 alphaBoost 越大，装饰高光越弱：0x40..0xFF 线性压到 ~35%。
        val k = decorScale(alphaBoost)
        fun a(v: Int) = (v * k).toInt().coerceIn(0, 0xFF)
        return Edge(
            top = a(if (blur) 0xA0 else 0xBC),
            left = a(if (blur) 0x74 else 0x8C),
            right = a(if (blur) 0x3C else 0x4A),
            bottom = a(if (blur) 0x30 else 0x3C),
        )
    }

    /**
     * 内侧暗边 alpha（紧挨高光内侧的一道淡暗线，暗示玻璃厚度）。
     * 只有顶/左两条受光边才配暗边——有明有暗才有"切入"的体积感。
     */
    fun innerShade(style: Int, alphaBoost: Int): Edge {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return Edge(0, 0, 0, 0)
        val k = decorScale(alphaBoost)
        fun a(v: Int) = (v * k).toInt().coerceIn(0, 0xFF)
        return Edge(
            top = a(0x2E),
            left = a(0x20),
            right = 0,
            bottom = 0,
        )
    }

    /**
     * 底部反射带三段 alpha（透明 → 峰值 → 透明），画在卡片底部约 [BOTTOM_SPECULAR_FRACTION] 高度。
     */
    fun bottomReflectionStops(style: Int, alphaBoost: Int): IntArray {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return intArrayOf(0, 0, 0)
        val blur = style == PersonalGlassMode.STYLE_BLUR
        val k = decorScale(alphaBoost)
        val peak = ((if (blur) 0x24 else 0x32) * k).toInt().coerceIn(0, 0xFF)
        return intArrayOf(0, peak, 0)
    }

    /**
     * 顶部聚焦高光两段 alpha：起始更亮、向下收敛。
     * 与现有顶部柔光叠加，让"顶面"更聚焦。
     */
    fun topFocusStops(style: Int, alphaBoost: Int): IntArray {
        if (style == PersonalGlassMode.STYLE_ORIGINAL) return intArrayOf(0, 0)
        val blur = style == PersonalGlassMode.STYLE_BLUR
        val k = decorScale(alphaBoost)
        val start = ((if (blur) 0x50 else 0x66) * k).toInt().coerceIn(0, 0xFF)
        val end = ((if (blur) 0x10 else 0x14) * k).toInt().coerceIn(0, 0xFF)
        return intArrayOf(start, end)
    }

    /** 装饰高光随弹窗加实的衰减系数：alphaBoost=0 → 1.0；=255 → 0.35。 */
    private fun decorScale(alphaBoost: Int): Float {
        val b = max(0, min(255, alphaBoost))
        return 1f - (b / 255f) * 0.65f
    }

    /** 底部反射带占卡片高度比例。 */
    const val BOTTOM_SPECULAR_FRACTION = 0.24f
    /** 内侧暗边/高光带的宽度（dp）。 */
    const val RIM_BAND_DP = 6f
    /** 内侧暗边相对高光带的宽度系数（更窄）。 */
    const val INNER_SHADE_RATIO = 0.5f
}
