// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import com.duanjuwu.watch.data.SwipeCard
import com.duanjuwu.watch.data.SwipeRecommender
import com.duanjuwu.watch.data.SwipeTasteProfile
import com.duanjuwu.watch.data.db.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTasteTest {

    @Test
    fun `watch weight distinguishes finish half and quick swipe`() {
        assertEquals(0f, AgentTaste.watchWeight(1000L, 10_000L), 0.001f)
        assertEquals(0.5f, AgentTaste.watchWeight(6000L, 10_000L), 0.001f)
        assertEquals(1f, AgentTaste.watchWeight(9500L, 10_000L), 0.001f)
        assertEquals(0f, AgentTaste.watchWeight(5000L, 0L), 0.001f)
    }

    @Test
    fun `digest combines history favorites and dislikes`() {
        val history = listOf(
            WatchHistoryEntity("1", "复仇女主", "", "e1", 1, 9500L, 10_000L, 0L, "test"),
            WatchHistoryEntity("2", "弃剧一部", "", "e1", 1, 2000L, 10_000L, 0L, "test"),
        )
        val profile = SwipeTasteProfile(
            liked = setOf("1"),
            digged = setOf("3"),
            hidden = setOf("4"),
        )
        val tags = mapOf(
            "1" to listOf("都市", "复仇"),
            "3" to listOf("甜宠"),
            "4" to listOf("虐恋"),
        )
        val titles = mapOf("3" to "甜宠剧", "4" to "虐恋剧")
        val digest = AgentTaste.buildDigest(history, profile, tags, titles)
        assertTrue(digest.positives.any { it.title == "复仇女主" && it.action == "收藏" })
        assertTrue(digest.positives.any { it.title == "甜宠剧" && it.action == "点赞" })
        assertTrue(digest.negatives.any { it.title == "虐恋剧" && it.action == "不感兴趣" })
        assertTrue(digest.negatives.any { it.title == "弃剧一部" && it.action == "看到20%弃剧" })
        assertTrue(digest.fingerprint.contains("p="))
        assertFalse(digest.isEmpty)
    }

    @Test
    fun `draft text renders and parses back sections`() {
        val profile = AgentTasteProfile(
            likes = listOf("女主复仇+爽感", "现代都市逆袭"),
            dislikes = listOf("虐恋", "悲剧结局"),
            rules = listOf("命中复仇优先"),
            summary = "爱爽剧",
        )
        val text = AgentTaste.profileToDraftText(profile)
        assertTrue(text.contains("口味总结：爱爽剧"))
        assertTrue(text.contains("- 女主复仇+爽感"))
        assertTrue(text.contains("- 虐恋"))

        val parsed = AgentTaste.parseDraftLocally(text)
        assertEquals(listOf("女主复仇+爽感", "现代都市逆袭"), parsed.likes)
        assertEquals(listOf("虐恋", "悲剧结局"), parsed.dislikes)
        assertEquals(listOf("命中复仇优先"), parsed.rules)
        assertEquals("爱爽剧", parsed.summary)
        assertTrue(parsed.confirmed)
    }

    @Test
    fun `user edited draft text is strictly respected on local parse`() {
        val edited = """
            口味总结：只看重生复仇，不要甜宠
            偏爱：
            - 重生复仇
            - 打脸爽感
            雷区：
            - 甜宠
        """.trimIndent()
        val parsed = AgentTaste.parseDraftLocally(edited)
        assertEquals("只看重生复仇，不要甜宠", parsed.summary)
        assertEquals(listOf("重生复仇", "打脸爽感"), parsed.likes)
        assertEquals(listOf("甜宠"), parsed.dislikes)
    }

    @Test
    fun `preference keywords keep positive tastes and drop dislikes`() {
        val profile = AgentTasteProfile(
            likes = listOf("女主复仇+爽感", "现代都市逆袭"),
            dislikes = listOf("虐恋", "悲剧结局"),
            rules = listOf("命中重生优先"),
        )
        val keys = AgentPreferenceFeed.keywords(profile, "喜欢女主重生复仇；不要虐恋和悲剧结局")
        assertTrue(keys.any { it.contains("复仇") || it.contains("重生") })
        assertTrue(keys.any { it.contains("逆袭") })
        assertFalse(keys.any { it.contains("虐恋") })
        assertFalse(keys.any { it.contains("悲剧") })
    }

    @Test
    fun `preference interleave keeps three to one ratio and dedupes`() {
        val preferred = (0 until 6).map { com.duanjuwu.watch.data.model.Series("p$it", "偏好$it") }
        val default = (0 until 2).map { com.duanjuwu.watch.data.model.Series("d$it", "默认$it") }
        val mixed = AgentPreferenceFeed.interleave(preferred, default) { it.id }
        assertEquals(listOf("p0", "p1", "p2", "d0", "p3", "p4", "p5", "d1"), mixed.map { it.id })
        val overlap = AgentPreferenceFeed.interleave(
            listOf(com.duanjuwu.watch.data.model.Series("x", "X")),
            listOf(com.duanjuwu.watch.data.model.Series("x", "X"), com.duanjuwu.watch.data.model.Series("y", "Y")),
        ) { it.id }
        assertEquals(listOf("x", "y"), overlap.map { it.id })
    }

    @Test
    fun `agent mix interleaves three interested cards then one default card`() {
        val cards = (0 until 8).map { SwipeCard(id = "c$it") }
        val boost = mapOf(
            "c0" to 2f, "c1" to 1.8f, "c2" to 1.5f,
            "c3" to 1.2f, "c4" to 1f, "c5" to 0.8f,
        )
        val ranked = SwipeRecommender.rank(
            cards = cards,
            profile = SwipeTasteProfile(),
            now = 1000L,
            config = SwipeRecommender.Config(
                semanticBoost = boost,
                agentMixRatio = 3,
                exploreEvery = 0,
            ),
        )
        val flags = ranked.map { (boost[it.id] ?: 0f) > 0f }
        assertEquals(listOf(true, true, true, false, true, true, true, false), flags)
        assertEquals(cards.map { it.id }.toSet(), ranked.map { it.id }.toSet())
    }

    @Test
    fun `agent mix falls back to remaining pool when one side runs out`() {
        val cards = (0 until 5).map { SwipeCard(id = "c$it") }
        val boost = mapOf("c0" to 2f, "c1" to 1f)
        val ranked = SwipeRecommender.rank(
            cards = cards,
            profile = SwipeTasteProfile(),
            now = 1000L,
            config = SwipeRecommender.Config(
                semanticBoost = boost, agentMixRatio = 3, exploreEvery = 0,
            ),
        )
        assertEquals(cards.map { it.id }.toSet(), ranked.map { it.id }.toSet())
        assertEquals(5, ranked.size)
    }

    @Test
    fun `regenerated draft keeps user deletions additions and summary edits`() {
        val baseline = """
            口味总结：爱看逆袭爽剧
            偏爱：
            - 女主复仇
            - 现代都市逆袭
            雷区：
            - 虐恋
        """.trimIndent()
        val userEdited = """
            口味总结：只看复仇，不看甜宠
            偏爱：
            - 女主复仇
            - 打脸不拖沓
            雷区：
            - 虐恋
            - 甜宠
        """.trimIndent()
        // 新一次行为分析又把旧条目全推出来了
        val fresh = AgentTasteProfile(
            likes = listOf("现代都市逆袭", "女主复仇", "职场逆袭"),
            dislikes = listOf("虐恋", "悲剧结局"),
            rules = listOf("复仇优先"),
            summary = "AI新总结",
        )
        val merged = AgentTaste.mergeUserEdits(fresh, baseline, userEdited)
        // 用户删掉的条目不能复活
        assertFalse(merged.likes.any { it.contains("现代都市逆袭") })
        // 用户新增的条目保留在对应分段
        assertTrue(merged.likes.any { it == "打脸不拖沓" })
        assertTrue(merged.dislikes.any { it == "甜宠" })
        // 用户保留的旧条目也保留，AI 新发现仍可补充
        assertTrue(merged.likes.any { it == "女主复仇" })
        assertTrue(merged.likes.any { it == "职场逆袭" })
        // 用户改过的总结以用户为准
        assertEquals("只看复仇，不看甜宠", merged.summary)
    }

    @Test
    fun `regenerated draft clears summary when user deleted it`() {
        val baseline = "口味总结：爱甜宠\n偏爱：\n- 甜宠"
        val userEdited = "偏爱：\n- 甜宠"
        val fresh = AgentTasteProfile(summary = "爱甜宠", likes = listOf("甜宠", "霸总"))
        val merged = AgentTaste.mergeUserEdits(fresh, baseline, userEdited)
        assertEquals("", merged.summary)
        assertTrue(merged.likes.contains("霸总"))
    }

    @Test
    fun `profile json parses rules and confirmed defaults false`() {
        val raw = "{\"likes\":[\"复仇\"],\"dislikes\":[\"虐恋\"],\"rules\":[\"复仇优先\"],\"summary\":\"爱爽剧\"}"
        val p = AgentTaste.parseProfileJson(raw)!!
        assertEquals(listOf("复仇优先"), p.rules)
        assertFalse("未审核画像默认草稿状态", p.confirmed)
    }

    @Test
    fun `semantic weight makes agent dominate ranking`() {
        // a 质量分更高（大量收藏），b 无数据；但 Agent 强推 b：加权重后必须排第一
        val a = SwipeCard("a", tags = listOf("都市"), collectCount = 5_000_000, diggCount = 5_000_000)
        val b = SwipeCard("b", tags = listOf("都市"))
        val ranking = SwipeRecommender.rank(
            cards = listOf(a, b),
            profile = SwipeTasteProfile(),
            config = SwipeRecommender.Config(
                semanticBoost = mapOf("b" to 2f),
                semanticWeight = 5f,
            ),
        )
        assertEquals(listOf("b", "a"), ranking.map { it.id })
    }

    @Test
    fun `parse profile json tolerates code fence`() {
        val raw = "```json\n{\"likes\":[\"女主复仇\"],\"dislikes\":[\"虐恋\"],\"summary\":\"爱爽剧\"}\n```"
        val p = AgentTaste.parseProfileJson(raw)!!
        assertEquals(listOf("女主复仇"), p.likes)
        assertEquals(listOf("虐恋"), p.dislikes)
        assertEquals("爱爽剧", p.summary)
    }

    @Test
    fun `parse score json clamps and filters invalid indices`() {
        val cards = listOf(SwipeCard("a"), SwipeCard("b"))
        val raw = "{\"matches\":[{\"i\":0,\"score\":9,\"reason\":\"很合口味\"},{\"i\":5,\"score\":1},{\"i\":1,\"score\":-3,\"reason\":\"踩雷\"}]}"
        val scores = AgentTaste.parseScoreJson(raw, cards)
        assertEquals(2, scores.size)
        assertEquals(2f, scores["a"]!!.boost, 0.001f)
        assertEquals(-2f, scores["b"]!!.boost, 0.001f)
        assertEquals("很合口味", scores["a"]!!.reason)
    }

    @Test
    fun `semantic boost changes ranking without altering hidden filter`() {
        val a = SwipeCard("a", tags = listOf("都市"))
        val b = SwipeCard("b", tags = listOf("都市"))
        val profile = SwipeTasteProfile(hidden = setOf("b"))
        val ranking = SwipeRecommender.rank(
            cards = listOf(a, b),
            profile = profile,
            config = SwipeRecommender.Config(semanticBoost = mapOf("a" to 1.5f)),
        )
        assertEquals(listOf("a"), ranking.map { it.id })
    }

    @Test
    fun `semantic boost promotes matching candidate`() {
        val a = SwipeCard("a", tags = listOf("都市"))
        val b = SwipeCard("b", tags = listOf("都市"))
        val ranking = SwipeRecommender.rank(
            cards = listOf(a, b),
            profile = SwipeTasteProfile(),
            config = SwipeRecommender.Config(semanticBoost = mapOf("b" to 1.5f)),
        )
        assertEquals(listOf("b", "a"), ranking.map { it.id })
    }

    @Test
    fun `presets are free and thinking off inferred`() {
        assertTrue(AgentTastePresets.all.isNotEmpty())
        assertTrue(AgentTastePresets.byId("zhipu_flash")!!.isFree)
        assertTrue(AgentTastePresets.needsThinkingOff("deepseek-flash"))
        assertTrue(AgentTastePresets.needsThinkingOff("glm-4.7-flash"))
        assertTrue(AgentTastePresets.needsThinkingOff("glm-4.6v-flash"))
        assertFalse(AgentTastePresets.needsThinkingOff("glm-4-flash"))
    }

    @Test
    fun `extra free presets and custom api are configured`() {
        val zhipu46v = AgentTastePresets.byId("zhipu_46v")!!
        val hunyuan = AgentTastePresets.byId("tencent_hunyuan")!!
        val openrouter = AgentTastePresets.byId("openrouter")!!
        val custom = AgentTastePresets.byId("custom_api")!!

        assertTrue(zhipu46v.isFree)
        assertEquals("glm-4.6v-flash", zhipu46v.model)
        assertEquals("glm-4.6v-flash", zhipu46v.visionModel)
        assertTrue(zhipu46v.needsThinkingOff)

        assertTrue(hunyuan.isFree)
        assertEquals("hunyuan-lite", hunyuan.model)
        assertEquals(
            "https://api.hunyuan.cloud.tencent.com/v1/chat/completions",
            AgentTasteClient.chatUrl(hunyuan.baseUrl),
        )

        assertTrue(openrouter.isFree)
        assertTrue(openrouter.model.endsWith(":free"))
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            AgentTasteClient.chatUrl(openrouter.baseUrl),
        )

        assertTrue(custom.isCustom)
        assertFalse(custom.builtInChannel)
        assertFalse(custom.isFree)
        assertTrue(custom.baseUrl.isEmpty() && custom.model.isEmpty())

        // 自定义预设走普通 Bearer Key 路径，不是内置通道
        val s = AgentTasteSettings(
            presetId = "custom_api",
            baseUrl = "https://my.gateway/v1",
            apiKey = "sk-mine",
            model = "my-model",
        )
        assertFalse(s.isBuiltInChannel)
        assertEquals("https://my.gateway/v1/chat/completions", s.effectiveEndpoint)
    }

    @Test
    fun `chat url normalization handles common bases`() {
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            AgentTasteClient.chatUrl(" open.bigmodel.cn/api/paas/v4 "),
        )
        assertEquals(
            "https://api.deepseek.com/chat/completions",
            AgentTasteClient.chatUrl("https://api.deepseek.com/chat/completions"),
        )
        assertEquals(
            "https://api.siliconflow.cn/v1/chat/completions",
            AgentTasteClient.chatUrl("https://api.siliconflow.cn/v1/"),
        )
        assertEquals(
            "https://api.agnes-ai.cn/v1/chat/completions",
            AgentTasteClient.chatUrl(AgentTastePresets.byId("agnes_cn")!!.baseUrl),
        )
        assertEquals(
            "https://apihub.agnes-ai.com/v1/chat/completions",
            AgentTasteClient.chatUrl(AgentTastePresets.byId("agnes_intl")!!.baseUrl),
        )
    }

    @Test
    fun `agnes presets are default free and need no thinking off`() {
        val relay = AgentTastePresets.byId("agnes_relay")!!
        val cn = AgentTastePresets.byId("agnes_cn")!!
        val intl = AgentTastePresets.byId("agnes_intl")!!
        assertEquals("agnes_relay", AgentTastePresets.all.first().id)
        assertTrue(relay.isFree)
        assertTrue(relay.builtInChannel)
        assertEquals(listOf("agnes-3.0-flash"), relay.channelModels)
        assertTrue(cn.isFree)
        assertTrue(intl.isFree)
        assertTrue(cn.modelsHidden)
        assertTrue(intl.modelsHidden)
        assertFalse(AgentTastePresets.needsThinkingOff(cn.model))
        assertEquals("agnes-3.0-flash", cn.model)
        assertEquals("agnes-3.0-flash", intl.model)
        assertEquals("agnes_relay", AgentTasteSettings().presetId)
        assertEquals("agnes-3.0-flash", AgentTasteSettings().model)
        assertEquals(DEFAULT_RELAY_URL, AgentTasteSettings().relayUrl)
        assertEquals(DEFAULT_RELAY_URL, AgentTasteSettings().effectiveEndpoint)
        assertTrue(DEFAULT_RELAY_URL.startsWith("https://"))
    }

    @Test
    fun `built-in channel uses relay endpoint directly`() {
        val s = AgentTasteSettings(
            presetId = "agnes_relay",
            relayUrl = " https://my.server/agnes/v1/chat/completions ",
        )
        assertTrue(s.isBuiltInChannel)
        assertEquals("https://my.server/agnes/v1/chat/completions", s.effectiveEndpoint)
    }
}
