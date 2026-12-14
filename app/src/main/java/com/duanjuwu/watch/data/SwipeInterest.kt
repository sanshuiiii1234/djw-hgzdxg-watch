// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.CatalogPage
import com.duanjuwu.watch.data.model.HomeCategory
import com.duanjuwu.watch.data.model.Series
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 「按口味找同题材」：抖音式推荐的关键一步。
 *
 * 首页推荐流本身是通用的，光靠重排只能把已有的几部换个顺序。
 * 这里拿口味档案里最重的题材标签，去分类落地页的题材频道捞一批新剧，
 * 于是「爱看都市甜宠」的用户下一次进来会看到更多同类新剧，而不是同一批老面孔。
 *
 * 只在后台跑（播放器起播之后），不拖慢进入刷剧。
 */
object SwipeInterest {

    /** 最多查几个题材频道：两个足够，越多越慢、也越容易单极化。 */
    const val MAX_CHANNELS = 2

    fun topTags(profile: SwipeTasteProfile, limit: Int = 3): List<String> =
        SwipeTaste.topTags(profile, limit)

    /**
     * 题材标签 → 分类频道。先精确同名，再退一步做包含匹配
     * （「都市」↔「都市爱情」），保持标签热度顺序。
     */
    fun matchCategories(
        tags: List<String>,
        categories: List<HomeCategory>,
        limit: Int = MAX_CHANNELS,
    ): List<HomeCategory> {
        if (tags.isEmpty() || categories.isEmpty() || limit <= 0) return emptyList()
        val genres = categories.filter { it.filters.keys.any { key -> key == "genre" } }
        if (genres.isEmpty()) return emptyList()
        val picked = LinkedHashMap<String, Int>()
        tags.forEach { tag ->
            genres.forEach { cat ->
                val label = cat.label.trim()
                val score = when {
                    label.isEmpty() -> 0
                    label == tag -> 3
                    label.contains(tag) || tag.contains(label) -> 2
                    else -> 0
                }
                if (score > 0) picked[cat.id] = maxOf(picked[cat.id] ?: 0, score)
            }
        }
        return picked.entries
            .sortedByDescending { it.value }
            .mapNotNull { entry -> genres.firstOrNull { it.id == entry.key } }
            .take(limit)
    }

    /**
     * 按口味捞同题材新剧。[cache] 先给上次的题材频道映射，没有再请求一次
     * 分类落地页并写回，避免每次进刷剧都多打一个接口。
     */
    suspend fun gather(
        repo: ContentRepository,
        profile: SwipeTasteProfile,
        cache: SwipeInterestCache,
        limit: Int = MAX_CHANNELS,
    ): List<SwipeCard> {
        val tags = topTags(profile, limit)
        if (tags.isEmpty()) return emptyList()
        var categories = cache.read()
        if (categories.isEmpty()) {
            categories = runCatching { repo.homeCategories() }.getOrDefault(emptyList())
            if (categories.isNotEmpty()) cache.write(categories)
        }
        val channels = matchCategories(tags, categories, limit)
        if (channels.isEmpty()) return emptyList()
        val pages = coroutineScope {
            channels.map { cat ->
                async {
                    runCatching {
                        repo.category(filters = cat.filters, withSelector = false)
                    }.getOrNull()
                }
            }.awaitAll()
        }
        return pages.filterNotNull()
            .flatMap { page: CatalogPage -> SwipeFeed.fromSeries(page.items) }
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .let { cards -> SwipeTaste.rank(cards, profile) }
            .filter { SwipeTags.genres(it.tags).any(tags::contains) || it.tags.isEmpty() }
    }

    /** 测试用：直接给一组剧，按题材相似度挑出来。 */
    fun similarTo(tags: List<String>, items: List<Series>): List<Series> {
        if (tags.isEmpty()) return emptyList()
        return items.filter { series -> SwipeTags.genres(series.tags).any(tags::contains) }
    }
}
