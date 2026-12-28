package com.duanjuwu.watch.ui

/**
 * 小圆屏首页的紧凑排版策略。
 *
 * 圆屏首页的顶部品牌栏、常驻搜索框、首页导航和底栏在 192~256dp 高度设备上会把
 * LinearLayout 的列表区域挤成 0 高，表现为「下面内容点不到、无法滑动」。
 * 紧凑模式隐藏重复的品牌栏和常驻搜索框，把搜索入口收进首页导航，并压缩各栏高度，
 * 让 RecyclerView 始终保有可点击、可滚动的可视区域。
 */
internal object RoundHomeLayoutPolicy {
    /** 圆屏设备可进入紧凑首页的最大屏幕高度（dp）。 */
    const val COMPACT_MAX_HEIGHT_DP = 320

    fun isCompactRound(round: Boolean, heightDp: Int): Boolean =
        round && heightDp in 1..COMPACT_MAX_HEIGHT_DP

    fun showBrandRow(compactRound: Boolean): Boolean = !compactRound

    fun showSearchRow(compactRound: Boolean, nav: HomeNav): Boolean =
        if (compactRound) nav == HomeNav.SEARCH else HomeNavPolicy.showSearchRow(nav)

    /** 小圆屏把搜索作为首页顶栏第四个入口，避免常驻搜索框占用纵向空间。 */
    fun showTopSearchTab(compactRound: Boolean): Boolean = compactRound

    fun showCategoryChips(compactRound: Boolean, nav: HomeNav): Boolean = when {
        compactRound -> nav == HomeNav.RANK || nav == HomeNav.CATEGORY
        else -> HomeNavPolicy.showSubChips(nav) || nav == HomeNav.SEARCH
    }
}
