// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTagsTest {

    @Test
    fun `heat labels are not genres`() {
        listOf("12.3万收藏", "1.2亿播放", "9.9万人追", "热度榜", "评分9.1").forEach {
            assertTrue(it, SwipeTags.isHeatTag(it))
            assertFalse(it, SwipeTags.isGenreTag(it))
        }
    }

    @Test
    fun `real genres pass through`() {
        listOf("都市", "甜宠", "悬疑", "古装", "逆袭", "都市爱情").forEach {
            assertTrue(it, SwipeTags.isGenreTag(it))
        }
    }

    @Test
    fun `genres trims dedupes and keeps order`() {
        val tags = listOf(" 都市 ", "12万收藏", "都市", "甜宠", "", "悬疑")
        assertEquals(listOf("都市", "甜宠", "悬疑"), SwipeTags.genres(tags))
    }

    @Test
    fun `primary picks the first genre tag`() {
        assertEquals(
            "甜宠",
            SwipeTags.primary(SwipeCard(id = "a", tags = listOf("8万收藏", "甜宠", "都市"))),
        )
        assertNull(SwipeTags.primary(SwipeCard(id = "b", tags = listOf("8万收藏"))))
    }
}
