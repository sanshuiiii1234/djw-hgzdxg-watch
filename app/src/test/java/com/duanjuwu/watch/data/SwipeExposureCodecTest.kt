// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeExposureCodecTest {

    @Test
    fun `encode decode round trips`() {
        val source = mapOf("a" to 100L, "b" to 200L, "c" to 300L)
        assertEquals(source, SwipeExposureCodec.decode(SwipeExposureCodec.encode(source)))
    }

    @Test
    fun `decode ignores malformed rows and blank ids`() {
        val raw = listOf(
            "ok\u00017",
            "bad",
            "\u00018",
            "nope\u0001not-a-number",
            "ok\u00019",
        ).joinToString("\n")
        val decoded = SwipeExposureCodec.decode(raw)
        assertEquals(mapOf("ok" to 9L), decoded)
    }

    @Test
    fun `decode empty returns empty map`() {
        assertTrue(SwipeExposureCodec.decode("").isEmpty())
        assertTrue(SwipeExposureCodec.decode("   ").isEmpty())
    }

    @Test
    fun `prune drops entries older than ttl`() {
        val now = 10_000L
        val map = mapOf("old" to 1_000L, "edge" to 5_000L, "fresh" to 9_000L)
        val pruned = SwipeExposureCodec.prune(map, now, ttlMs = 5_000L)
        assertEquals(setOf("fresh"), pruned.keys)
    }

    @Test
    fun `record updates timestamp of repeated ids`() {
        val current = mapOf("a" to 100L, "b" to 200L)
        val next = SwipeExposureCodec.record(
            current = current,
            ids = listOf("a"),
            now = 500L,
            ttlMs = 10_000L,
            maxEntries = 10,
        )
        assertEquals(500L, next["a"])
        assertEquals(200L, next["b"])
    }

    @Test
    fun `record evicts oldest beyond capacity`() {
        var state = mapOf<String, Long>()
        listOf("a", "b", "c", "d").forEachIndexed { index, id ->
            state = SwipeExposureCodec.record(
                current = state,
                ids = listOf(id),
                now = 100L * (index + 1),
                ttlMs = 10_000L,
                maxEntries = 3,
            )
        }
        assertEquals(setOf("b", "c", "d"), state.keys)
    }

    @Test
    fun `record drops expired entries`() {
        val next = SwipeExposureCodec.record(
            current = mapOf("old" to 0L),
            ids = listOf("new"),
            now = 10_000L,
            ttlMs = 1_000L,
            maxEntries = 10,
        )
        assertEquals(mapOf("new" to 10_000L), next)
    }
}
