// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTasteTest {

    private fun card(id: String, tags: List<String>, collect: Long = 0L) =
        SwipeCard(id = id, title = id, tags = tags, collectCount = collect)

    @Test
    fun `empty profile keeps original order`() {
        val cards = listOf(card("a", listOf("甜宠")), card("b", listOf("悬疑")))
        assertEquals(
            listOf("a", "b"),
            SwipeTaste.rank(cards, SwipeTasteProfile()).map { it.id },
        )
    }

    @Test
    fun `liked tags rise to the front`() {
        val cards = listOf(
            card("suspense", listOf("悬疑")),
            card("sweet", listOf("甜宠")),
            card("other", listOf("古装")),
        )
        val profile = SwipeTasteProfile(tagScores = mapOf("甜宠" to 3f))
        assertEquals("sweet", SwipeTaste.rank(cards, profile).first().id)
    }

    @Test
    fun `seen series sink without being removed`() {
        val cards = listOf(card("seen", listOf("甜宠")), card("fresh", listOf("甜宠")))
        val profile = SwipeTasteProfile(
            tagScores = mapOf("甜宠" to 1f),
            seen = setOf("seen"),
        )
        val ranked = SwipeTaste.rank(cards, profile)
        assertEquals(listOf("fresh", "seen"), ranked.map { it.id })
    }

    @Test
    fun `rank keeps every card exactly once`() {
        val cards = (1..20).map { card("c$it", listOf(if (it % 2 == 0) "甜宠" else "悬疑")) }
        val profile = SwipeTasteProfile(tagScores = mapOf("甜宠" to 2f))
        val ranked = SwipeTaste.rank(cards, profile)
        assertEquals(20, ranked.size)
        assertEquals(20, ranked.map { it.id }.toSet().size)
    }

    @Test
    fun `learning accumulates and clamps tag weight`() {
        var profile = SwipeTasteProfile()
        repeat(10) {
            profile = SwipeTaste.learned(profile, "id$it", listOf("甜宠"), SwipeTaste.WEIGHT_WATCH_FULL)
        }
        assertEquals(12f, profile.tagScores["甜宠"]!!, 0.001f)
        assertTrue(profile.seen.contains("id0"))
    }

    @Test
    fun `favorite toggles liked set`() {
        var profile = SwipeTaste.learned(
            SwipeTasteProfile(), "a", listOf("甜宠"), SwipeTaste.WEIGHT_FAVORITE, liked = true,
        )
        assertTrue("a" in profile.liked)
        profile = SwipeTaste.learned(profile, "a", listOf("甜宠"), -SwipeTaste.WEIGHT_FAVORITE, liked = false)
        assertTrue("a" !in profile.liked)
    }

    @Test
    fun `multi tag card does not dominate by tag count`() {
        val single = card("single", listOf("甜宠"))
        val many = card("many", listOf("甜宠", "古装", "逆袭", "都市", "复仇"))
        val profile = SwipeTasteProfile(tagScores = mapOf("甜宠" to 3f))
        assertTrue(SwipeTaste.score(single, profile) >= SwipeTaste.score(many, profile) - 0.001f)
    }
}
