// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

/**
 * 个性化视觉风格的运行时全局状态，由 WatchDisplayActivity 从 DataStore 注入。
 * 所有玻璃/背景/描边字控件逐帧读取这里，决定是否启用、用哪种形态。
 */
object PersonalGlassMode {
    /** 原生风格（默认）：无玻璃、无自定义背景、原样文字。 */
    const val STYLE_ORIGINAL = 0
    /**
     * 全局玻璃风格：照片背景可调模糊，滑块 0% 呈现「通透」、100% 呈现「雾面」，
     * 卡片静态材质随模糊强度平滑过渡（不再拆成两档风格）。
     */
    const val STYLE_GLASS = 1
    /**
     * 旧版独立「雾面」风格值，仅用于兼容旧数据读取（映射为玻璃风格 + 100% 模糊），
     * 新代码不再写入该值。
     */
    const val STYLE_BLUR = 2

    /** 背景模糊强度未自定义（沿用默认：玻璃风格 0%，保持通透原观感）。 */
    const val BLUR_UNSET = -1f

    /** 当前视觉风格；默认原生。 */
    @Volatile
    var style: Int = STYLE_ORIGINAL

    /**
     * 当前生效的背景模糊强度 0..1（0 = 通透清晰，1 = 最强烈雾面）。
     * 由个性化页滑块调节：同时驱动照片背景预模糊强度与玻璃卡片材质（通透 ↔ 雾面）。
     */
    @Volatile
    var blurStrength: Float = 0f

    /** 实时渲染流光开关；仍受 PageAnim.transitionsEnabled 总开关约束。 */
    @Volatile
    var liveEnabled: Boolean = true

    /** 是否已设置照片背景（供玻璃控件判断是否走照片态）。 */
    @Volatile
    var photoBackgroundActive: Boolean = false

    /** 是否启用玻璃观感（玻璃风格，含旧雾面值迁移；原生风格恒 false）。 */
    val glassEnabled: Boolean get() = style == STYLE_GLASS || style == STYLE_BLUR

    /** 给定风格是否启用玻璃观感（缓存预热时用，避免先写全局再判断）。 */
    fun glassEnabledFor(value: Int): Boolean = value == STYLE_GLASS || value == STYLE_BLUR

    /** 规范化旧风格值：旧「雾面」合并进玻璃风格。 */
    fun normalizeStyleFor(value: Int): Int = if (value == STYLE_BLUR) STYLE_GLASS else value.coerceIn(0, 2)

    /**
     * 把存储值解析为生效模糊强度：
     * 未自定义（负数）时，玻璃默认 0（通透原观感）；旧雾面值兼容为 1（全强度）。
     * 纯函数，便于单测。
     */
    fun resolveBlurStrength(saved: Float, style: Int): Float {
        if (saved >= 0f) return saved.coerceIn(0f, 1f)
        return if (style == STYLE_BLUR) 1f else 0f
    }

    /** 是否启用背景模糊（仅玻璃风格且强度大于 0 时）。 */
    fun hasBlurFor(style: Int, strength: Float): Boolean =
        glassEnabledFor(style) && strength > 0.001f

    /**
     * 卡片磨砂程度 0..1：玻璃风格下与背景模糊共用同一强度
     * （0 = 通透玻璃静态层，1 = 雾面磨砂静态层，中间为两者渐变）。
     */
    fun frostAmountFor(style: Int, strength: Float): Float =
        if (glassEnabledFor(style)) strength.coerceIn(0f, 1f) else 0f
}
