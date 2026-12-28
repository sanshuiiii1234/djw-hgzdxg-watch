package com.duanjuwu.watch.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundHomeLayoutPolicyTest {
    @Test
    fun compactOnlyOnSmallRoundScreens() {
        assertTrue(RoundHomeLayoutPolicy.isCompactRound(round = true, heightDp = 192))
        assertTrue(RoundHomeLayoutPolicy.isCompactRound(round = true, heightDp = 233))
        assertTrue(RoundHomeLayoutPolicy.isCompactRound(round = true, heightDp = 320))
        assertFalse(RoundHomeLayoutPolicy.isCompactRound(round = true, heightDp = 321))
        assertFalse(RoundHomeLayoutPolicy.isCompactRound(round = false, heightDp = 192))
        assertFalse(RoundHomeLayoutPolicy.isCompactRound(round = true, heightDp = 0))
    }

    @Test
    fun compactModeKeepsSearchEntryWithoutPersistentBrandAndSearchRows() {
        assertFalse(RoundHomeLayoutPolicy.showBrandRow(compactRound = true))
        assertTrue(RoundHomeLayoutPolicy.showTopSearchTab(compactRound = true))
        assertFalse(RoundHomeLayoutPolicy.showSearchRow(true, HomeNav.RECOMMEND))
        assertFalse(RoundHomeLayoutPolicy.showSearchRow(true, HomeNav.RANK))
        assertFalse(RoundHomeLayoutPolicy.showSearchRow(true, HomeNav.CATEGORY))
        assertTrue(RoundHomeLayoutPolicy.showSearchRow(true, HomeNav.SEARCH))
    }

    @Test
    fun regularRoundScreenKeepsExistingRowsAndHidesDuplicateSearchTab() {
        assertTrue(RoundHomeLayoutPolicy.showBrandRow(compactRound = false))
        assertFalse(RoundHomeLayoutPolicy.showTopSearchTab(compactRound = false))
        HomeNav.entries.forEach { nav ->
            assertTrue(RoundHomeLayoutPolicy.showSearchRow(false, nav))
        }
    }

    @Test
    fun compactModeShowsOnlyRankAndCategoryChips() {
        assertFalse(RoundHomeLayoutPolicy.showCategoryChips(true, HomeNav.RECOMMEND))
        assertTrue(RoundHomeLayoutPolicy.showCategoryChips(true, HomeNav.RANK))
        assertTrue(RoundHomeLayoutPolicy.showCategoryChips(true, HomeNav.CATEGORY))
        assertFalse(RoundHomeLayoutPolicy.showCategoryChips(true, HomeNav.SEARCH))
        assertTrue(RoundHomeLayoutPolicy.showCategoryChips(false, HomeNav.SEARCH))
    }
}
