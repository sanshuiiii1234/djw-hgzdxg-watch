package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 下载进度规则回归测试。
 *
 * 对应历史 bug：进度用 maxOf 做"只增不减"，换线路后进度卡在历史最高值，
 * 出现"进度 100% 却仍在连接下载线路 3/4、速度还在变化"的假象。
 */
class DownloadProgressRulesTest {

    @Test
    fun clampPercent_boundsToRange() {
        assertEquals(0, DownloadProgressRules.clampPercent(-5))
        assertEquals(0, DownloadProgressRules.clampPercent(0))
        assertEquals(37, DownloadProgressRules.clampPercent(37))
        assertEquals(100, DownloadProgressRules.clampPercent(100))
        assertEquals(100, DownloadProgressRules.clampPercent(123))
    }

    @Test
    fun isNewLine_trueOnAnyAttemptChange() {
        assertTrue(DownloadProgressRules.isNewLine(previousAttempt = 0, newAttempt = 1))
        assertTrue(DownloadProgressRules.isNewLine(previousAttempt = 1, newAttempt = 2))
        assertFalse(DownloadProgressRules.isNewLine(previousAttempt = 2, newAttempt = 2))
        // 并发竞速可能出现「先 2 后 1」的回退顺序，同样属于换线，进度必须归零
        assertTrue(DownloadProgressRules.isNewLine(previousAttempt = 2, newAttempt = 1))
        assertFalse(DownloadProgressRules.isNewLine(previousAttempt = 0, newAttempt = 0))
    }

    @Test
    fun percentAfterStage_newLineResetsToZero() {
        // 换线路：无论上一条下到多少，都必须归零，绝不"只增不减"
        assertEquals(0, DownloadProgressRules.percentAfterStage(isNewLine = true, raw = 0))
        assertEquals(0, DownloadProgressRules.percentAfterStage(isNewLine = true, raw = 88))
        assertEquals(0, DownloadProgressRules.percentAfterStage(isNewLine = true, raw = 100))
    }

    @Test
    fun percentAfterStage_sameLineKeepsRaw() {
        assertEquals(0, DownloadProgressRules.percentAfterStage(isNewLine = false, raw = 0))
        assertEquals(45, DownloadProgressRules.percentAfterStage(isNewLine = false, raw = 45))
        assertEquals(100, DownloadProgressRules.percentAfterStage(isNewLine = false, raw = 100))
        // 越界仍归一到 0..100
        assertEquals(100, DownloadProgressRules.percentAfterStage(isNewLine = false, raw = 140))
    }

    @Test
    fun displayPercent_capsAt99UntilCompleted() {
        // 未完成：即使底层回传 100 也不显示 100，避免"100% 还在下载"
        assertEquals(99, DownloadProgressRules.displayPercent(raw = 100, completed = false))
        assertEquals(99, DownloadProgressRules.displayPercent(raw = 150, completed = false))
        assertEquals(42, DownloadProgressRules.displayPercent(raw = 42, completed = false))
        assertEquals(0, DownloadProgressRules.displayPercent(raw = -1, completed = false))
    }

    @Test
    fun displayPercent_shows100WhenCompleted() {
        assertEquals(100, DownloadProgressRules.displayPercent(raw = 100, completed = true))
        assertEquals(100, DownloadProgressRules.displayPercent(raw = 0, completed = true))
    }

    @Test
    fun scenario_switchLineFrom100DoesNotStayAt100() {
        // 模拟：线路 1 下到 99%，失败；切线路 2 —— 进度必须归零
        var percent = DownloadProgressRules.percentAfterStage(isNewLine = false, raw = 99)
        assertEquals(99, percent)
        // 换线路
        percent = DownloadProgressRules.percentAfterStage(isNewLine = true, raw = 0)
        assertEquals(0, percent)
        // 线路 2 重新累计
        percent = DownloadProgressRules.percentAfterStage(isNewLine = false, raw = 30)
        assertEquals(30, percent)
    }
}
