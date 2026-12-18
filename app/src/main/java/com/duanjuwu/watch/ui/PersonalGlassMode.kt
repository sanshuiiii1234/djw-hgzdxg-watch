// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

/**
 * 个性化视觉风格的运行时全局状态，由 WatchDisplayActivity 从 DataStore 注入。
 * 所有玻璃/背景/描边字控件逐帧读取这里，决定是否启用、用哪种形态。
 */
object PersonalGlassMode {
    /** 原生风格（默认）：无玻璃、无自定义背景、原样文字。 */
    const val STYLE_ORIGINAL = 0
    /** 全局透明玻璃：卡片通透可透出自定义照片背景，前景玻璃描边字。 */
    const val STYLE_GLASS = 1
    /** 全局雾面玻璃：照片背景预模糊 + 乳白磨砂卡片材质（与通透并存）。 */
    const val STYLE_BLUR = 2

    /** 背景模糊强度未自定义（沿用风格默认：通透 0%，雾面 100%）。 */
    const val BLUR_UNSET = -1f

    /** 当前视觉风格；默认原生。 */
    @Volatile
    var style: Int = STYLE_ORIGINAL

    /**
     * 当前生效的背景模糊强度 0..1（0 = 清晰原图，1 = 最强虚化）。
     * 由个性化页滑块调节；通透与雾面共用，雾面仅默认更强且卡片为磨砂材质。
     */
    @Volatile
    var blurStrength: Float = 0f

    /** 实时渲染流光开关；仍受 PageAnim.transitionsEnabled 总开关约束。 */
    @Volatile
    var liveEnabled: Boolean = true

    /** 是否已设置照片背景（供玻璃控件判断是否走照片态）。 */
    @Volatile
    var photoBackgroundActive: Boolean = false

    /** 是否启用玻璃观感（风格 1/2 才启用；原生风格恒 false）。 */
    val glassEnabled: Boolean get() = style == STYLE_GLASS || style == STYLE_BLUR

    /** 给定风格是否启用玻璃观感（缓存预热时用，避免先写全局再判断）。 */
    fun glassEnabledFor(value: Int): Boolean = value == STYLE_GLASS || value == STYLE_BLUR

    /** 是否为雾面玻璃风格（磨砂卡片材质；背景模糊强度可另行调节）。 */
    val blurEnabled: Boolean get() = style == STYLE_BLUR

    /**
     * 把存储值解析为生效模糊强度：
     * 未自定义（负数）时，通透默认 0（保持原观感）、雾面默认 1（全强度虚化）。
     * 纯函数，便于单测。
     */
    fun resolveBlurStrength(saved: Float, style: Int): Float {
        if (saved >= 0f) return saved.coerceIn(0f, 1f)
        return if (style == STYLE_BLUR) 1f else 0f
    }

    /** 是否启用模糊（仅玻璃风格且强度大于 0 时）。 */
    fun hasBlurFor(style: Int, strength: Float): Boolean =
        glassEnabledFor(style) && strength > 0.001f
}
