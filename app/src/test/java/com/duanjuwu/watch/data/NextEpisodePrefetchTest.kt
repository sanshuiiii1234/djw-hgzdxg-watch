// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.upstream.Rendition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodePrefetchTest {
    private fun rung(q: Int) = Rendition(
        quality = q, codec = "avc1", width = null, height = q,
        url = "https://cdn.test/$q.mp4", key = null,
    )

    @Test
    fun storeThenTake_hitAndConsume() {
        var now = 1_000L
        val cache = NextEpisodePrefetch(nowMs = { now })
        cache.store("S1", "E2", listOf(rung(480), rung(720)), listOf(480, 720))

        val hit = cache.take("S1", "E2")
        assertTrue(hit != null)
        assertEquals(listOf(480, 720), hit!!.renditions.map { it.quality })
        assertEquals(listOf(480, 720), hit.offeredQualities)
        // 命中即消费，不可二次命中
        assertNull(cache.take("S1", "E2"))
    }

    @Test
    fun keyMismatch_episodeOrSeries_noHit() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L })
        cache.store("S1", "E2", listOf(rung(480)), emptyList())

        assertNull(cache.take("S1", "E3")) // 换集
        assertNull(cache.take("S2", "E2")) // 换剧
        // 未命中不消费，仍可取回正确集
        assertTrue(cache.take("S1", "E2") != null)
    }

    @Test
    fun expired_noHit_andCleared() {
        var now = 1_000L
        val cache = NextEpisodePrefetch(nowMs = { now })
        cache.store("S1", "E2", listOf(rung(480)), emptyList())

        // 边界内（age = TTL-1）命中
        now = 1_000L + NextEpisodePrefetch.DEFAULT_TTL_MS - 1L
        assertTrue(cache.take("S1", "E2") != null)

        // 重新存入后推进超过 TTL（age = TTL+1）→ 过期不命中
        cache.store("S1", "E2", listOf(rung(480)), emptyList())
        now += NextEpisodePrefetch.DEFAULT_TTL_MS + 1L
        assertNull(cache.take("S1", "E2"))
        assertFalse(cache.has("S1", "E2"))
    }

    @Test
    fun clockRollback_noHit() {
        var now = 10_000L
        val cache = NextEpisodePrefetch(nowMs = { now })
        cache.store("S1", "E2", listOf(rung(480)), emptyList())

        now = 9_000L // 时钟回拨
        assertNull(cache.take("S1", "E2"))
    }

    @Test
    fun has_doesNotConsume_andTargetTracksKey() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L })
        assertFalse(cache.has("S1", "E2"))
        assertNull(cache.target())

        cache.store("S1", "E2", listOf(rung(480)), emptyList())
        assertTrue(cache.has("S1", "E2"))
        assertEquals(NextEpisodePrefetch.Key("S1", "E2"), cache.target())
        // has 不消费
        assertTrue(cache.has("S1", "E2"))
        assertTrue(cache.take("S1", "E2") != null)
        assertNull(cache.target())
    }

    @Test
    fun emptyRenditions_notStored() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L })
        cache.store("S1", "E2", emptyList(), listOf(480))
        assertFalse(cache.has("S1", "E2"))
    }

    @Test
    fun disabledAndBlankKey_notStored() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L })
        cache.enabled = false
        cache.store("S1", "E2", listOf(rung(480)), emptyList())
        assertFalse(cache.has("S1", "E2"))

        cache.enabled = true
        cache.store("", "E2", listOf(rung(480)), emptyList())
        assertFalse(cache.has("", "E2"))
    }

    @Test
    fun clear_removesEntry() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L })
        cache.store("S1", "E2", listOf(rung(480)), emptyList())
        cache.clear()
        assertNull(cache.take("S1", "E2"))
        assertNull(cache.target())
    }

    @Test
    fun multipleEntries_independentHits() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L })
        cache.store("S1", "E1", listOf(rung(360)), emptyList())
        cache.store("S1", "E2", listOf(rung(480)), emptyList())
        cache.store("S2", "E1", listOf(rung(720)), emptyList())
        assertEquals(3, cache.size())
        // 各自命中、互不串台
        assertEquals(360, cache.take("S1", "E1")!!.renditions.first().quality)
        assertEquals(720, cache.take("S2", "E1")!!.renditions.first().quality)
        assertEquals(1, cache.size())
        assertEquals(480, cache.take("S1", "E2")!!.renditions.first().quality)
        assertEquals(0, cache.size())
    }

    @Test
    fun lru_evictsOldestWhenOverCapacity() {
        val cache = NextEpisodePrefetch(nowMs = { 1_000L }, capacity = 2)
        cache.store("S1", "E1", listOf(rung(360)), emptyList())
        cache.store("S1", "E2", listOf(rung(480)), emptyList())
        cache.store("S1", "E3", listOf(rung(720)), emptyList()) // 超出，淘汰 E1
        assertEquals(2, cache.size())
        assertFalse(cache.has("S1", "E1"))
        assertTrue(cache.has("S1", "E2"))
        assertTrue(cache.has("S1", "E3"))
    }

    @Test
    fun reStore_refreshesExistingKey() {
        var now = 1_000L
        val cache = NextEpisodePrefetch(nowMs = { now })
        cache.store("S1", "E1", listOf(rung(360)), emptyList())
        now += 1_000L
        cache.store("S1", "E1", listOf(rung(480)), emptyList())
        assertEquals(1, cache.size())
        assertEquals(480, cache.take("S1", "E1")!!.renditions.first().quality)
    }
}
