package com.duanjuwu.watch.upstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFailoverTest {
    private fun r(q: Int, codec: String) =
        Rendition(q, codec, 854, 480, "https://example.test/$q-$codec", null)

    @Test
    fun afterHighAvcFailsPicksLowerAvc() {
        val ladder = listOf(
            r(720, "h264"),
            r(480, "h264"),
            r(360, "h264"),
            r(720, "bytevc1"),
        )
        val first = StreamFailover.pick(ladder, 720, emptySet())
        assertNotNull(first)
        assertEquals(720, first!!.quality)
        assertTrue(first.isAvc)

        val next = StreamFailover.pick(
            ladder,
            720,
            setOf(StreamFailover.key(first)),
        )
        assertNotNull(next)
        assertEquals(480, next!!.quality)
        assertTrue(next.isAvc)
    }

    @Test
    fun picksFirstUnfailedMirrorWithoutChangingRendition() {
        val firstUrl = "https://example.test/mirror-one"
        val secondUrl = "https://example.test/mirror-two"
        val original = r(480, "bytevc1").copy(
            key = byteArrayOf(1, 2, 3),
            backupUrls = listOf(firstUrl, secondUrl),
        )
        val first = requireNotNull(StreamFailover.pickBackup(original, emptySet()))
        assertEquals(original.copy(url = firstUrl, backupUrls = listOf(secondUrl), isCdnBackup = true), first)
        assertEquals(
            original.copy(url = secondUrl, backupUrls = emptyList(), isCdnBackup = true),
            StreamFailover.pickBackup(first, emptySet()),
        )

        val alreadyFailed = setOf(StreamFailover.key(original), StreamFailover.key(first))
        val second = requireNotNull(StreamFailover.pickBackup(original, alreadyFailed))
        assertEquals(original.copy(url = secondUrl, backupUrls = emptyList(), isCdnBackup = true), second)
        assertNull(StreamFailover.pickBackup(original, alreadyFailed + StreamFailover.key(second)))
    }

    @Test
    fun afterAllAvcFailsFallsBackToHevcWhenAllowed() {
        val ladder = listOf(
            r(480, "h264"),
            r(360, "h264"),
            r(480, "bytevc1"),
        )
        val failed = ladder.filter { it.isAvc }.map { StreamFailover.key(it) }.toSet()
        val next = StreamFailover.pick(
            ladder,
            480,
            failed,
            preferAvc = true,
            avcOnly = false,
        )
        assertNotNull(next)
        assertTrue(next!!.isHevc)
        assertTrue(StreamFailover.shouldPreferIjkSoft(next))
    }

    @Test
    fun byteVc2ChecksBothDeclaredAndDecodedDimensions() {
        assertTrue(ByteVc2Support.supportsSize(836, 480))
        assertTrue(ByteVc2Support.supportsSize(720, 1282))
        assertFalse(ByteVc2Support.supportsSize(1080, 1440))
        assertFalse(ByteVc2Support.supportsSize(1441, 480))
        assertFalse(ByteVc2Support.supportsSize(0, 720))
        assertNull(StreamFailover.pick(listOf(r(1080, "bytevc2")), 1080, emptySet()))
    }

    @Test
    fun rechecksCachedByteVc2RungsAfterSettingsChange() {
        val bvc2 = r(480, "bvc2")
        val ladder = listOf(bvc2, r(1080, "bytevc1"))
        try {
            ByteVc2Support.setUserEnabled(false)
            assertNull(StreamFailover.pick(ladder, 480, emptySet(), allowAboveCap = false))
            assertTrue(StreamFailover.pick(ladder, 1080, emptySet())!!.isHevc)
            ByteVc2Support.setUserEnabled(true)
            assertEquals(bvc2, StreamFailover.pick(ladder, 480, emptySet()))
            assertFalse(StreamFailover.shouldPreferIjkSoft(bvc2))
        } finally {
            ByteVc2Support.setUserEnabled(true)
        }
    }

    @Test
    fun blockedBvc2IsSkippedSoHardCarryHevcIsPicked() {
        val ladder = listOf(
            r(480, "bytevc2"),
            r(360, "bytevc2"),
            r(1080, "bytevc1"),
        )
        ByteVc2Support.resetSessionBlockForTest()
        try {
            // 未阻断时：cap 480 内优先落到 bvc2 低清档
            val before = StreamFailover.pick(ladder, 480, emptySet())
            assertNotNull(before)
            assertTrue(CodecLabels.isBvc2(before!!.codec))

            // 本进程 bvc2 解码失败后：跳过所有 bvc2 档，只能落到 1080 bytevc1（硬扛）
            ByteVc2Support.blockForSession()
            val after = StreamFailover.pick(ladder, 1080, emptySet())
            assertNotNull(after)
            assertEquals(1080, after!!.quality)
            assertTrue(after.isHevc)
        } finally {
            ByteVc2Support.resetSessionBlockForTest()
        }
    }

    @Test
    fun avcOnlyNeverReturnsHevcEvenAfterAvcExhausted() {
        val ladder = listOf(r(480, "h264"), r(480, "bytevc1"))
        val failed = setOf(StreamFailover.key(ladder.first()))
        assertNull(
            StreamFailover.pick(
                ladder,
                480,
                failed,
                preferAvc = true,
                avcOnly = true,
            ),
        )
        assertFalse(
            StreamFailover.hasCandidate(
                ladder,
                480,
                failed,
                avcOnly = true,
            ),
        )
    }

    @Test
    fun respectsUserMaxQualityCap() {
        val ladder = listOf(r(1080, "h264"), r(720, "h264"), r(480, "h264"))
        val picked = StreamFailover.pick(ladder, 480, emptySet())
        assertNotNull(picked)
        assertEquals(480, picked!!.quality)
    }

    @Test
    fun softFragileRefusesSilent1080CompatWhenOnlyOverCapRemains() {
        // CD_Watch：低档 bytevc2 已过滤，阶梯仅剩 1080 HEVC
        val ladder = listOf(r(1080, "bytevc1"))
        assertNull(
            StreamFailover.pick(
                ladder,
                maxQuality = 480,
                excludeKeys = emptySet(),
                preferAvc = true,
                avcOnly = false,
                allowAboveCap = false,
            ),
        )
        assertFalse(
            StreamFailover.hasCandidate(
                ladder,
                maxQuality = 480,
                excludeKeys = emptySet(),
                allowAboveCap = false,
            ),
        )
    }

    @Test
    fun describeIsWatchSafeShort() {
        assertEquals("480p · h264", StreamFailover.describe(r(480, "h264")))
    }

    @Test
    fun maxAttemptsIsFinite() {
        assertTrue(StreamFailover.MAX_ATTEMPTS in 2..6)
        assertTrue(StreamFailover.STALL_TIMEOUT_MS >= 8_000L)
    }
}
