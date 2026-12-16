// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable

class RemoteVideoPrefetchTest {
    private class FakeVideo : Closeable {
        var closed = false
        override fun close() { closed = true }
    }

    @Test
    fun store_take_transfersOwnership() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L })
        val v = FakeVideo()
        cache.store("u1", v)
        assertTrue(cache.has("u1"))
        val taken = cache.take("u1")
        assertSame(v, taken)
        // 命中后缓存不再持有：has/take 均为空
        assertFalse(cache.has("u1"))
        assertNull(cache.take("u1"))
        assertEquals(0, cache.size())
        // close 责任在调用方：缓存未替调用方关
        assertFalse(v.closed)
    }

    @Test
    fun keyMismatch_noFalseHit() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L })
        val v = FakeVideo()
        cache.store("u1", v)
        assertNull(cache.take("u2"))
        assertNull(cache.take("u1?x=1"))
        assertSame(v, cache.take("u1"))
    }

    @Test
    fun expired_noHit_andClosed() {
        var now = 10_000L
        val cache = RemoteVideoPrefetch(nowMs = { now })
        val v = FakeVideo()
        cache.store("u1", v)

        now = 10_000L + RemoteVideoPrefetch.TTL_MS - 1
        assertSame(v, cache.take("u1")) // 临界内命中

        val v2 = FakeVideo()
        cache.store("u2", v2)
        now += RemoteVideoPrefetch.TTL_MS + 2
        assertNull(cache.take("u2"))
        assertTrue(v2.closed) // 过期就地关闭
        assertEquals(0, cache.size())
    }

    @Test
    fun clockRollback_treatedAsExpired() {
        var now = 50_000L
        val cache = RemoteVideoPrefetch(nowMs = { now })
        val v = FakeVideo()
        cache.store("u1", v)
        now = 1_000L // 时钟回拨
        assertNull(cache.take("u1"))
        assertTrue(v.closed)
    }

    @Test
    fun capacity_evictsOldestAndClosesIt() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L }, capacity = 2)
        val v1 = FakeVideo()
        val v2 = FakeVideo()
        val v3 = FakeVideo()
        cache.store("u1", v1)
        cache.store("u2", v2)
        cache.store("u3", v3)
        assertEquals(2, cache.size())
        assertTrue(v1.closed) // 最旧被淘汰并关闭
        assertFalse(v2.closed)
        assertNull(cache.take("u1"))
        assertSame(v2, cache.take("u2"))
        assertSame(v3, cache.take("u3"))
    }

    @Test
    fun overwriteSameKey_closesOld() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L })
        val v1 = FakeVideo()
        val v2 = FakeVideo()
        cache.store("u1", v1)
        cache.store("u1", v2)
        assertEquals(1, cache.size())
        // 旧对象直接被覆盖移除并关闭
        assertTrue(v1.closed)
        assertSame(v2, cache.take("u1"))
    }

    @Test
    fun clear_closesAll() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L })
        val v1 = FakeVideo()
        val v2 = FakeVideo()
        cache.store("u1", v1)
        cache.store("u2", v2)
        cache.clear()
        assertEquals(0, cache.size())
        assertTrue(v1.closed)
        assertTrue(v2.closed)
    }

    @Test
    fun discard_singleUrl() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L })
        val v1 = FakeVideo()
        val v2 = FakeVideo()
        cache.store("u1", v1)
        cache.store("u2", v2)
        cache.discard("u1")
        assertTrue(v1.closed)
        assertFalse(v2.closed)
        assertEquals(1, cache.size())
        assertSame(v2, cache.take("u2"))
    }

    @Test
    fun disabled_storesNothing() {
        val cache = RemoteVideoPrefetch(nowMs = { 1_000L })
        cache.enabled = false
        val v = FakeVideo()
        cache.store("u1", v)
        assertEquals(0, cache.size())
        assertNull(cache.take("u1"))
    }
}
