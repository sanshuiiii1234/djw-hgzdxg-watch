package com.duanjuwu.watch.ui

import com.duanjuwu.watch.data.model.HomeCategory
import com.duanjuwu.watch.data.model.Series
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeNavPolicyTest {
    private val all = listOf(
        HomeCategory.recommend(),
    ) + HomeCategory.ranks() + listOf(
        HomeCategory(id = "genre:都市", label = "都市", filters = mapOf("theme" to "都市")),
        HomeCategory(id = "genre:古装", label = "古装", filters = mapOf("theme" to "古装")),
    )

    @Test
    fun searchRowAlwaysVisible() {
        // 短剧屋定制：搜索框在推荐/榜单/分类/搜索下均常驻
        assertTrue(HomeNavPolicy.showSearchRow(HomeNav.RECOMMEND))
        assertTrue(HomeNavPolicy.showSearchRow(HomeNav.RANK))
        assertTrue(HomeNavPolicy.showSearchRow(HomeNav.CATEGORY))
        assertTrue(HomeNavPolicy.showSearchRow(HomeNav.SEARCH))
    }

    @Test
    fun subChipsOnlyOnRankOrCategory() {
        assertFalse(HomeNavPolicy.showSubChips(HomeNav.RECOMMEND))
        assertTrue(HomeNavPolicy.showSubChips(HomeNav.RANK))
        assertTrue(HomeNavPolicy.showSubChips(HomeNav.CATEGORY))
        assertFalse(HomeNavPolicy.showSubChips(HomeNav.SEARCH))
    }

    @Test
    fun chipsSplitRanksAndGenres() {
        assertEquals(4, HomeNavPolicy.rankCategories(all).size)
        assertEquals(2, HomeNavPolicy.genreCategories(all).size)
        assertEquals(0, HomeNavPolicy.chipsFor(HomeNav.RECOMMEND, all).size)
    }

    @Test
    fun resolveSelectedCategoryKeepsRankWhenStillValid() {
        val id = "rank:hot-comic-drama"
        assertEquals(
            id,
            HomeNavPolicy.resolveSelectedCategoryId(HomeNav.RANK, id, all),
        )
        assertEquals(
            HomeCategory.ID_RECOMMEND,
            HomeNavPolicy.resolveSelectedCategoryId(HomeNav.RECOMMEND, id, all),
        )
        assertEquals(
            "genre:都市",
            HomeNavPolicy.resolveSelectedCategoryId(HomeNav.CATEGORY, id, all),
        )
    }

    @Test
    fun bannerTakesLeadingItemsForCarousel() {
        val items = listOf(
            Series(id = "1", title = "A"),
            Series(id = "2", title = "B"),
            Series(id = "3", title = "C"),
            Series(id = "4", title = "D"),
        )
        assertEquals(listOf("1", "2", "3"), HomeNavPolicy.bannerSeriesList(items).map { it.id })
        assertEquals(listOf("4"), HomeNavPolicy.listSeriesAfterBanner(items).map { it.id })
        assertEquals(listOf("1"), HomeNavPolicy.bannerSeriesList(listOf(items.first())).map { it.id })
        assertTrue(HomeNavPolicy.listSeriesAfterBanner(listOf(items.first())).isEmpty())
    }

    @Test
    fun recommendListKeepsAllItemsAlongsideBanner() {
        val items = listOf(
            Series(id = "1", title = "A"),
            Series(id = "2", title = "B"),
            Series(id = "3", title = "C"),
        )
        // 首屏条数少时也不能扣空「为你推荐」
        assertEquals(listOf("1", "2", "3"), HomeNavPolicy.recommendListSeries(items).map { it.id })
        assertTrue(HomeNavPolicy.listSeriesAfterBanner(items).isEmpty())
    }

    @Test
    fun categoryRestoreWaitsUntilGenresLoaded() {
        // 冷启动题材未就绪：分类页不能按 recommend 恢复推荐快照
        assertFalse(HomeNavPolicy.canRestoreSnapshot(HomeNav.CATEGORY, categoriesReady = false))
        assertTrue(HomeNavPolicy.canRestoreSnapshot(HomeNav.CATEGORY, categoriesReady = true))
        // 推荐/榜单不受影响
        assertTrue(HomeNavPolicy.canRestoreSnapshot(HomeNav.RECOMMEND, categoriesReady = false))
        assertTrue(HomeNavPolicy.canRestoreSnapshot(HomeNav.RANK, categoriesReady = false))
    }

    @Test
    fun failedCategoryRefreshKeepsPreviousGenresAndStaysReady() {
        val fallbackOnly = listOf(HomeCategory.recommend()) + HomeCategory.ranks()
        assertFalse(HomeNavPolicy.categoriesReady(fallbackOnly))
        assertTrue(HomeNavPolicy.categoriesReady(all))

        // 首次失败：接受兜底，仍标记未就绪，下次进入分类页会重试
        val first = HomeNavPolicy.mergeCategories(emptyList(), fallbackOnly)
        assertEquals(fallbackOnly, first)
        assertFalse(HomeNavPolicy.categoriesReady(first))

        // 已成功过：刷新失败（只有兜底）不能把题材芯片清空
        val kept = HomeNavPolicy.mergeCategories(all, fallbackOnly)
        assertEquals(all, kept)
        assertTrue(HomeNavPolicy.categoriesReady(kept))

        // 刷新成功：用新题材列表
        val refreshed = HomeNavPolicy.mergeCategories(fallbackOnly, all)
        assertEquals(all, refreshed)
    }
}
