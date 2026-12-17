// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeRecommenderTest {

    private fun card(
        id: String,
        tags: List<String> = emptyList(),
        collect: Long = 0L,
        digg: Long = 0L,
        heat: String = "",
    ) = SwipeCard(
        id = id,
        title = id,
        tags = tags,
        collectCount = collect,
        diggCount = digg,
        heatText = heat,
    )

    @Test
    fun `empty data keeps original order`() {
        val cards = listOf(card("a"), card("b"), card("c"))
        val ranked = SwipeRecommender.rank(cards, SwipeTasteProfile())
        assertEquals(listOf("a", "b", "c"), ranked.map { it.id })
    }

    @Test
    fun `exposure sinks recently shown card below fresh one`() {
        val cards = listOf(
            card("shown", collect = 9_000_000L),
            card("fresh"),
        )
        val exposure = mapOf("shown" to 1_000L)
        val ranked = SwipeRecommender.rank(cards, SwipeTasteProfile(), exposure, now = 2_000L)
        assertEquals(listOf("fresh", "shown"), ranked.map { it.id })
    }

    @Test
    fun `expired exposure no longer penalizes`() {
        val cfg = SwipeRecommender.Config(exposureTtlMs = 1_000L)
        val cards = listOf(card("old", collect = 9_000_000L), card("fresh"))
        val exposure = mapOf("old" to 0L)
        val ranked = SwipeRecommender.rank(cards, SwipeTasteProfile(), exposure, now = 5_000L, config = cfg)
        assertEquals("old", ranked.first().id)
    }

    @Test
    fun `exposure penalty decays linearly with age`() {
        val cfg = SwipeRecommender.Config(exposurePenalty = 6f, exposureTtlMs = 100L)
        val fresh = SwipeRecommender.exposurePenalty("x", emptyMap(), now = 50L, config = cfg)
        val recent = SwipeRecommender.exposurePenalty("x", mapOf("x" to 50L), now = 50L, config = cfg)
        val half = SwipeRecommender.exposurePenalty("x", mapOf("x" to 0L), now = 50L, config = cfg)
        assertEquals(0f, fresh, 0.001f)
        assertEquals(6f, recent, 0.001f)
        assertEquals(3f, half, 0.001f)
    }

    @Test
    fun `hidden series are filtered out`() {
        val cards = listOf(card("a"), card("b"), card("c"))
        val profile = SwipeTasteProfile(hidden = setOf("b"))
        val ranked = SwipeRecommender.rank(cards, profile)
        assertEquals(listOf("a", "c"), ranked.map { it.id })
    }

    @Test
    fun `rank deduplicates by id preserving first`() {
        val cards = listOf(card("a", collect = 10L), card("a", collect = 99L), card("b"))
        val ranked = SwipeRecommender.rank(cards, SwipeTasteProfile())
        assertEquals(2, ranked.size)
        assertEquals(10L, ranked.first { it.id == "a" }.collectCount)
    }

    @Test
    fun `quality score rises with collect digg and heat`() {
        val low = SwipeRecommender.qualityScore(card("x", collect = 100L, digg = 10L, heat = "1万播放"))
        val high = SwipeRecommender.qualityScore(card("y", collect = 5_000_000L, digg = 500_000L, heat = "3亿播放"))
        assertTrue(high > low)
        assertEquals(0f, SwipeRecommender.qualityScore(card("z")), 0.001f)
    }

    @Test
    fun `log norm is bounded between zero and one`() {
        assertEquals(0f, SwipeRecommender.logNorm(0L), 0.001f)
        assertEquals(1f, SwipeRecommender.logNorm(100_000_000L), 0.001f)
        assertEquals(1f, SwipeRecommender.logNorm(900_000_000L), 0.001f)
        val mid = SwipeRecommender.logNorm(10_000L)
        assertTrue(mid > 0.4f && mid < 0.6f)
    }

    @Test
    fun `heat text parses wan and yi units`() {
        assertEquals(120_000_000L, SwipeRecommender.heatValue("1.2亿播放"))
        assertEquals(35_000L, SwipeRecommender.heatValue("3.5万收藏"))
        assertEquals(800L, SwipeRecommender.heatValue("800次播放"))
        assertEquals(0L, SwipeRecommender.heatValue(""))
        assertEquals(0L, SwipeRecommender.heatValue("热门"))
    }

    @Test
    fun `personalize local off ignores tag affinity`() {
        val cards = listOf(card("matched", tags = listOf("甜宠")), card("other", tags = listOf("悬疑")))
        val profile = SwipeTasteProfile(tagScores = mapOf("甜宠" to 5f))
        val personalized = SwipeRecommender.rank(
            cards, profile, config = SwipeRecommender.Config(personalizeLocal = true),
        )
        val server = SwipeRecommender.rank(
            cards, profile, config = SwipeRecommender.Config(personalizeLocal = false),
        )
        assertEquals("matched", personalized.first().id)
        // 关掉本地口味：两部质量/曝光都相同，保持服务端原序
        assertEquals(listOf("matched", "other"), server.map { it.id })
    }

    @Test
    fun `seen card sinks below unseen`() {
        val cards = listOf(card("watched"), card("unseen"))
        val profile = SwipeTasteProfile(seen = setOf("watched"))
        val ranked = SwipeRecommender.rank(cards, profile)
        assertEquals(listOf("unseen", "watched"), ranked.map { it.id })
    }

    @Test
    fun `diversify limits consecutive same genre`() {
        val cards = listOf(
            card("a1", tags = listOf("甜宠"), collect = 900L),
            card("a2", tags = listOf("甜宠"), collect = 800L),
            card("a3", tags = listOf("甜宠"), collect = 700L),
            card("b1", tags = listOf("悬疑"), collect = 10L),
        )
        val ranked = SwipeRecommender.rank(cards, SwipeTasteProfile())
        // 最多连排 2 部甜宠，第 3 部甜宠要被悬疑打断
        assertEquals("b1", ranked[2].id)
    }

    @Test
    fun `exploration lifts fresh tail item near front and keeps count`() {
        val cards = (0 until 14).map { card("c$it") }
        val ranked = SwipeRecommender.rank(
            cards,
            SwipeTasteProfile(),
            config = SwipeRecommender.Config(exploreEvery = 2),
        )
        assertEquals(14, ranked.size)
        assertEquals(14, ranked.map { it.id }.toSet().size)
        // 第 2 个位置插入了尾部探索位（c7），避免总看同样的前排
        assertEquals("c7", ranked[2].id)
    }

    @Test
    fun `fresh count ignores exposed and expired ids`() {
        val cfg = SwipeRecommender.Config(exposureTtlMs = 1_000L)
        val cards = listOf(card("a"), card("b"), card("c"), card("d"))
        val exposure = mapOf("a" to 900L, "b" to 0L)
        assertEquals(3, SwipeRecommender.freshCount(cards, exposure, now = 1_000L, config = cfg))
    }

    @Test
    fun `is actively exposed only within ttl`() {
        val cfg = SwipeRecommender.Config(exposureTtlMs = 1_000L)
        assertTrue(SwipeRecommender.isActivelyExposed("x", mapOf("x" to 500L), 1_000L, cfg))
        assertTrue(!SwipeRecommender.isActivelyExposed("x", mapOf("x" to 0L), 1_000L, cfg))
        assertTrue(!SwipeRecommender.isActivelyExposed("y", mapOf("x" to 500L), 1_000L, cfg))
    }
}
