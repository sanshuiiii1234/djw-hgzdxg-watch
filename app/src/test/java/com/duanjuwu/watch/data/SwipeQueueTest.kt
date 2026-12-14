package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeQueueTest {
    @Test
    fun `sanitize 过滤空白与重复并限制上限`() {
        val ids = listOf("", "  ", " a ", "b", "a", "c", "d")
        assertEquals(listOf("a", "b", "c"), SwipeQueue.sanitize(ids, limit = 3))
        assertEquals(listOf("a", "b", "c", "d"), SwipeQueue.sanitize(ids))
    }

    @Test
    fun `sanitize 非正上限返回空`() {
        assertEquals(emptyList<String>(), SwipeQueue.sanitize(listOf("a", "b"), limit = 0))
        assertEquals(emptyList<String>(), SwipeQueue.sanitize(listOf("a"), limit = -2))
    }

    @Test
    fun `normalize 处理负数与越界`() {
        assertEquals(0, SwipeQueue.normalize(0, 3))
        assertEquals(2, SwipeQueue.normalize(2, 3))
        assertEquals(2, SwipeQueue.normalize(-1, 3))
        assertEquals(1, SwipeQueue.normalize(4, 3))
    }

    @Test
    fun `normalize 空队列返回负一`() {
        assertEquals(-1, SwipeQueue.normalize(0, 0))
        assertEquals(-1, SwipeQueue.normalize(5, -2))
    }

    @Test
    fun `nextIndex 末部循环回首部`() {
        assertEquals(1, SwipeQueue.nextIndex(0, 3))
        assertEquals(2, SwipeQueue.nextIndex(1, 3))
        assertEquals(0, SwipeQueue.nextIndex(2, 3))
        assertEquals(0, SwipeQueue.nextIndex(5, 3))
    }

    @Test
    fun `previousIndex 首部停住不循环`() {
        assertEquals(0, SwipeQueue.previousIndex(0, 3))
        assertEquals(0, SwipeQueue.previousIndex(1, 3))
        assertEquals(1, SwipeQueue.previousIndex(2, 3))
    }

    @Test
    fun `空队列的 next 与 previous 均为负一`() {
        assertEquals(-1, SwipeQueue.nextIndex(0, 0))
        assertEquals(-1, SwipeQueue.previousIndex(0, 0))
    }

    @Test
    fun `at 越界返回 null`() {
        val q = listOf("s1", "s2")
        assertEquals("s1", SwipeQueue.at(q, 0))
        assertEquals("s2", SwipeQueue.at(q, 1))
        assertNull(SwipeQueue.at(q, 2))
        assertNull(SwipeQueue.at(q, -1))
    }
}
