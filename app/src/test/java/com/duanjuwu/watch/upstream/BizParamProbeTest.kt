// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BizParamProbeTest {
    private fun diag(quality: Int, codec: String, accepted: Boolean, gear: String = ""): LadderEntryDiag =
        LadderEntryDiag(
            index = 0,
            listKey = "",
            codecType = "-",
            gearDesKey = gear,
            videoMetaCodec = codec,
            videoMetaSummary = "",
            width = null,
            height = null,
            quality = quality,
            normalizedCodec = codec,
            isAvc = codec == "avc1",
            isHevc = codec == "hvc1",
            hasUrl = true,
            accepted = accepted,
            filterReason = if (accepted) "" else "unsupported_bytevc2",
        )

    @Test
    fun variantsCoverRealOfficialValues() {
        val list = BizParamProbe.variants()
        assertTrue(list.size >= 6)
        assertTrue(list.any { it.deviceLevel == 2 && it.videoPlatform == 1024 && !it.useOsPlayer })
        assertTrue(list.any { it.useOsPlayer })
        assertTrue(list.any { it.videoPlatform == 3 })
    }

    @Test
    fun summarizeCountsNonBvc2LowClear() {
        val allBvc2 = listOf(
            diag(360, "bytevc2", false, "0:MP4|1:encrypt|2:bytevc2"),
            diag(480, "bytevc2", false, "0:MP4|1:encrypt|2:bytevc2"),
            diag(1080, "bytevc1", true, "0:MP4|1:encrypt|2:h265_hvc1"),
        )
        val s1 = BizParamProbe.summarize(allBvc2)
        assertTrue(s1, s1.startsWith("rungs=3 low=2 lowNonBvc2=0"))
        assertFalse(s1.contains("https://"))

        val hasHevcLow = listOf(
            diag(360, "bytevc1", true, "0:MP4|1:encrypt|2:h265_hvc1"),
            diag(480, "bytevc1", true, "0:MP4|1:encrypt|2:h265_hvc1"),
            diag(1080, "bytevc1", true, "0:MP4|1:encrypt|2:h265_hvc1"),
        )
        val s2 = BizParamProbe.summarize(hasHevcLow)
        assertTrue(s2, s2.startsWith("rungs=3 low=2 lowNonBvc2=2"))
    }

    @Test
    fun summarizeEmptyIsSafe() {
        assertEquals("rungs=0 lowClear=0", BizParamProbe.summarize(emptyList()))
    }
}
