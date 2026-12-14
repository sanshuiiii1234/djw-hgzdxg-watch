// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.Series

/**
 * 刷剧流里的一张卡：只够画出「下一部」封面页的剧名/封面/简介，
 * 真正起播仍由详情接口补齐，避免滑到一半才开始请求封面。
 */
data class SwipeCard(
    val id: String,
    val title: String = "",
    val cover: String = "",
    val description: String = "",
    val episodeCount: Int = 0,
    val collectCount: Long = 0L,
    /** 官方点赞数；0=未知，按钮显示「点赞」而不是假数字。 */
    val diggCount: Long = 0L,
    val heatText: String = "",
    /** 题材标签：本地口味模型按它给相似剧加权，不参与展示。 */
    val tags: List<String> = emptyList(),
)

/**
 * 刷剧卡片的纯数据转换：入口页把推荐/榜单结果一次带进播放器，
 * 播放器不再为「下一张卡长什么样」多发一轮请求。
 */
object SwipeFeed {

    fun fromSeries(items: List<Series>): List<SwipeCard> = items
        .asSequence()
        .filter { it.id.isNotBlank() }
        .map {
            SwipeCard(
                id = it.id,
                title = it.title,
                cover = it.cover,
                description = it.description,
                episodeCount = it.episodeCount,
                collectCount = it.collectCount,
                diggCount = it.diggCount,
                heatText = it.heatText,
                tags = it.tags,
            )
        }
        .distinctBy { it.id }
        .toList()

    /**
     * 由 Intent 里的并行数组还原卡片。以 ids 为准，任何可选数组缺失或长度不足
     * 都只让对应字段留空，不抛异常、不丢剧。
     */
    fun merge(
        ids: List<String>?,
        titles: List<String>? = null,
        covers: List<String>? = null,
        descriptions: List<String>? = null,
        episodeCounts: IntArray? = null,
        collectCounts: LongArray? = null,
        heatTexts: List<String>? = null,
        tagsList: List<String>? = null,
        diggCounts: LongArray? = null,
    ): List<SwipeCard> {
        val safeIds = ids.orEmpty()
        return safeIds.mapIndexed { index, id ->
            SwipeCard(
                id = id,
                title = titles?.getOrNull(index).orEmpty(),
                cover = covers?.getOrNull(index).orEmpty(),
                description = descriptions?.getOrNull(index).orEmpty(),
                episodeCount = episodeCounts?.getOrNull(index) ?: 0,
                collectCount = collectCounts?.getOrNull(index) ?: 0L,
                diggCount = diggCounts?.getOrNull(index) ?: 0L,
                heatText = heatTexts?.getOrNull(index).orEmpty(),
                // 每张卡的 tags 用 \u0001 连接后随 Intent 带过来；空串即无标签
                tags = tagsList?.getOrNull(index)
                    .orEmpty()
                    .split('\u0001')
                    .filter { it.isNotBlank() },
            )
        }
    }

    /**
     * 把一批新卡插进现有剧单：按 id 去重，插在 [insertAfter] 之后，
     * 但绝不插到当前正在看的 [currentIndex] 前面——否则索引和画面会错位。
     */
    fun insertAfter(
        existing: List<SwipeCard>,
        fresh: List<SwipeCard>,
        insertAfter: Int,
        currentIndex: Int,
    ): List<SwipeCard> {
        val usable = fresh.filter { it.id.isNotBlank() }.distinctBy { it.id }
        if (usable.isEmpty()) return existing
        if (existing.isEmpty()) return usable
        val seen = existing.mapTo(HashSet(existing.size)) { it.id }
        val add = usable.filter { seen.add(it.id) }
        if (add.isEmpty()) return existing
        // 下界也要夹住：索引可能因为恢复/补页暂时越界，宁可追加到尾部
        val lower = (currentIndex + 1).coerceIn(0, existing.size)
        val at = insertAfter.coerceIn(lower, existing.size)
        return existing.toMutableList().apply { addAll(at, add) }
    }
}
