// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.HomeCategory
import com.duanjuwu.watch.data.model.Series
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeInterestTest {

    private fun genre(label: String, id: String) = HomeCategory(
        id = "genre:$id",
        label = label,
        filters = mapOf("genre" to id),
    )

    private val categories = listOf(
        genre("都市", "1"),
        genre("都市爱情", "2"),
        genre("甜宠", "3"),
        genre("悬疑", "4"),
        HomeCategory(id = "rank:hot-drama", label = "热榜", rankKey = "hot-drama"),
    )

    @Test
    fun `exact label match wins over contains match`() {
        val matched = SwipeInterest.matchCategories(listOf("都市"), categories)
        assertEquals("genre:1", matched.first().id)
    }

    @Test
    fun `contains match finds longer genre labels`() {
        val matched = SwipeInterest.matchCategories(listOf("爱情"), categories)
        assertEquals(listOf("genre:2"), matched.map { it.id })
    }

    @Test
    fun `non genre channels are ignored and limit is respected`() {
        val matched = SwipeInterest.matchCategories(
            tags = listOf("甜宠", "悬疑", "都市"),
            categories = categories,
            limit = 2,
        )
        assertEquals(2, matched.size)
        assertTrue(matched.none { it.rankKey != null })
        assertEquals(listOf("genre:3", "genre:4"), matched.map { it.id })
    }

    @Test
    fun `empty inputs never throw`() {
        assertTrue(SwipeInterest.matchCategories(emptyList(), categories).isEmpty())
        assertTrue(SwipeInterest.matchCategories(listOf("甜宠"), emptyList()).isEmpty())
    }

    @Test
    fun `codec round trips genre channels`() {
        val raw = SwipeInterestCodec.encode(categories)
        val decoded = SwipeInterestCodec.decode(raw)
        assertEquals(listOf("genre:1", "genre:2", "genre:3", "genre:4"), decoded.map { it.id })
        assertEquals(listOf("都市", "都市爱情", "甜宠", "悬疑"), decoded.map { it.label })
        assertEquals(mapOf("genre" to "1"), decoded.first().filters)
    }

    @Test
    fun `codec drops broken rows`() {
        assertTrue(SwipeInterestCodec.decode("").isEmpty())
        assertTrue(SwipeInterestCodec.decode("只有名字").isEmpty())
        assertTrue(SwipeInterestCodec.decode("都市\u0001genre\u0001").isEmpty())
    }

    @Test
    fun `similarTo keeps only series sharing a tag`() {
        val items = listOf(
            Series(id = "a", title = "A", tags = listOf("甜宠")),
            Series(id = "b", title = "B", tags = listOf("悬疑")),
            Series(id = "c", title = "C", tags = listOf("12万收藏", "甜宠")),
        )
        assertEquals(listOf("a", "c"), SwipeInterest.similarTo(listOf("甜宠"), items).map { it.id })
    }

    @Test
    fun `taste tags drive interest only when positive`() {
        val profile = SwipeTasteProfile(tagScores = mapOf("甜宠" to 2f, "悬疑" to -1f))
        assertEquals(listOf("甜宠"), SwipeInterest.topTags(profile))
        assertFalse(SwipeInterest.topTags(SwipeTasteProfile()).isNotEmpty())
    }
}
