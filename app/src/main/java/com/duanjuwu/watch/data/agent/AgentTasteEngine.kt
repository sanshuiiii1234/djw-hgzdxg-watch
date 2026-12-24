// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import com.duanjuwu.watch.data.ContentRepository
import com.duanjuwu.watch.data.SwipeCard
import com.duanjuwu.watch.data.SwipeFeed
import com.duanjuwu.watch.data.SwipeTasteProfile
import com.duanjuwu.watch.data.model.Series

/**
 * Agent 个性化推荐的编排层：行为摘要 → 语义画像草稿 → **用户审核确认** → 候选剧情打分 → 缓存。
 *
 * 「人在回路」：AI 生成的画像先转成可读文本交用户审核修改，用户提交后 Agent 再严格依据
 * 这份文本分析打分；未确认的草稿不会自动用于推荐，也不会上屏。
 *
 * 与 [com.duanjuwu.watch.data.SwipeRecommender] 的关系：
 * 本类只产出「每部剧的语义加分量 + 推荐理由」，最终排序仍由 SwipeRecommender 统一完成，
 * 因此质量分、曝光去重、探索位、题材打散、「不感兴趣」硬过滤全部原样保留；
 * Agent 生效时这些语义分以最高权重主导排序。
 *
 * 性能：所有 HTTP 都在调用方提供的 IO 协程里；首屏先读缓存（零网络），
 * 后台再刷新画像与打分，绝不阻塞进入刷剧。
 */
