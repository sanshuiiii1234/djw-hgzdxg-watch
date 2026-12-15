// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import kotlin.math.roundToInt

/**
 * 2.22.26-beta：刷剧页圆屏精简几何（纯计算，便于 JVM 单测）。
 *
 * 圆屏刷剧页的问题：右栏 6 项与底部文案都贴左右下角，会被圆弧裁掉一截，
 * 既点不到也读不全。这里按「控件离屏幕底边多远」算出该高度处圆弧吃掉了多少宽度，
 * 把右栏 / 文案区整体内收，并在空间不足时隐藏次要信息。
 *
 * 圆弧内收复用 [WatchDisplayGeometry.cornerSideInset]：
 * 半径 r 的圆，在距顶/底 `d` 处，弦半宽 = sqrt(d·(2r−d))，内收量 = r − 弦半宽。
 *
 * 方屏（含大圆角）**不走这里**，保持现有布局不变。
 */
internal object SwipeRoundLayout {

    /** 圆屏精简后的可见性：圆屏空间紧张时隐藏次要项，方屏全保留。 */
    data class Visibility(
        val avatar: Boolean,
        val heat: Boolean,
        val desc: Boolean,
        val expand: Boolean,
    )

    /**
     * 圆屏刷剧页各元素是否显示。
     *
     * 头像与热度是「锦上添花」的信息（热度在右栏固定占一格），圆屏上优先让位给
     * 点赞 / 收藏 / 评论 / 换一批 / 不感兴趣这五个真正要点的操作。
     */
    fun visibility(round: Boolean): Visibility = if (round) {
        Visibility(avatar = false, heat = false, desc = true, expand = true)
    } else {
        Visibility(avatar = true, heat = true, desc = true, expand = true)
    }

    /**
     * 底部贴边元素在给定「离底边高度」处的单侧内收量（px）。
     *
     * @param radius 圆屏半径（px）；≤0 表示非圆屏，返回 0。
     * @param distanceFromBottom 元素顶边到底边的距离（px），即该元素所在高度。
     * @param maxInsetPx 内收上限：圆屏最窄处也只收到这个值，避免内容被挤成一列。
     */
    fun bottomSideInset(radius: Int, distanceFromBottom: Int, maxInsetPx: Int): Int {
        if (radius <= 0) return 0
        val raw = WatchDisplayGeometry.cornerSideInset(radius, distanceFromBottom.coerceAtLeast(0))
        return raw.coerceIn(0, maxInsetPx.coerceAtLeast(0))
    }

    /**
     * 右栏底部内收：右栏整体贴底，要让**最底一项**也落在圆弧内，
     * 取「右栏底边所在高度」的内收量（最靠下 → 内收最大）。
     */
    fun railInset(radius: Int, railBottomGapPx: Int, maxInsetPx: Int): Int =
        bottomSideInset(radius, railBottomGapPx, maxInsetPx)

    /**
     * 文案区内收：文案块比右栏矮，但它的**顶边**离底边更远、底边贴得更近，
     * 因此取文案块自身底边（最小距离）处的内收，保证最下面一行也读得全。
     */
    fun captionInset(radius: Int, captionBottomPadPx: Int, maxInsetPx: Int): Int =
        bottomSideInset(radius, captionBottomPadPx, maxInsetPx)

    /**
     * 圆屏内收上限：按直径比例封顶，避免把窄表盘的内容挤没。
     *
     * 直径的 22% 约等于「圆弧在底栏高度处吃掉的宽度」量级，超过就得不偿失。
     */
    fun maxInset(diameterPx: Int): Int = (diameterPx * 0.22f).roundToInt().coerceAtLeast(0)
}
