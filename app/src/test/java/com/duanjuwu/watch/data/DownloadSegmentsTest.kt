package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分段并行下载的规划与 Content-Range 校验规则（纯 JVM）。 */
class DownloadSegmentsTest {

    @Test
    fun plan_coversWholeFile_withoutGapsOrOverlap() {
        val total = 18_510_961L
        val segs = DownloadSegments.plan(total)!!
        assertEquals(DownloadSegments.MAX_SEGMENTS, segs.size)
        assertEquals(0L, segs.first().start)
        assertEquals(total - 1L, segs.last().endInclusive)
        for (i in 1 until segs.size) {
            assertEquals(segs[i - 1].endInclusive + 1L, segs[i].start)
            assertTrue(segs[i].start <= segs[i].endInclusive)
        }
        assertEquals(total, segs.sumOf { it.length })
    }

    @Test
    fun plan_smallOrUnknownFilesDoNotSegment() {
        assertNull(DownloadSegments.plan(0L))
        assertNull(DownloadSegments.plan(-1L))
        assertNull(DownloadSegments.plan(512L * 1024L))
        assertNull(DownloadSegments.plan(DownloadSegments.MIN_TOTAL_BYTES - 1L))
    }

    @Test
    fun plan_capsSegmentCountBySize() {
        // 3MB 只够切 3 段（每段 ≥1MB）
        val segs = DownloadSegments.plan(3L * 1024L * 1024L)!!
        assertEquals(3, segs.size)
        assertTrue(segs.all { it.length >= DownloadSegments.MIN_SEGMENT_BYTES })
    }

    @Test
    fun contentRange_acceptsExactSegment() {
        assertTrue(
            DownloadSegments.contentRangeMatches(
                "bytes 0-4627740/18510961",
                0L,
                4627740L,
                18510961L,
            ),
        )
    }

    @Test
    fun contentRange_rejectsMismatch() {
        assertFalse(DownloadSegments.contentRangeMatches(null, 0, 10, 100))
        assertFalse(DownloadSegments.contentRangeMatches("bytes 0-10/*", 0, 10, 100))
        assertFalse(DownloadSegments.contentRangeMatches("bytes 0-9/100", 0, 10, 100))
        assertFalse(DownloadSegments.contentRangeMatches("bytes 0-10/101", 0, 10, 100))
        assertFalse(DownloadSegments.contentRangeMatches("bytes 5-15/100", 0, 10, 100))
    }
}