class AgentTasteEngine(
    private val store: AgentTasteStore,
    private val client: AgentTasteClient = AgentTasteClient(),
) {

    fun settings(): AgentTasteSettings = store.settings()

    fun isActive(): Boolean {
        val s = store.settings()
        if (!s.enabled || s.model.isBlank()) return false
        return if (s.isBuiltInChannel) {
            s.relayUrl.isNotBlank()
        } else {
            s.apiKey.isNotBlank() && s.baseUrl.isNotBlank()
        }
    }

    /** Agent 是否已生效且画像经用户审核确认（此时 AI 推荐拥有最高优先级）。 */
    fun hasConfirmedProfile(): Boolean = isActive() && store.profile().confirmed

    /** 读某部剧的 AI 推荐理由（零网络、只读缓存），供刷剧卡片标注「为什么推给你」。 */
    fun reasonFor(cardId: String): String {
        if (!isActive() || cardId.isBlank() || !store.profile().confirmed) return ""
        return store.cachedBoost()[cardId]?.reason.orEmpty()
    }

    /** 首屏用：只从缓存匹配当前候选，零网络。 */
    fun cachedSemantic(cards: List<SwipeCard>): SemanticResult {
        if (!isActive() || !store.profile().confirmed) return SemanticResult()
        val cached = store.cachedBoost()
        if (cached.isEmpty()) return SemanticResult()
        val boost = HashMap<String, Float>()
        val reasons = HashMap<String, String>()
        cards.forEach { c ->
            cached[c.id]?.let { s ->
                if (s.boost != 0f) boost[c.id] = s.boost
                if (s.reason.isNotBlank()) reasons[c.id] = s.reason
            }
        }
        return SemanticResult(boost, reasons, store.profile().summary)
    }

    /**
     * 后台刷新：只用用户已确认的「偏好画像」给当前候选剧打分并缓存。
     * 不再读取/学习观看行为，也不会在后台私自改写用户输入的偏好画像。
     * 任何异常都安全降级，不抛出、不影响刷剧。
     */
    fun refresh(cards: List<SwipeCard>): SemanticResult {
        if (!isActive()) return SemanticResult()
        val profile = store.profile()
        if (!profile.confirmed) {
            store.recordRun(profileUpdated = false, scored = 0)
            return cachedSemantic(cards)
        }
        if (cards.isEmpty()) {
            store.recordRun(profileUpdated = false, scored = 0)
            return cachedSemantic(cards)
        }
        return runCatching {
            scoreAndRemember(profile, cards, store.settings(), profileUpdated = false)
        }.getOrElse {
            store.recordRun(profileUpdated = false, scored = 0, error = "AI 运行异常，已退回默认推荐")
            cachedSemantic(cards)
        }
    }

    /**
     * 用户输入偏好 → Agent 深度分析成结构化画像 → 按这份画像给候选剧打分并保存。
     * 这是唯一的画像来源：不再依赖观看/收藏/点赞等行为数据。
     */
    fun analyzePreference(
        preferenceText: String,
        cards: List<SwipeCard>,
    ): String {
        val clean = preferenceText.trim()
        if (clean.isBlank()) return "✗ 请先输入你的偏好（想看什么、不想看什么）"
        store.saveBoost(emptyMap()) // 偏好变更：清掉上一版偏好留下的语义分
        val s = store.settings()
        val parsed = client.confirmProfile(clean, s)
        val profile = (parsed ?: AgentTaste.parseDraftLocally(clean)).copy(
            confirmed = true,
            preferenceText = clean,
            draftText = clean,
            generatedAt = System.currentTimeMillis(),
        )
        store.saveProfile(profile)
        val result = if (cards.isEmpty()) SemanticResult() else scoreAndRemember(profile, cards, s, profileUpdated = true)
        val tag = if (parsed != null) "AI 已深度分析你的偏好" else "AI 暂不可用，已按偏好文本本地生效"
        val top = result.boost.size
        return "✓ 偏好已生效（$tag），本次为 $top 部剧打分，刷剧将按 3:1 混合推荐"
    }

    /** 用户偏好是否已生效（首页 / 刷剧据此决定是否按偏好实时召回）。 */
    fun preferenceActive(): Boolean = hasConfirmedProfile()

    /**
     * 按用户偏好关键词实时召回内容，并给召回结果打分、合并进缓存（不覆盖已有分）。
     * 召回内容即使 AI 暂不可用也带一个基础偏好正分，保证仍按偏好推送；
     * 全部在调用方提供的 IO 协程里执行，任何异常安全降级为空列表。
     */
    suspend fun recallPreference(
        repo: ContentRepository,
        excludeIds: Set<String>,
        page: Int,
    ): List<Series> {
        if (!hasConfirmedProfile()) return emptyList()
        return runCatching {
            val profile = store.profile()
            val items = AgentPreferenceFeed.recall(
                profile = profile,
                preferenceText = profile.preferenceText,
                excludeIds = excludeIds,
                page = page,
                search = { q, p -> repo.search(q, p) },
            )
            if (items.isEmpty()) return@runCatching emptyList()
            val cards = SwipeFeed.fromSeries(items)
            val existing = store.cachedBoost()
            val fresh = cards.filter { it.id !in existing }
            if (fresh.isNotEmpty()) {
                // 只落基础偏好分，保证召回内容立即进入「感兴趣」队列；不在首屏阻塞等慢速 AI 打分，
                // 精准分与理由由刷剧后台 refresh() 逐批覆盖。
                val merged = HashMap(existing)
                fresh.forEach { merged[it.id] = AgentCardScore(1.0f, "符合你的偏好") }
                store.saveBoost(merged)
            }
            items
        }.getOrDefault(emptyList())
    }

    private fun scoreAndRemember(
        profile: AgentTasteProfile,
        cards: List<SwipeCard>,
        s: AgentTasteSettings,
        profileUpdated: Boolean,
    ): SemanticResult {
        val scores = client.scoreCards(profile, cards, s)
        if (scores.isNotEmpty()) {
            store.mergeBoost(scores)
            val now = System.currentTimeMillis()
            val top = cards.mapNotNull { c ->
                val sc = scores[c.id] ?: return@mapNotNull null
                if (sc.boost <= 0f) return@mapNotNull null
                AgentRecommendItem(c.id, c.title, sc.boost, sc.reason, now)
            }.sortedByDescending { it.boost }.take(10)
            if (top.isNotEmpty()) store.recordRecommendations(top)
        }
        store.recordRun(profileUpdated, scored = scores.size, error = client.lastError)
        val boost = scores.filterValues { it.boost != 0f }.mapValues { it.value.boost }
        val reasons = scores.filterValues { it.reason.isNotBlank() }.mapValues { it.value.reason }
        return SemanticResult(boost, reasons, profile.summary)
    }
}
