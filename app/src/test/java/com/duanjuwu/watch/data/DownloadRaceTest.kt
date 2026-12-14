package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多线路并发竞速规则测试：谁先拿到第一块响应体谁中选，其余线路落败。
 */
class DownloadRaceTest {

    @Test
    fun firstWinnerWins_othersAreLost() {
        val race = DownloadRace()
        assertEquals(-1, race.winnerIndex())
        assertTrue(race.tryWin(2))
        assertEquals(2, race.winnerIndex())
        assertFalse(race.tryWin(0))
        assertFalse(race.tryWin(1))
        assertEquals(2, race.winnerIndex())
        assertTrue(race.isWinner(2))
        assertFalse(race.isWinner(0))
        assertTrue(race.isLost(0))
        assertTrue(race.isLost(1))
        assertFalse(race.isLost(2))
    }

    @Test
    fun noWinnerYet_nobodyIsLost() {
        val race = DownloadRace()
        assertFalse(race.isLost(0))
        assertFalse(race.isWinner(0))
        assertTrue(race.tryWin(0))
    }
}
