package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ThrottleCooldownTest {
    @Test
    fun remainingMsIsZeroBeforeSetOrAfterExpiry() {
        assertEquals(0L, throttleRemainingMs(nowNs = 1_000_000_000L, throttleUntilNs = 0L))
        assertEquals(0L, throttleRemainingMs(nowNs = 2_000_000_000L, throttleUntilNs = 2_000_000_000L))
        assertEquals(0L, throttleRemainingMs(nowNs = 3_000_000_000L, throttleUntilNs = 2_000_000_000L))
    }

    @Test
    fun remainingMsRoundsUpAndCountsDownMonotonically() {
        val start = 1_000_000_000L
        val until = start + 15_000L * 1_000_000L
        assertEquals(15_000L, throttleRemainingMs(start, until))
        assertEquals(14_001L, throttleRemainingMs(start + 999_000_000L, until))
        assertEquals(1L, throttleRemainingMs(until - 1L, until))
        assertEquals(0L, throttleRemainingMs(until, until))
    }
}
