// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

/**
 * 题材标签的清洗规则。
 *
 * 榜单/推荐行里的 `tags` 混着两种东西：真正的题材（都市、甜宠、悬疑）和
 * 「12.3万收藏」「1.2亿播放」这类热度文案。热度文案每部剧都不一样，
 * 拿去学口味只会得到一堆永远不匹配的标签，所以统一在这里分拣。
 */
object SwipeTags {

    private val HEAT_HINTS = listOf(
        "收藏", "点赞", "播放", "热度", "评分", "人追", "追更", "更新至", "完结",
    )

    /** 热度/数据类文案：不参与口味学习，也不当题材展示。 */
    fun isHeatTag(value: String): Boolean {
        val text = value.trim()
        if (text.isEmpty()) return false
        if (text.contains("万") || text.contains("亿")) return true
        return HEAT_HINTS.any { text.contains(it) }
    }

    /** 真正的题材标签：短、非热度文案、非数字。 */
    fun isGenreTag(value: String): Boolean {
        val text = value.trim()
        if (text.length !in 2..8) return false
        if (isHeatTag(text)) return false
        return text.any { it.code in 0x4E00..0x9FFF }
    }

    fun genres(tags: List<String>): List<String> = tags
        .asSequence()
        .map { it.trim() }
        .filter(::isGenreTag)
        .distinct()
        .toList()

    /** 一张卡的主题材：排序靠前的第一个题材标签。 */
    fun primary(card: SwipeCard): String? = genres(card.tags).firstOrNull()
}
