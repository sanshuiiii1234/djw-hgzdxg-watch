package com.duanjuwu.watch.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchDecodePolicyTest {
    @Test
    fun watchLikeByModelOrSize() {
        assertTrue(
            WatchDecodePolicy.isWatchLike(
                model = "SmartWatch X",
                brand = "oem",
                manufacturer = "oem",
                product = "watch",
                widthPixels = 0,
                heightPixels = 0,
            ),
        )
        assertTrue(
            WatchDecodePolicy.isWatchLike(
                model = "CD12",
                brand = "oem",
                manufacturer = "oem",
                product = "phone",
                widthPixels = 480,
                heightPixels = 480,
            ),
        )
        assertTrue(
            WatchDecodePolicy.isWatchLike(
                model = "CD12 Max",
                brand = "oem",
                manufacturer = "oem",
                product = "phone",
                widthPixels = 0,
                heightPixels = 0,
            ),
        )
        assertFalse(
            WatchDecodePolicy.isWatchLike(
                model = "Pixel 8",
                brand = "google",
                manufacturer = "Google",
                product = "shiba",
                widthPixels = 1080,
                heightPixels = 2400,
            ),
        )
    }

    @Test
    fun fragileSocIncludesLegacyUnisocAndCd12() {
        // W527 是展锐 12nm 穿戴平台：不进 fragile（即便 manufacturer/brand/hardware 仍含展锐关键字）
        assertFalse(
            WatchDecodePolicy.isFragileSoc(
                manufacturer = "Unisoc",
                brand = "sprd",
                hardware = "ums512",
                board = "ums512_1h10",
                model = "W527",
            ),
        )
        // 老展锐穿戴 W377E / 8541E 仍 fragile
        assertTrue(
            WatchDecodePolicy.isFragileSoc(
                manufacturer = "Unisoc",
                brand = "sprd",
                hardware = "ums512",
                board = "ums512_1h10",
                model = "W377E",
            ),
        )
        assertTrue(
            WatchDecodePolicy.isFragileSoc(
                manufacturer = "oem",
                brand = "oem",
                hardware = "qcom",
                board = "board",
                model = "CD12 Max",
            ),
        )
        // 真机 paste kzty6：sprd / uws6152
        assertTrue(
            WatchDecodePolicy.isFragileSoc(
                manufacturer = "sprd",
                brand = "BiDeZhi",
                hardware = "uws6152_1h10_go",
                board = "uws6152_1h10_go",
                model = "CD_Watch_A",
            ),
        )
        assertFalse(
            WatchDecodePolicy.isFragileSoc(
                manufacturer = "Google",
                brand = "google",
                hardware = "tensor",
                board = "shiba",
                model = "Pixel 8",
            ),
        )
    }

    @Test
    fun playbackTierSplitsSoftMidFragile() {
        // W527：真机硬解不可靠但 CPU 足够 → SOFT（默认软解、不激进丢帧）
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.SOFT,
            WatchDecodePolicy.playbackTier(
                manufacturer = "Unisoc",
                brand = "sprd",
                hardware = "ums512",
                board = "ums512_1h10",
                model = "W527",
            ),
        )
        // 型号不叫 W527 的机型：SOC_MODEL 命中也要归 SOFT
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.SOFT,
            WatchDecodePolicy.playbackTier(
                manufacturer = "Unisoc",
                brand = "sprd",
                hardware = "future_hw_v1",
                board = "future_board",
                model = "R5",
                socModel = "W527",
            ),
        )
        // CD56 Max（实测机型，Build 字段不含 w527）靠型号归 SOFT
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.SOFT,
            WatchDecodePolicy.playbackTier(
                manufacturer = "sprd",
                brand = "sprd",
                hardware = "unknown_hw_v1",
                board = "unknown_board",
                model = "CD56 Max",
            ),
        )
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.SOFT,
            WatchDecodePolicy.playbackTier(
                manufacturer = "sprd",
                brand = "sprd",
                hardware = "unknown_hw_v1",
                board = "unknown_board",
                model = "CD55Max",
            ),
        )
        // 精确硬件指纹命中（ums512 / uws6152）→ FRAGILE
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.FRAGILE,
            WatchDecodePolicy.playbackTier(
                manufacturer = "Unisoc",
                brand = "sprd",
                hardware = "ums512",
                board = "ums512_1h10",
                model = "CD12 Max",
            ),
        )
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.FRAGILE,
            WatchDecodePolicy.playbackTier(
                manufacturer = "sprd",
                brand = "BiDeZhi",
                hardware = "uws6152_1h10_go",
                board = "uws6152_1h10_go",
                model = "CD_Watch_A",
            ),
        )
        // 只带展锐品牌/厂商词、硬件指纹未收录的新平台 → MID，不再因品牌一票归 fragile
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.MID,
            WatchDecodePolicy.playbackTier(
                manufacturer = "Unisoc",
                brand = "sprd",
                hardware = "future_hw_v1",
                board = "future_board",
                model = "Future Watch",
            ),
        )
        org.junit.Assert.assertEquals(
            WatchDecodePolicy.PlaybackTier.MID,
            WatchDecodePolicy.playbackTier(
                manufacturer = "Google",
                brand = "google",
                hardware = "ranchu",
                board = "goldfish",
                model = "sdk_gphone64_arm64",
            ),
        )
    }

    @Test
    fun watchFormFactorNoLongerForcesSoftwareDecode() {
        // 手表形态不再一票软解：仅 SOFT / FRAGILE / 低内存 MID 才默认软解
        assertFalse(
            WatchDecodePolicy.shouldPreferSoftwareDecode(
                WatchDecodePolicy.PlaybackTier.HIGH,
                memClassMb = 192,
            ),
        )
        assertTrue(
            WatchDecodePolicy.shouldPreferSoftwareDecode(
                WatchDecodePolicy.PlaybackTier.SOFT,
                memClassMb = 512,
            ),
        )
        assertTrue(
            WatchDecodePolicy.shouldPreferSoftwareDecode(
                WatchDecodePolicy.PlaybackTier.FRAGILE,
                memClassMb = 512,
            ),
        )
        assertFalse(
            WatchDecodePolicy.shouldPreferSoftwareDecode(
                WatchDecodePolicy.PlaybackTier.MID,
                memClassMb = 256,
            ),
        )
        assertTrue(
            WatchDecodePolicy.shouldPreferSoftwareDecode(
                WatchDecodePolicy.PlaybackTier.MID,
                memClassMb = 192,
            ),
        )
        assertFalse(
            WatchDecodePolicy.shouldPreferSoftwareDecode(
                WatchDecodePolicy.PlaybackTier.MID,
                memClassMb = 0,
            ),
        )
    }

    @Test
    fun lightSoftLoadOnlyForFragileOrLowMemMid() {
        assertFalse(
            WatchDecodePolicy.preferLightIjkSoftLoad(
                WatchDecodePolicy.PlaybackTier.HIGH,
                softDecode = true,
                memClassMb = 192,
            ),
        )
        // SOFT（W527 / CD56 Max）软解也不开 skip_frame=8 激进丢帧
        assertFalse(
            WatchDecodePolicy.preferLightIjkSoftLoad(
                WatchDecodePolicy.PlaybackTier.SOFT,
                softDecode = true,
                memClassMb = 192,
            ),
        )
        assertFalse(
            WatchDecodePolicy.preferLightIjkSoftLoad(
                WatchDecodePolicy.PlaybackTier.MID,
                softDecode = true,
                memClassMb = 512,
            ),
        )
        assertTrue(
            WatchDecodePolicy.preferLightIjkSoftLoad(
                WatchDecodePolicy.PlaybackTier.MID,
                softDecode = true,
                memClassMb = 192,
            ),
        )
        assertTrue(
            WatchDecodePolicy.preferLightIjkSoftLoad(
                WatchDecodePolicy.PlaybackTier.FRAGILE,
                softDecode = true,
                memClassMb = 512,
            ),
        )
        assertFalse(
            WatchDecodePolicy.preferLightIjkSoftLoad(
                WatchDecodePolicy.PlaybackTier.FRAGILE,
                softDecode = false,
                memClassMb = 512,
            ),
        )
    }

    @Test
    fun firstFrameTimeoutByTierAndWatchForm() {
        org.junit.Assert.assertEquals(
            3_500L,
            WatchDecodePolicy.firstFrameTimeoutMs(WatchDecodePolicy.PlaybackTier.FRAGILE, watchLike = true),
        )
        org.junit.Assert.assertEquals(
            4_000L,
            WatchDecodePolicy.firstFrameTimeoutMs(WatchDecodePolicy.PlaybackTier.SOFT, watchLike = true),
        )
        org.junit.Assert.assertEquals(
            5_000L,
            WatchDecodePolicy.firstFrameTimeoutMs(WatchDecodePolicy.PlaybackTier.HIGH, watchLike = true),
        )
        org.junit.Assert.assertEquals(
            4_000L,
            WatchDecodePolicy.firstFrameTimeoutMs(WatchDecodePolicy.PlaybackTier.MID, watchLike = true),
        )
        org.junit.Assert.assertEquals(
            5_000L,
            WatchDecodePolicy.firstFrameTimeoutMs(WatchDecodePolicy.PlaybackTier.MID, watchLike = false),
        )
    }

    @Test
    fun hardwareDecodeFailureRetriesSoftBeforeQualityDrop() {
        assertTrue(
            WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = "decode_error",
                softDecode = false,
                recoveryStage = 0,
            ),
        )
        assertTrue(
            WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = "first_frame_timeout",
                softDecode = false,
                recoveryStage = 0,
            ),
        )
        assertTrue(
            WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = "null_video_decoder",
                softDecode = false,
                recoveryStage = 0,
            ),
        )
        // 已在软解 / 已回过一次软解 → 不再拦截，交回阶梯切流
        assertFalse(
            WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = "decode_error",
                softDecode = true,
                recoveryStage = 0,
            ),
        )
        assertFalse(
            WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = "decode_error",
                softDecode = false,
                recoveryStage = 1,
            ),
        )
        // 网络类失败不切软解
        assertFalse(
            WatchDecodePolicy.shouldRetryDecodeBeforeFailover(
                reason = "http_or_io_error",
                softDecode = false,
                recoveryStage = 0,
            ),
        )
    }

    @Test
    fun effectiveMaxQualityRespectsUserAfterConfirm() {
        // 不再静默钳到 480：知情确认后写入的 720/1080 原样生效
        org.junit.Assert.assertEquals(
            720,
            WatchDecodePolicy.effectiveMaxQuality(720, fragileSoc = true, memClassMb = 192),
        )
        org.junit.Assert.assertEquals(
            1080,
            WatchDecodePolicy.effectiveMaxQuality(1080, fragileSoc = true, memClassMb = 192),
        )
        org.junit.Assert.assertEquals(
            360,
            WatchDecodePolicy.effectiveMaxQuality(360, fragileSoc = true, memClassMb = 192),
        )
        org.junit.Assert.assertEquals(
            720,
            WatchDecodePolicy.effectiveMaxQuality(720, fragileSoc = false, memClassMb = 192),
        )
    }

    @Test
    fun softHevcDoesNotForce360ByDefault() {
        // 短播 / 起播：默认设置 480 时有效上限 480；久卡才会话降到 360
        org.junit.Assert.assertEquals(
            480,
            WatchDecodePolicy.effectiveMaxQuality(
                userMaxQuality = 480,
                fragileSoc = true,
                memClassMb = 192,
            ),
        )
        org.junit.Assert.assertEquals(
            360,
            WatchDecodePolicy.SOFT_LAG_STEP_DOWN_QUALITY,
        )
    }

    @Test
    fun needsAboveCapConfirmOnlyFragileLowMemAbove480() {
        assertTrue(
            WatchDecodePolicy.needsAboveCapConfirm(
                requestedQuality = 1080,
                fragileSoc = true,
                memClassMb = 192,
            ),
        )
        assertTrue(
            WatchDecodePolicy.needsAboveCapConfirm(
                requestedQuality = 720,
                fragileSoc = true,
                memClassMb = 192,
            ),
        )
        assertFalse(
            WatchDecodePolicy.needsAboveCapConfirm(
                requestedQuality = 480,
                fragileSoc = true,
                memClassMb = 192,
            ),
        )
        assertFalse(
            WatchDecodePolicy.needsAboveCapConfirm(
                requestedQuality = 1080,
                fragileSoc = false,
                memClassMb = 192,
            ),
        )
        assertFalse(
            WatchDecodePolicy.needsAboveCapConfirm(
                requestedQuality = 1080,
                fragileSoc = true,
                memClassMb = 256,
            ),
        )
    }

    @Test
    fun playbackMaxQualityEpisodeInformedDoesNotReplaceUserCapSemantics() {
        // 设置仍 480：本集知情 1080 仅临时抬高；无知情则保持 480
        org.junit.Assert.assertEquals(
            480,
            WatchDecodePolicy.playbackMaxQuality(userMaxQuality = 480),
        )
        org.junit.Assert.assertEquals(
            1080,
            WatchDecodePolicy.playbackMaxQuality(
                userMaxQuality = 480,
                episodeInformedMax = 1080,
            ),
        )
        // 切集后清空知情 → 下一集有 ≤480 时回到设置上限
        org.junit.Assert.assertEquals(
            480,
            WatchDecodePolicy.playbackMaxQuality(
                userMaxQuality = 480,
                episodeInformedMax = null,
            ),
        )
        // 卡顿后降档是当前硬上限，之前的知情越级不能撤销这次降档。
        org.junit.Assert.assertEquals(
            360,
            WatchDecodePolicy.playbackMaxQuality(
                userMaxQuality = 480,
                sessionSoftCap = 360,
            ),
        )
        org.junit.Assert.assertEquals(
            360,
            WatchDecodePolicy.playbackMaxQuality(
                userMaxQuality = 480,
                episodeInformedMax = 1080,
                sessionSoftCap = 360,
            ),
        )
        org.junit.Assert.assertEquals(
            480,
            WatchDecodePolicy.playbackMaxQuality(
                userMaxQuality = 480,
                sessionSoftCap = 720,
            ),
        )
    }

    @Test
    fun autoPathNeverAllowsAboveCapEscalation() {
        // 用户上限硬顶：硬解 / 非 fragile / 已确认更高 cap 也不得再静默越级
        org.junit.Assert.assertFalse(
            WatchDecodePolicy.allowAboveCapEscalation(
                softDecode = true,
                fragileSoc = true,
                effectiveMaxQuality = 480,
            ),
        )
        org.junit.Assert.assertFalse(
            WatchDecodePolicy.allowAboveCapEscalation(
                softDecode = false,
                fragileSoc = true,
                effectiveMaxQuality = 480,
            ),
        )
        org.junit.Assert.assertFalse(
            WatchDecodePolicy.allowAboveCapEscalation(
                softDecode = true,
                fragileSoc = false,
                effectiveMaxQuality = 480,
            ),
        )
        org.junit.Assert.assertFalse(
            WatchDecodePolicy.allowAboveCapEscalation(
                softDecode = true,
                fragileSoc = true,
                effectiveMaxQuality = 720,
            ),
        )
        org.junit.Assert.assertFalse(
            WatchDecodePolicy.allowAboveCapEscalation(
                softDecode = false,
                fragileSoc = false,
                effectiveMaxQuality = 1080,
            ),
        )
    }
}
