// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import com.duanjuwu.watch.data.model.SearchPage
import com.duanjuwu.watch.data.model.Series

/**
 * 用户偏好驱动的「实时召回 + 3:1 混排」。
 *
 * 为什么需要它：只给服务端默认推荐流里已有的十几部剧打语义分，翻页后新内容没有分数，
 * 就会退化成默认推荐，用户体感是「只推几本应付我」。本类直接按用户偏好里的正向关键词
 * 去内容源实时检索（[recall]），再与默认推荐按 [INTEREST_RATIO] 混排（[interleave]），
 * 使每一页、每一次翻页都持续推符合偏好的内容，而不是一次性打分。
 *
 * 纯逻辑（检索以函数注入），便于 JVM 单测锁定关键词提取与 3:1 比例。
 */
object AgentPreferenceFeed {

    /** 感兴趣内容 : 默认推荐内容 = 3 : 1。 */
    const val INTEREST_RATIO = 3

    private val SPLIT = Regex("[+＋、，,。;；·/｜|&及和与\\s\\-_]+")
    private val PREFIX_NOISE = Regex("^(喜欢|偏爱|想看|爱看|要看|看|推荐|来点|来几部|最好是|可以|请|给我|我要|最爱|平替)")
    private val NEGATIVE_HINT = Regex("(不要|避开|排斥|雷区|讨厌|拒绝|别|不喜|不看|虐|悲剧|烂尾)")

    /**
     * 从 Agent 分析出的画像（likes/rules）与用户偏好原文里提取正向检索关键词。
     * 只取想看的方向，剔除雷区，避免召回用户明确排斥的内容。
     */
    fun keywords(profile: AgentTasteProfile, preferenceText: String = ""): List<String> {
        val out = LinkedHashSet<String>()
        fun add(raw: String) {
            val cleaned = raw.trim().replace(PREFIX_NOISE, "").trim()
            if (cleaned.length !in 2..10) return
            if (NEGATIVE_HINT.containsMatchIn(cleaned)) return
            out += cleaned
        }
        profile.likes.forEach { item ->
            SPLIT.split(item).forEach { add(it) }
            add(item)
        }
        profile.rules.forEach { item -> SPLIT.split(item).forEach { add(it) } }
        // 原文里「喜欢/想看」段也可能有画像漏掉的细词，补进来
        if (preferenceText.isNotBlank()) {
            val positivePart = preferenceText.split(NEGATIVE_HINT).firstOrNull().orEmpty()
            SPLIT.split(positivePart).forEach { add(it) }
        }
        // 短词优先（搜索命中面更广），再按出现顺序补足
        return out.sortedBy { it.length }.take(8).toList()
    }

    /**
     * 按偏好关键词实时检索一页内容。关键词随 [page] 轮转，翻页时换关键词并累加搜索页码，
     * 保证可以持续召回新内容，而不是反复搜索同一批。
     *
     * @param search 注入的内容源检索函数（如 `{ q, p -> repo.search(q, p) }`）
     * @param queriesPerPage 每页用几个关键词召回，默认 2
     */
    suspend fun recall(
        profile: AgentTasteProfile,
        preferenceText: String,
        excludeIds: Set<String>,
        page: Int,
        search: suspend (String, Int) -> SearchPage,
        queriesPerPage: Int = 2,
    ): List<Series> {
        val keys = keywords(profile, preferenceText)
        if (keys.isEmpty()) return emptyList()
        val safePage = page.coerceAtLeast(1)
        val out = LinkedHashMap<String, Series>()
        for (i in 0 until queriesPerPage.coerceAtLeast(1)) {
            val slot = (safePage - 1) * queriesPerPage + i
            val key = keys[slot % keys.size]
            val searchPage = 1 + slot / keys.size
            val items = runCatching { search(key, searchPage) }.getOrNull()?.items.orEmpty()
            items.forEach { s ->
                if (s.id.isNotBlank() && s.id !in excludeIds) out.putIfAbsent(s.id, s)
            }
        }
        return out.values.toList()
    }

    /**
     * 按 [ratio] 部感兴趣内容 + 1 部默认推荐的节奏交错两个队列，按 [idOf] 去重，
     * 任一队列耗尽后按剩余顺序补齐，不丢内容。
     */
    fun <T> interleave(
        preferred: List<T>,
        default: List<T>,
        ratio: Int = INTEREST_RATIO,
        idOf: (T) -> String,
    ): List<T> {
        val step = ratio.coerceAtLeast(1)
        val out = ArrayList<T>(preferred.size + default.size)
        val seen = HashSet<String>()
        var pi = 0
        var di = 0
        while (pi < preferred.size || di < default.size) {
            repeat(step) {
                if (pi < preferred.size) {
                    val item = preferred[pi++]
                    if (seen.add(idOf(item))) out += item
                }
            }
            if (di < default.size) {
                val item = default[di++]
                if (seen.add(idOf(item))) out += item
            }
        }
        return out
    }
}
