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

    /** 当前视觉风格；默认原生。 */
    @Volatile
    var style: Int = STYLE_ORIGINAL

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

    /** 是否为雾面玻璃风格（背景预模糊 + 磨砂卡片材质）。 */
    val blurEnabled: Boolean get() = style == STYLE_BLUR
}
