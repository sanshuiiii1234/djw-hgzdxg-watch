// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

/**
 * 个性化玻璃的运行时全局开关，由 WatchDisplayActivity 从 DataStore 注入。
 * LiquidGlassDrawable 逐帧动画时读取它，决定是否继续流光。
 */
object PersonalGlassMode {
    /** 实时渲染流光开关；默认开，仍受 PageAnim.transitionsEnabled 总开关约束。 */
    @Volatile
    var liveEnabled: Boolean = true

    /** 是否已设置照片背景（供玻璃控件判断是否走照片态）。 */
    @Volatile
    var photoBackgroundActive: Boolean = false
}
