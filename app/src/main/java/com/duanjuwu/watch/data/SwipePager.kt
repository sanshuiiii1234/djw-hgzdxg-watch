// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

/**
 * 刷剧翻页的纯判定：手指位移、屏高、手势时长决定「翻页 / 回弹」。
 *
 * 规则对齐抖音手感：过 16% 屏高算明确意图；短促轻扫（320ms 内且超过 3 倍 slop）
 * 也算翻页，避免小屏上必须划很远。
 */
object SwipePager {

    const val COMMIT_FRACTION = 0.16f
    const val FLICK_MS = 320L

    enum class Direction { NONE, NEXT, PREVIOUS }

    fun decide(
        dy: Float,
        heightPx: Int,
        gestureMs: Long,
        touchSlop: Int,
        canNext: Boolean,
        canPrev: Boolean,
    ): Direction {
        if (heightPx <= 0) return Direction.NONE
        val far = kotlin.math.abs(dy) > heightPx * COMMIT_FRACTION
        val flick = gestureMs in 1..FLICK_MS && kotlin.math.abs(dy) > touchSlop * 3f
        return when {
            dy < 0f && canNext && (far || flick) -> Direction.NEXT
            dy > 0f && canPrev && (far || flick) -> Direction.PREVIOUS
            else -> Direction.NONE
        }
    }

    /** 到达首/末部继续拉时的阻尼，给出「到头了」的手感。 */
    fun dragWithEdgeResistance(dy: Float, canNext: Boolean, canPrev: Boolean, resistance: Float): Float {
        return when {
            dy < 0f && !canNext -> dy * resistance
            dy > 0f && !canPrev -> dy * resistance
            else -> dy
        }
    }
}
