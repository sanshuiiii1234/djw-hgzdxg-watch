// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.CatalogPage
import com.duanjuwu.watch.data.model.Series
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeFeedLoaderTest {

    private fun page(
        page: Int,
        ids: List<String>,
        hasMore: Boolean = true,
        nextOffset: Int = page * 10,
        sessionId: String = "s$page",
    ) = CatalogPage(
        items = ids.map { Series(id = it, title = "剧$it") },
        page = page,
        hasMore = hasMore,
        nextOffset = nextOffset,
        sessionId = sessionId,
    )

    @Test
    fun `load keeps paging until want is reached`() = runBlocking {
        val requested = mutableListOf<Int>()
        val batch = SwipeFeedLoader.load(want = 12, maxPages = 6) { p, _, _ ->
            requested += p
            page(p, (1..5).map { "p$p-$it" })
        }
        assertEquals(15, batch.cards.size)
        assertEquals(listOf(1, 2, 3), requested)
        assertTrue(batch.hasMore)
        assertEquals(4, batch.page)
    }

    @Test
    fun `load dedupes ids across pages`() = runBlocking {
        val batch = SwipeFeedLoader.load(want = 8) { p, _, _ ->
            page(p, listOf("a", "b", "a"))
        }
        assertEquals(listOf("a", "b"), batch.cards.map { it.id })
        // 第 2 页全是重复内容，翻页没有意义；page 指向「本应请求的下一页」
        assertEquals(3, batch.page)
        assertFalse(batch.hasMore)
    }

    @Test
    fun `load stops when server offset does not advance`() = runBlocking {
        var calls = 0
        val batch = SwipeFeedLoader.load(want = 50) { p, offset, _ ->
            calls++
            page(p, listOf("x$calls"), hasMore = true, nextOffset = offset)
        }
        assertEquals(1, calls)
        assertFalse(batch.hasMore)
    }

    @Test
    fun `load stops at max pages`() = runBlocking {
        var calls = 0
        val batch = SwipeFeedLoader.load(want = 999, maxPages = 3) { p, _, _ ->
            calls++
            page(p, listOf("only$p"))
        }
        assertEquals(3, calls)
        assertEquals(3, batch.cards.size)
    }

    @Test
    fun `failed page never throws`() = runBlocking {
        val batch = SwipeFeedLoader.load(want = 10) { _, _, _ ->
            throw IllegalStateException("network down")
        }
        assertTrue(batch.cards.isEmpty())
        assertFalse(batch.hasMore)
    }

    @Test
    fun `next returns cursor for following page`() = runBlocking {
        val batch = SwipeFeedLoader.next(page = 2, offset = 20, sessionId = "s") { p, _, _ ->
            page(p, listOf("n1", "n2"), hasMore = true, nextOffset = 30, sessionId = "s3")
        }
        assertEquals(listOf("n1", "n2"), batch.cards.map { it.id })
        assertEquals(3, batch.page)
        assertEquals(30, batch.offset)
        assertEquals("s3", batch.sessionId)
        assertTrue(batch.hasMore)
    }

    @Test
    fun `mixed feed fills from hot and comic when recommend is short`() = runBlocking {
        val tabs = mutableListOf<SwipeFeedTab>()
        val batch = SwipeFeedLoader.loadMixed(want = 12) { tab, page, _, _ ->
            tabs += tab
            when (tab) {
                SwipeFeedTab.RECOMMEND -> page(
                    page,
                    if (page == 1) listOf("r1", "r2", "r3") else listOf("r1", "r2", "r3"),
                    hasMore = false,
                )
                SwipeFeedTab.HOT -> page(page, listOf("h1", "h2", "h3", "h4"))
                SwipeFeedTab.COMIC -> page(page, listOf("c1", "c2", "c3", "c4"))
            }
        }
        assertEquals(11, batch.cards.size)
        assertTrue(tabs.contains(SwipeFeedTab.HOT))
        assertTrue(tabs.contains(SwipeFeedTab.COMIC))
        // 混流后游标不可信，必须停掉续页
        assertFalse(batch.hasMore)
    }

    @Test
    fun `mixed feed skips other tabs when recommend is enough`() = runBlocking {
        val tabs = mutableListOf<SwipeFeedTab>()
        val batch = SwipeFeedLoader.loadMixed(want = 4) { tab, page, _, _ ->
            tabs += tab
            page(page, listOf("r$page-1", "r$page-2"))
        }
        assertEquals(listOf(SwipeFeedTab.RECOMMEND), tabs.distinct())
        assertEquals(4, batch.cards.size)
    }

    @Test
    fun `append keeps order and drops duplicates`() {
        val existing = listOf(SwipeCard(id = "a"), SwipeCard(id = "b"))
        val merged = SwipeFeedLoader.append(
            existing,
            listOf(SwipeCard(id = "b"), SwipeCard(id = "c"), SwipeCard(id = "")),
        )
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test
    fun `first page returns after a single request`() = runBlocking {
        var calls = 0
        val batch = SwipeFeedLoader.firstPage(want = 15, min = 4) { tab, page, _, _ ->
            calls++
            assertEquals(SwipeFeedTab.RECOMMEND, tab)
            page(page, (1..8).map { "r$it" })
        }
        assertEquals(1, calls)
        assertEquals(8, batch.cards.size)
        assertEquals(2, batch.page)
    }

    @Test
    fun `first page falls back to hot when recommend is tiny`() = runBlocking {
        val tabs = mutableListOf<SwipeFeedTab>()
        val batch = SwipeFeedLoader.firstPage(want = 15, min = 4) { tab, page, _, _ ->
            tabs += tab
            if (tab == SwipeFeedTab.RECOMMEND) {
                page(page, listOf("r1"))
            } else {
                page(page, listOf("h1", "h2", "h3"))
            }
        }
        assertEquals(listOf(SwipeFeedTab.RECOMMEND, SwipeFeedTab.HOT), tabs)
        assertEquals(listOf("r1", "h1", "h2", "h3"), batch.cards.map { it.id })
    }

    @Test
    fun `first page never throws when network fails`() = runBlocking {
        val batch = SwipeFeedLoader.firstPage { _, _, _, _ ->
            throw IllegalStateException("offline")
        }
        assertTrue(batch.cards.isEmpty())
        assertFalse(batch.hasMore)
    }
}
