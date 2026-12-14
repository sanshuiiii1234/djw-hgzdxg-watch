// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.CatalogPage
import com.duanjuwu.watch.data.model.Series

/**
 * 刷剧流的分页装载器。
 *
 * 之前刷剧只拉推荐第 1 页（十来部），刷到头就循环，用户体感是「只有几部剧」。
 * 这里按服务端的 offset/sessionId 续页，一次攒够一屏可刷的量；
 * 播放器滑到尾部前再增量补页，理论上是无限流。
 *
 * 纯逻辑通过 [fetch] 注入，便于单测；对 [ContentRepository] 的调用集中在 [load]/[next]。
 */
object SwipeFeedLoader {

    /** 首屏目标条数：够刷一阵，又不至于一次请求太多页。 */
    const val DEFAULT_WANT = 30

    /** 秒进时第一页要多少条：一页通常 10–20 部，够先看起来了。 */
    const val FIRST_WANT = 15

    /** 第一页少于这个数才补热榜兜底。 */
    const val FIRST_MIN = 4

    /** 单次装载最多翻几页：服务端异常时也要有上限，避免无限请求。 */
    const val MAX_PAGES = 6

    /**
     * 一次装载的结果。[page]/[offset]/[sessionId] 是「下一次从哪继续」，
     * 与 [hasMore] 一起带回播放器，滑动时才能续上。
     */
    data class Batch(
        val cards: List<SwipeCard> = emptyList(),
        val hasMore: Boolean = false,
        val page: Int = 1,
        val offset: Int = 0,
        val sessionId: String = "",
    )

    suspend fun load(
        repo: ContentRepository,
        tab: SwipeFeedTab,
        want: Int = DEFAULT_WANT,
        personalized: Boolean = true,
    ): Batch = load(want = want) { page, offset, session ->
        fetchPage(repo, tab, page, offset, session, personalized)
    }

    /**
     * 秒进用：只请求第一页就返回，绝不为「攒够 30 部」在入口干等好几轮。
     * 剩下的深度交给播放器在后台续页（[next]）。
     *
     * 推荐第一页太少（服务端偶尔只给几条）时，补一页热榜兜底，
     * 保证点进刷剧立刻有得刷，而不是空白。
     */
    suspend fun firstPage(
        repo: ContentRepository,
        tab: SwipeFeedTab = SwipeFeedTab.RECOMMEND,
        want: Int = FIRST_WANT,
        min: Int = FIRST_MIN,
        personalized: Boolean = true,
    ): Batch = firstPage(tab = tab, want = want, min = min) { t, page, offset, session ->
        fetchPage(repo, t, page, offset, session, personalized)
    }

    suspend fun firstPage(
        want: Int = FIRST_WANT,
        min: Int = FIRST_MIN,
        fetch: suspend (SwipeFeedTab, Int, Int, String) -> CatalogPage,
    ): Batch = firstPage(tab = SwipeFeedTab.RECOMMEND, want = want, min = min, fetch = fetch)

    suspend fun firstPage(
        tab: SwipeFeedTab,
        want: Int = FIRST_WANT,
        min: Int = FIRST_MIN,
        fetch: suspend (SwipeFeedTab, Int, Int, String) -> CatalogPage,
    ): Batch {
        val primary = load(want = want, maxPages = 1) { page, offset, session ->
            fetch(tab, page, offset, session)
        }
        // 只有推荐流才拿热榜兜底；切到热榜/漫剧频道时不能串内容
        if (tab != SwipeFeedTab.RECOMMEND || primary.cards.size >= min) return primary
        val hot = runCatching {
            fetch(SwipeFeedTab.HOT, 1, 0, "")
        }.getOrNull()?.let { SwipeFeed.fromSeries(it.items) }.orEmpty()
        if (hot.isEmpty()) return primary
        return primary.copy(cards = append(primary.cards, hot))
    }

    /**
     * 续一页（播放器滑到尾部前调用）。
     * [page] 传上一次结果里的 page + 1。
     */
    /**
     * 首屏混合流：推荐为主；若推荐流本身没多少部（服务端只给第一页 / 已到头），
     * 再并热榜、漫剧补齐，避免「刷来刷去只有几部」。
     * 混流后不再续页（游标只对推荐流有效），宁可少补一页也不串数据。
     */
    suspend fun loadMixed(
        repo: ContentRepository,
        want: Int = DEFAULT_WANT,
        personalized: Boolean = true,
    ): Batch = loadMixed(want) { tab, page, offset, session ->
        fetchPage(repo, tab, page, offset, session, personalized)
    }

