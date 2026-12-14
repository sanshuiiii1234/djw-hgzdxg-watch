// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

/**
 * 刷剧画面的点按判定（纯逻辑）。
 *
 * 短视频手势惯例：单击暂停，连击点赞。两者共用同一块画面，只能靠时间窗口区分——
 * 第一次抬手先挂起 [WINDOW_MS]，窗口内再抬一次就升级为连击（点赞），
 * 窗口过了才算单击（暂停）。连击后锁 [suppressMs] 一段时间，
 * 否则第三下会被当成新的单击，出现「点赞完又暂停」。
 */
object SwipeTapGesture {

    /** 两击之间的最大间隔；超过就重新从 1 数。 */
    const val WINDOW_MS = 260L

    /** 连击几次算点赞。 */
    const val LIKE_CLICKS = 2

    /** 本次抬手是第几击：窗口内递增，否则重置为 1。 */
    fun nextChain(lastTapAt: Long, now: Long, chain: Int, windowMs: Long = WINDOW_MS): Int {
        val chained = lastTapAt > 0L && chain > 0 && now - lastTapAt in 0..windowMs
        return if (chained) chain + 1 else 1
    }

    /** 是否已达点赞阈值。 */
    fun isLike(chain: Int): Boolean = chain >= LIKE_CLICKS

    /** 点赞后的静默时长：盖住连击余波，避免多余的一击落到暂停上。 */
    fun suppressMs(windowMs: Long = WINDOW_MS): Long = windowMs * 2
}
