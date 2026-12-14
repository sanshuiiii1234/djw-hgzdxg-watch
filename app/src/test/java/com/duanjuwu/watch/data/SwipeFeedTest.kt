// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.Series
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeFeedTest {

    @Test
    fun `fromSeries keeps order and drops blank ids`() {
        val cards = SwipeFeed.fromSeries(
            listOf(
                Series(id = "a", title = "A", cover = "ca", episodeCount = 10, heatText = "1.2万"),
                Series(id = " ", title = "空白"),
                Series(id = "b", title = "B"),
            ),
        )
        assertEquals(listOf("a", "b"), cards.map { it.id })
        assertEquals("A", cards[0].title)
        assertEquals("1.2万", cards[0].heatText)
    }

    @Test
    fun `fromSeries dedupes same series keeping first`() {
        val cards = SwipeFeed.fromSeries(
            listOf(
                Series(id = "a", title = "第一"),
                Series(id = "a", title = "重复"),
            ),
        )
        assertEquals(1, cards.size)
        assertEquals("第一", cards[0].title)
    }

    @Test
    fun `merge keeps ids when metadata arrays are missing`() {
        val cards = SwipeFeed.merge(ids = listOf("a", "b"))
        assertEquals(2, cards.size)
        assertEquals("", cards[0].title)
        assertEquals(0, cards[0].episodeCount)
        assertEquals(0L, cards[0].collectCount)
    }

    @Test
    fun `merge tolerates short metadata arrays`() {
        val cards = SwipeFeed.merge(
            ids = listOf("a", "b", "c"),
            titles = listOf("A"),
            covers = listOf("ca", "cb"),
            descriptions = listOf("简介"),
            episodeCounts = intArrayOf(8),
            collectCounts = longArrayOf(1200L),
            heatTexts = listOf("9.9万", "1.1万"),
        )
        assertEquals(3, cards.size)
        assertEquals("A", cards[0].title)
        assertEquals("", cards[1].title)
        assertEquals("cb", cards[1].cover)
        assertEquals(0, cards[1].episodeCount)
        assertEquals(0L, cards[1].collectCount)
        assertEquals("9.9万", cards[0].heatText)
        assertEquals("", cards[2].heatText)
    }

    @Test
    fun `merge with null ids returns empty`() {
        assertTrue(SwipeFeed.merge(ids = null).isEmpty())
    }

    @Test
    fun `insertAfter never puts new cards before the current one`() {
        val existing = (0..5).map { SwipeCard(id = "e$it") }
        val merged = SwipeFeed.insertAfter(
            existing = existing,
            fresh = listOf(SwipeCard(id = "n1")),
            insertAfter = 0,
            currentIndex = 3,
        )
        assertEquals("e3", merged[3].id)
        assertEquals("n1", merged[4].id)
        assertEquals(7, merged.size)
    }

    @Test
    fun `insertAfter dedupes and appends at the tail`() {
        val existing = listOf(SwipeCard(id = "a"), SwipeCard(id = "b"))
        val merged = SwipeFeed.insertAfter(
            existing = existing,
            fresh = listOf(SwipeCard(id = "b"), SwipeCard(id = "c"), SwipeCard(id = " ")),
            insertAfter = 99,
            currentIndex = 0,
        )
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }
}
