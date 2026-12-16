// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.Episode
import com.duanjuwu.watch.data.model.Series
import com.duanjuwu.watch.data.model.SeriesDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDetailCacheTest {
    private fun detail(id: String) = SeriesDetail(
        series = Series(id = id, title = "剧$id"),
        episodes = listOf(Episode(id = "${id}_e1", number = 1, seriesId = id, seriesTitle = "剧$id")),
    )

    @Test
    fun storeThenGet_hitAndNoConsume() {
        val cache = SwipeDetailCache(nowMs = { 1_000L })
        val d = detail("S1")
        cache.store("S1", d)
        assertSame(d, cache.get("S1"))
        // get 不消费：来回滑可重复命中
        assertSame(d, cache.get("S1"))
        assertTrue(cache.has("S1"))
    }

    @Test
    fun keyMismatch_noHit() {
        val cache = SwipeDetailCache(nowMs = { 1_000L })
        cache.store("S1", detail("S1"))
        assertNull(cache.get("S2"))
    }

    @Test
    fun expired_noHit() {
        var now = 1_000L
        val cache = SwipeDetailCache(nowMs = { now })
        cache.store("S1", detail("S1"))
        now += SwipeDetailCache.DEFAULT_TTL_MS + 1L
        assertNull(cache.get("S1"))
        assertFalse(cache.has("S1"))
    }

    @Test
    fun clockRollback_noHit() {
        var now = 10_000L
        val cache = SwipeDetailCache(nowMs = { now })
        cache.store("S1", detail("S1"))
        now = 9_000L
        assertNull(cache.get("S1"))
    }

    @Test
    fun lru_evictsOldest() {
        val cache = SwipeDetailCache(nowMs = { 1_000L }, capacity = 2)
        val d1 = detail("S1"); val d2 = detail("S2"); val d3 = detail("S3")
        cache.store("S1", d1)
        cache.store("S2", d2)
        cache.store("S3", d3)
        assertEquals(2, cache.size())
        assertNull(cache.get("S1"))
        assertSame(d2, cache.get("S2"))
        assertSame(d3, cache.get("S3"))
    }

    @Test
    fun disabledAndBlank_noStore() {
        val cache = SwipeDetailCache(nowMs = { 1_000L })
        cache.enabled = false
        cache.store("S1", detail("S1"))
        assertNull(cache.get("S1"))
        cache.enabled = true
        cache.store("", detail(""))
        assertNull(cache.get(""))
    }

    @Test
    fun clear_removesAll() {
        val cache = SwipeDetailCache(nowMs = { 1_000L })
        cache.store("S1", detail("S1"))
        cache.store("S2", detail("S2"))
        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get("S1"))
        assertNull(cache.get("S2"))
    }
}