    suspend fun loadMixed(
        want: Int = DEFAULT_WANT,
        fetch: suspend (SwipeFeedTab, Int, Int, String) -> CatalogPage,
    ): Batch {
        val primary = load(want) { page, offset, session ->
            fetch(SwipeFeedTab.RECOMMEND, page, offset, session)
        }
        if (primary.cards.size >= want * 2 / 3) return primary
        var cards = primary.cards
        listOf(SwipeFeedTab.HOT, SwipeFeedTab.COMIC).forEach { tab ->
            if (cards.size < want) {
                val extra = load(want / 2) { page, offset, session ->
                    fetch(tab, page, offset, session)
                }
                cards = append(cards, extra.cards)
            }
        }
        return primary.copy(cards = cards, hasMore = false)
    }

    suspend fun next(
        repo: ContentRepository,
        tab: SwipeFeedTab,
        page: Int,
        offset: Int,
        sessionId: String,
        personalized: Boolean = true,
    ): Batch = next(page = page, offset = offset, sessionId = sessionId) { p, o, s ->
        fetchPage(repo, tab, p, o, s, personalized)
    }

    suspend fun fetchPage(
        repo: ContentRepository,
        tab: SwipeFeedTab,
        page: Int,
        offset: Int,
        sessionId: String,
        personalized: Boolean = true,
    ): CatalogPage = when (tab) {
        SwipeFeedTab.RECOMMEND -> repo.recommend(
            page = page,
            offset = offset,
            sessionId = sessionId,
            personalized = personalized,
        )
        SwipeFeedTab.HOT -> repo.rank(
            rankKey = "hot-drama",
            page = page,
            offset = offset,
            sessionId = sessionId,
        )
        SwipeFeedTab.COMIC -> repo.rank(
            rankKey = "hot-comic-drama",
            page = page,
            offset = offset,
            sessionId = sessionId,
        )
    }

    /**
     * 连续翻页直到攒够 [want] 条或没有更多。
     *
     * 去重按 id 保序；若服务端 `hasMore=true` 但 `nextOffset` 没前进，
     * 视为游标失效直接停（否则会在同一页上死循环）。
     */
    suspend fun load(
        want: Int,
        maxPages: Int = MAX_PAGES,
        fetch: suspend (page: Int, offset: Int, sessionId: String) -> CatalogPage,
    ): Batch {
        val collected = LinkedHashMap<String, SwipeCard>()
        var page = 1
        var offset = 0
        var session = ""
        var hasMore = false
        var pages = 0
        while (pages < maxPages && collected.size < want) {
            val result = runCatching { fetch(page, offset, session) }.getOrNull()
                ?: break
            val before = collected.size
            val fresh = SwipeFeed.fromSeries(result.items)
            fresh.forEach { card -> collected.putIfAbsent(card.id, card) }
            pages++
            val advanced = result.nextOffset > offset || result.page > page
            offset = if (result.nextOffset > offset) result.nextOffset else offset
            if (result.sessionId.isNotBlank()) session = result.sessionId
            hasMore = result.hasMore && advanced
            page++
            if (!result.hasMore || !advanced) break
            // 本页一条新的都没有，说明只是重复内容：继续翻没意义，也别让上层反复补页
            if (collected.size == before) {
                hasMore = false
                break
            }
        }
        return Batch(
            cards = collected.values.toList(),
            hasMore = hasMore,
            page = page,
            offset = offset,
            sessionId = session,
        )
    }

    /**
     * 只翻一页。返回的 [Batch.page] 已指向下一页，[Batch.hasMore] 仍带游标前进校验。
     */
    suspend fun next(
        page: Int,
        offset: Int,
        sessionId: String,
        fetch: suspend (page: Int, offset: Int, sessionId: String) -> CatalogPage,
    ): Batch {
        val result = runCatching { fetch(page, offset, sessionId) }.getOrNull()
            ?: return Batch(hasMore = false, page = page, offset = offset, sessionId = sessionId)
        val cards = SwipeFeed.fromSeries(result.items)
        val advanced = result.nextOffset > offset || result.page > page
        val nextOffset = if (result.nextOffset > offset) result.nextOffset else offset
        return Batch(
            cards = cards,
            hasMore = result.hasMore && advanced,
            page = page + 1,
            offset = nextOffset,
            sessionId = result.sessionId.ifBlank { sessionId },
        )
    }

    /** 把新一页并进旧列表：按 id 去重保序，卡片与 id 始终同序。 */
    fun append(existing: List<SwipeCard>, fresh: List<SwipeCard>): List<SwipeCard> {
        if (fresh.isEmpty()) return existing
        val seen = existing.mapTo(HashSet(existing.size)) { it.id }
        return existing + fresh.filter { it.id.isNotBlank() && seen.add(it.id) }
    }

    /** 兜底：Series -> 卡片（给测试与外部调用用）。 */
    fun cards(items: List<Series>): List<SwipeCard> = SwipeFeed.fromSeries(items)
}
