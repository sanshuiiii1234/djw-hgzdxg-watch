package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterfallStaggerTest {
    @Test
    fun fourAscendingLevelsWithEvenStep() {
        assertEquals(4, WaterfallStagger.HEIGHTS_DP.size)
        for (i in 1 until WaterfallStagger.HEIGHTS_DP.size) {
            assertEquals(
                24,
                WaterfallStagger.HEIGHTS_DP[i] - WaterfallStagger.HEIGHTS_DP[i - 1],
            )
        }
    }

    @Test
    fun twoColumnsFormReverseStaircases() {
        // 两列瀑布流按奇偶序号近似分列：偶数列 0→1→2→3 逐级升高，奇数列 3→2→1→0 逐级降低
        val evenLevels = (0 until 8 step 2).map { WaterfallStagger.levelAt(it) }
        val oddLevels = (1 until 8 step 2).map { WaterfallStagger.levelAt(it) }
        assertEquals(listOf(0, 1, 2, 3), evenLevels)
        assertEquals(listOf(3, 2, 1, 0), oddLevels)
    }

    @Test
    fun ladderCyclesEveryEightCards() {
        for (i in 0 until 8) {
            assertEquals(WaterfallStagger.levelAt(i), WaterfallStagger.levelAt(i + 8))
            assertEquals(WaterfallStagger.heightDp(i), WaterfallStagger.heightDp(i + 8))
        }
    }

    @Test
    fun negativeOrdinalFallsBackToLowestLevel() {
        assertEquals(0, WaterfallStagger.levelAt(-3))
        assertEquals(WaterfallStagger.HEIGHTS_DP.first(), WaterfallStagger.heightDp(-1))
    }

    @Test
    fun everyHeightStaysWithinFourLevels() {
        for (i in 0 until 32) {
            val h = WaterfallStagger.heightDp(i)
            assertTrue(h in WaterfallStagger.HEIGHTS_DP.first()..WaterfallStagger.HEIGHTS_DP.last())
        }
    }
}
