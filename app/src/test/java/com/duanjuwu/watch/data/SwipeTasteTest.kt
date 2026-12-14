// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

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

    @Test
    fun `heat tags never enter the taste model`() {
        val profile = SwipeTaste.learned(
            SwipeTasteProfile(),
            "a",
            listOf("12.3万收藏", "1.2亿播放", "甜宠"),
            SwipeTaste.WEIGHT_FAVORITE,
        )
        assertEquals(setOf("甜宠"), profile.tagScores.keys)
        // 只有热度标签的卡不给任何亲和度
        val heatOnly = card("h", listOf("9.9万收藏", "热度榜"))
        assertEquals(0f, SwipeTaste.score(heatOnly, profile), 0.001f)
    }

    @Test
    fun `rank breaks long runs of the same genre`() {
        val cards = (1..8).map { card("s$it", listOf("甜宠")) } +
            (1..4).map { card("x$it", listOf("悬疑")) }
        val profile = SwipeTasteProfile(tagScores = mapOf("甜宠" to 5f, "悬疑" to 1f))
        val ranked = SwipeTaste.rank(cards, profile)
        var run = 0
        var last: String? = null
        ranked.forEach { c ->
            val g = SwipeTags.primary(c)
            if (g != null && g == last) run++ else { last = g; run = 1 }
            assertTrue("同一题材连排过长：$run", run <= SwipeTaste.MAX_SAME_GENRE_RUN)
        }
        assertEquals(12, ranked.size)
    }

    @Test
    fun `top tags keep only positive genres in weight order`() {
        val profile = SwipeTasteProfile(
            tagScores = mapOf("甜宠" to 4f, "悬疑" to 2f, "古装" to -3f, "8.8万收藏" to 6f),
        )
        assertEquals(listOf("甜宠", "悬疑"), SwipeTaste.topTags(profile, limit = 3))
    }

    @Test
    fun `seed learns from favorites and marks history as seen`() {
        val seeded = SwipeTaste.seeded(
            profile = SwipeTasteProfile(),
            seenIds = setOf("f1", "h1"),
            likedIds = setOf("f1"),
            tagsById = mapOf(
                "f1" to listOf("甜宠", "都市"),
                "h1" to listOf("悬疑"),
            ),
        )
        assertEquals(SwipeTaste.WEIGHT_FAVORITE, seeded.tagScores["甜宠"]!!, 0.001f)
        assertTrue("f1" in seeded.liked)
        assertTrue("h1" in seeded.seen)
        assertTrue(seeded.tagScores["悬疑"]!! > 0f)
    }

    @Test
    fun `liked and seen still reorder without tag scores`() {
        val cards = listOf(card("seen", emptyList()), card("plain", emptyList()), card("liked", emptyList()))
        val profile = SwipeTasteProfile(seen = setOf("seen"), liked = setOf("liked"))
        val ranked = SwipeTaste.rank(cards, profile)
        assertEquals("liked", ranked.first().id)
        assertEquals("seen", ranked.last().id)
    }

    @Test
    fun `account recommendation keeps the server order`() {
        val cards = listOf(
            card("first", listOf("古装")),
            card("second", listOf("悬疑")),
            card("third", listOf("甜宠")),
        )
        val profile = SwipeTasteProfile(
            tagScores = mapOf("甜宠" to 9f, "悬疑" to 4f),
            liked = setOf("third"),
        )
        // 本地口味会把 third 顶到最前；账号推荐必须尊重服务端顺序
        assertEquals(
            listOf("first", "second", "third"),
            SwipeTaste.rank(cards, profile, trustServerOrder = true).map { it.id },
        )
    }

    @Test
    fun `account recommendation still breaks genre runs`() {
        val cards = (1..6).map { card("s$it", listOf("甜宠")) } +
            (1..3).map { card("x$it", listOf("悬疑")) }
        val ranked = SwipeTaste.rank(cards, SwipeTasteProfile(), trustServerOrder = true)
        var run = 0
        var last: String? = null
        ranked.forEach { c ->
            val g = SwipeTags.primary(c)
            if (g != null && g == last) run++ else { last = g; run = 1 }
            assertTrue("同一题材连排过长：$run", run <= SwipeTaste.MAX_SAME_GENRE_RUN)
        }
        assertEquals(9, ranked.size)
    }

    @Test
    fun `digged series gain taste without seen penalty`() {
        val profile = SwipeTaste.learned(
            SwipeTasteProfile(),
            "a",
            listOf("甜宠"),
            SwipeTaste.WEIGHT_LIKE,
            digged = true,
        )
        assertEquals(SwipeTaste.WEIGHT_LIKE, profile.tagScores["甜宠"]!!, 0.001f)
        assertTrue("a" in profile.digged)
        assertTrue("a" in profile.seen)
        // 点赞过的剧不能被「已看降权」抵掉
        val cards = listOf(card("a", listOf("甜宠")), card("b", listOf("古装")))
        assertEquals("a", SwipeTaste.rank(cards, profile).first().id)
    }

    @Test
    fun `undo like removes the series from digged`() {
        val liked = SwipeTaste.learned(
            SwipeTasteProfile(),
            "a",
            listOf("甜宠"),
            SwipeTaste.WEIGHT_LIKE,
            digged = true,
        )
        val undone = SwipeTaste.learned(
            liked,
            "a",
            listOf("甜宠"),
            -SwipeTaste.WEIGHT_LIKE,
            digged = false,
        )
        assertTrue("a" !in undone.digged)
        assertEquals(0f, undone.tagScores["甜宠"]!!, 0.001f)
    }
    @Test
    fun `disliked series disappears from the stream`() {
        val cards = listOf(
            card("boom", listOf("悬疑")),
            card("sweet", listOf("甜宠")),
            card("other", listOf("古装")),
        )
        val profile = SwipeTasteProfile(hidden = setOf("boom"))
        // 冷启动也照样剔除；登录态保持服务端顺序时同样剔除
        assertEquals(
            listOf("sweet", "other"),
            SwipeTaste.rank(cards, profile).map { it.id },
        )
        assertEquals(
            listOf("sweet", "other"),
            SwipeTaste.rank(cards, profile, trustServerOrder = true).map { it.id },
        )
    }

    @Test
    fun `dislike hides the series and pushes its genre down`() {
        val liked = SwipeTaste.learned(
            SwipeTasteProfile(),
            "boom",
            listOf("悬疑"),
            SwipeTaste.WEIGHT_LIKE,
            digged = true,
        )
        val disliked = SwipeTaste.learned(
            liked,
            "boom",
            listOf("悬疑"),
            -SwipeTaste.WEIGHT_DISLIKE,
            liked = false,
            digged = false,
            hidden = true,
        )
        assertTrue("boom" in disliked.hidden)
        assertTrue("boom" !in disliked.digged)
        assertTrue("boom" !in disliked.liked)
        // 之前在赞过（+1.2），这次不感兴趣再扣 2.2，净剩 -1.0
        assertEquals(
            SwipeTaste.WEIGHT_LIKE - SwipeTaste.WEIGHT_DISLIKE,
            disliked.tagScores["悬疑"]!!,
            0.001f,
        )

        val cards = listOf(card("boom", listOf("悬疑")), card("sweet", listOf("甜宠")))
        assertEquals(listOf("sweet"), SwipeTaste.rank(cards, disliked).map { it.id })
    }

    @Test
    fun `hiding is enough even without a taste weight`() {
        // 个性化关掉时只拉黑不记分：weight 0，但名单照样生效
        val profile = SwipeTaste.learned(
            SwipeTasteProfile(),
            "a",
            emptyList(),
            0f,
            liked = false,
            digged = false,
            hidden = true,
        )
        assertTrue("a" in profile.hidden)
        assertTrue(profile.tagScores.isEmpty())
        assertTrue(SwipeTaste.rank(listOf(card("a", emptyList())), profile).isEmpty())
    }

    @Test
    fun `undo unhides the series and gives the genre score back`() {
        val liked = SwipeTaste.learned(
            SwipeTasteProfile(),
            "boom",
            listOf("悬疑"),
            SwipeTaste.WEIGHT_LIKE,
            liked = true,
        )
        val before = liked.tagScores["悬疑"]!!
        val disliked = SwipeTaste.learned(
            liked,
            "boom",
            listOf("悬疑"),
            -SwipeTaste.WEIGHT_DISLIKE,
            hidden = true,
        )
        val undone = SwipeTaste.learned(
            disliked,
            "boom",
            listOf("悬疑"),
            SwipeTaste.WEIGHT_DISLIKE,
            hidden = false,
        )
        assertTrue("boom" !in undone.hidden)
        assertEquals(before, undone.tagScores["悬疑"]!!, 0.001f)
        // 拉黑和撤销都不该动收藏标记
        assertTrue("boom" in undone.liked)

        val cards = listOf(card("boom", listOf("悬疑")), card("sweet", listOf("甜宠")))
        assertEquals(
            listOf("boom", "sweet"),
            SwipeTaste.rank(cards, undone).map { it.id },
        )
        // 登录态保持服务端顺序时也不能再被撤掉的名单挡住
        assertEquals(
            listOf("boom", "sweet"),
            SwipeTaste.rank(cards, undone, trustServerOrder = true).map { it.id },
        )
    }

    @Test
    fun `undo without a taste weight only clears the block`() {
        // 个性化关掉时一条负分都没记，撤销也只解除拉黑，不改口味
        val hiddenProfile = SwipeTaste.learned(
            SwipeTasteProfile(),
            "a",
            listOf("甜宠"),
            0f,
            hidden = true,
        )
        val undone = SwipeTaste.learned(hiddenProfile, "a", listOf("甜宠"), 0f, hidden = false)
        assertTrue("a" !in undone.hidden)
        assertTrue(undone.tagScores.isEmpty())
        assertEquals(
            listOf("a"),
            SwipeTaste.rank(listOf(card("a", listOf("甜宠"))), undone).map { it.id },
        )
    }

    @Test
    fun `hidden entry keeps title and weight through encode and decode`() {
        val back = SwipeHidden.decode(SwipeHidden.encode(HiddenSeries("s1", "我的军官老公", -2.2f)))!!
        assertEquals("s1", back.id)
        assertEquals("我的军官老公", back.title)
        assertEquals(-2.2f, back.weight, 0.001f)
    }

    @Test
    fun `hidden entry without a title still decodes`() {
        // 旧版本只存了 id：标题空着也要能列出来、能恢复
        val back = SwipeHidden.decode(SwipeHidden.encode(HiddenSeries("s9")))!!
        assertEquals("s9", back.id)
        assertTrue(back.title.isEmpty())
        assertEquals(0f, back.weight, 0.001f)
    }

    @Test
    fun `separator in a title does not break the entry`() {
        val back = SwipeHidden.decode(
            SwipeHidden.encode(HiddenSeries("s2", "a\u0001b", 1f)),
        )!!
        assertEquals("a b", back.title)
        assertEquals(1f, back.weight, 0.001f)
    }
}
