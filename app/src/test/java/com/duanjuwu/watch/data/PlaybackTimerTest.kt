package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.1.0-beta：播放页定时停止（时长 / 集数）纯逻辑单测。
 */
class PlaybackTimerTest {

    @Test
    fun `仅设置时长_到点前为活动状态且倒计时递减`() {
        val now = 10_000L
        val timer = PlaybackTimer.start(now, minutes = 30, episodes = 0)
        assertTrue(timer.active)
        assertTrue(timer.timeEnabled)
        assertFalse(timer.episodeEnabled)
        assertEquals(now + 30 * 60_000L, timer.deadlineElapsedMs)
        assertEquals(30 * 60_000L, timer.remainingMs(now))
        assertEquals(29 * 60_000L, timer.remainingMs(now + 60_000L))
        assertFalse(timer.isTimeUp(now))
        assertFalse(timer.isTimeUp(now + 30 * 60_000L - 1))
        assertTrue(timer.isTimeUp(now + 30 * 60_000L))
    }

    @Test
    fun `超过截止时间后剩余归零而非负数`() {
        val timer = PlaybackTimer.start(1_000L, minutes = 5, episodes = 0)
        assertEquals(0L, timer.remainingMs(1_000L + 5 * 60_000L + 99_999L))
    }

    @Test
    fun `仅设置集数时不产生时间截止`() {
        val timer = PlaybackTimer.start(1_000L, minutes = 0, episodes = 2)
        assertTrue(timer.active)
        assertFalse(timer.timeEnabled)
        assertTrue(timer.episodeEnabled)
        assertNull(timer.deadlineElapsedMs)
        assertEquals(2, timer.remainingEpisodes)
        assertFalse(timer.isTimeUp(Long.MAX_VALUE))
    }

    @Test
    fun `时长与集数同时设置_两个维度同时生效`() {
        val timer = PlaybackTimer.start(5_000L, minutes = 15, episodes = 3)
        assertEquals(5_000L + 15 * 60_000L, timer.deadlineElapsedMs)
        assertEquals(3, timer.remainingEpisodes)
        assertTrue(timer.timeEnabled && timer.episodeEnabled)
    }

    @Test
    fun `都不设置时为空状态`() {
        val timer = PlaybackTimer.start(1_000L, minutes = 0, episodes = 0)
        assertFalse(timer.active)
        assertEquals(PlaybackTimer.OFF, timer)
        assertNull(timer.remainingMs(1_000L))
        assertFalse(timer.isTimeUp(1_000L))
    }

    @Test
    fun `开始参数超界会被钳制`() {
        val high = PlaybackTimer.start(0L, minutes = 999, episodes = 999)
        assertEquals(PlaybackTimer.MAX_MINUTES * 60_000L, high.deadlineElapsedMs)
        assertEquals(PlaybackTimer.MAX_EPISODES, high.remainingEpisodes)

        val low = PlaybackTimer.start(0L, minutes = -10, episodes = -3)
        assertNull(low.deadlineElapsedMs)
        assertEquals(0, low.remainingEpisodes)
        assertFalse(low.active)
    }

    @Test
    fun `集数定时逐集扣减_最后一集才要求停止`() {
        var timer = PlaybackTimer.start(0L, minutes = 0, episodes = 3)

        val first = timer.onEpisodeFinished()
        assertEquals(2, first.timer.remainingEpisodes)
        assertFalse(first.stop)
        timer = first.timer

        val second = timer.onEpisodeFinished()
        assertEquals(1, second.timer.remainingEpisodes)
        assertFalse(second.stop)
        timer = second.timer

        val third = timer.onEpisodeFinished()
        assertEquals(0, third.timer.remainingEpisodes)
        assertTrue(third.stop)
    }

    @Test
    fun `单集定时在当前集播完时立即停止`() {
        val timer = PlaybackTimer.start(0L, minutes = 0, episodes = 1)
        val result = timer.onEpisodeFinished()
        assertTrue(result.stop)
        assertEquals(0, result.timer.remainingEpisodes)
        assertFalse(result.timer.active)
    }

    @Test
    fun `未启用集数时播完一集不扣减也不停止_时长约束保留`() {
        val timer = PlaybackTimer.start(0L, minutes = 10, episodes = 0)
        val result = timer.onEpisodeFinished()
        assertFalse(result.stop)
        assertEquals(timer, result.timer)
        assertTrue(result.timer.timeEnabled)
    }

    @Test
    fun `同时设置时播完集数会停止_未播完则保留时间约束`() {
        val timer = PlaybackTimer.start(0L, minutes = 60, episodes = 2)

        val first = timer.onEpisodeFinished()
        assertFalse(first.stop)
        assertEquals(1, first.timer.remainingEpisodes)
        assertEquals(60 * 60_000L, first.timer.deadlineElapsedMs)

        val second = first.timer.onEpisodeFinished()
        assertTrue(second.stop)
        assertEquals(0, second.timer.remainingEpisodes)
        // 决策由界面清空整个定时，这里保留剩余字段仅用于展示/测试可观测性
        assertEquals(60 * 60_000L, second.timer.deadlineElapsedMs)
    }

    @Test
    fun `时长步进_零到五分_中间自由加减_封顶上限`() {
        assertEquals(5, PlaybackTimer.stepMinutes(0, 1))
        assertEquals(0, PlaybackTimer.stepMinutes(0, -1))
        assertEquals(30, PlaybackTimer.stepMinutes(25, 1))
        assertEquals(20, PlaybackTimer.stepMinutes(25, -1))
        assertEquals(240, PlaybackTimer.stepMinutes(240, 1))
        assertEquals(0, PlaybackTimer.stepMinutes(5, -1))
        assertEquals(0, PlaybackTimer.stepMinutes(0, -5))
        assertEquals(30, PlaybackTimer.stepMinutes(30, 0))
        assertEquals(240, PlaybackTimer.stepMinutes(10_000, 0))
    }

    @Test
    fun `集数步进_逐集加减并钳制在零到上限`() {
        assertEquals(1, PlaybackTimer.stepEpisodes(0, 1))
        assertEquals(0, PlaybackTimer.stepEpisodes(0, -1))
        assertEquals(2, PlaybackTimer.stepEpisodes(1, 1))
        assertEquals(0, PlaybackTimer.stepEpisodes(1, -1))
        assertEquals(PlaybackTimer.MAX_EPISODES, PlaybackTimer.stepEpisodes(PlaybackTimer.MAX_EPISODES, 1))
        assertEquals(0, PlaybackTimer.stepEpisodes(-5, 0))
    }

    @Test
    fun `倒计时格式化_分秒与小时及向上取整`() {
        assertEquals("00:00", PlaybackTimer.formatRemaining(0L))
        assertEquals("00:00", PlaybackTimer.formatRemaining(-500L))
        assertEquals("00:01", PlaybackTimer.formatRemaining(1L))
        assertEquals("00:01", PlaybackTimer.formatRemaining(500L))
        assertEquals("00:01", PlaybackTimer.formatRemaining(1_000L))
        assertEquals("01:01", PlaybackTimer.formatRemaining(61_000L))
        assertEquals("59:59", PlaybackTimer.formatRemaining(59 * 60_000L + 59_000L))
        assertEquals("1:00:00", PlaybackTimer.formatRemaining(3_600_000L))
        assertEquals("1:00:01", PlaybackTimer.formatRemaining(3_600_500L))
        assertEquals("4:00:00", PlaybackTimer.formatRemaining(240 * 60_000L))
    }
}
