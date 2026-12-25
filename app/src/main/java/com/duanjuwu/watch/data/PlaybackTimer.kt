package com.duanjuwu.watch.data

import java.util.Locale

/**
 * 播放页定时停止（3.1.0-beta）。
 *
 * 两种约束可单独或同时启用：
 *  - 时长：到 [deadlineElapsedMs]（elapsedRealtime 基准，含休眠）后暂停播放；
 *  - 集数：完整播完 [remainingEpisodes] 集后不再续播下一集。
 *
 * 任一条件先满足即停止；两个维度都关闭时 [active] 为 false。
 * 纯数据与纯函数，便于 JVM 单测；真正暂停与界面提示由 PlayerActivity 负责。
 */
data class PlaybackTimer(
    val deadlineElapsedMs: Long? = null,
    val remainingEpisodes: Int = 0,
) {
    val active: Boolean
        get() = deadlineElapsedMs != null || remainingEpisodes > 0

    val timeEnabled: Boolean
        get() = deadlineElapsedMs != null

    val episodeEnabled: Boolean
        get() = remainingEpisodes > 0

    /** 距离到点还剩多少毫秒；未设置时长返回 null，已到点归零。 */
    fun remainingMs(nowElapsedMs: Long): Long? =
        deadlineElapsedMs?.let { (it - nowElapsedMs).coerceAtLeast(0L) }

    fun isTimeUp(nowElapsedMs: Long): Boolean =
        deadlineElapsedMs?.let { nowElapsedMs >= it } == true

    /**
     * 一整集播完时调用：扣减剩余集数；若扣完则 [EpisodeTransition.stop] 为 true，
     * 调用方应停止续播并清空定时。未启用集数定时（剩余 0）时不扣减也不停止。
     */
    fun onEpisodeFinished(): EpisodeTransition {
        if (remainingEpisodes <= 0) return EpisodeTransition(this, stop = false)
        val left = remainingEpisodes - 1
        return EpisodeTransition(copy(remainingEpisodes = left), stop = left <= 0)
    }

    data class EpisodeTransition(
        val timer: PlaybackTimer,
        val stop: Boolean,
    )

    companion object {
        /** 时长步进：5 分钟一档，自选 5~240 分钟；0 表示不启用时长定时。 */
        const val MINUTE_STEP = 5
        const val MAX_MINUTES = 240
        const val MAX_EPISODES = 30

        val OFF = PlaybackTimer()

        fun start(nowElapsedMs: Long, minutes: Int, episodes: Int): PlaybackTimer {
            val safeMinutes = minutes.coerceIn(0, MAX_MINUTES)
            val safeEpisodes = episodes.coerceIn(0, MAX_EPISODES)
            return PlaybackTimer(
                deadlineElapsedMs = if (safeMinutes > 0) {
                    nowElapsedMs + safeMinutes * 60_000L
                } else {
                    null
                },
                remainingEpisodes = safeEpisodes,
            )
        }

        fun stepMinutes(current: Int, deltaSteps: Int): Int {
            val safe = current.coerceIn(0, MAX_MINUTES)
            if (deltaSteps == 0) return safe
            val next = if (safe == 0) {
                if (deltaSteps > 0) MINUTE_STEP else 0
            } else {
                safe + deltaSteps * MINUTE_STEP
            }
            return next.coerceIn(0, MAX_MINUTES)
        }

        fun stepEpisodes(current: Int, delta: Int): Int =
            (current.coerceIn(0, MAX_EPISODES) + delta).coerceIn(0, MAX_EPISODES)

        /** 倒计时文本：不足 1 小时为 MM:SS，达到 1 小时为 H:MM:SS；向上取整避免提前显示 00:00。 */
        fun formatRemaining(ms: Long): String {
            val totalSec = ((ms.coerceAtLeast(0L) + 999L) / 1000L).coerceAtLeast(0L)
            val hours = totalSec / 3600L
            val minutes = (totalSec % 3600L) / 60L
            val seconds = totalSec % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
