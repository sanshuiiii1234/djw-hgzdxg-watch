package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryLayoutStyleTest {
    @Test
    fun parsesStoredStyleNamesAndIgnoresCase() {
        assertEquals(LibraryLayoutStyle.LIST, LibraryLayoutStyle.parse("list"))
        assertEquals(LibraryLayoutStyle.GRID, LibraryLayoutStyle.parse(" GRID "))
        assertEquals(LibraryLayoutStyle.WATERFALL, LibraryLayoutStyle.parse("Waterfall"))
    }

    @Test
    fun unknownOrBlankStyleFallsBackToNull() {
        assertNull(LibraryLayoutStyle.parse(null))
        assertNull(LibraryLayoutStyle.parse(""))
        assertNull(LibraryLayoutStyle.parse("junk"))
    }

    @Test
    fun storageValuesAreStable() {
        assertEquals("list", LibraryLayoutStyle.LIST.storageValue)
        assertEquals("grid", LibraryLayoutStyle.GRID.storageValue)
        assertEquals("waterfall", LibraryLayoutStyle.WATERFALL.storageValue)
    }
}
