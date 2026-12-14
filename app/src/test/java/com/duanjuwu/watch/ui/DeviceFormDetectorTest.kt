package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 设备形态判定：手机不能被短边 dp 误判成手表，否则会锁竖屏、忽略系统栏、
 * 用错边距。纯几何函数便于在 JVM 上覆盖各种设备。
 */
class DeviceFormDetectorTest {
    @Test
    fun ordinaryPhoneIsPhone() {
        assertEquals(
            DeviceForm.PHONE,
            DeviceFormDetector.fromGeometry(1080, 2400, 2.75f, isRound = false, isWear = false),
        )
        assertEquals(
            DeviceForm.PHONE,
            DeviceFormDetector.fromGeometry(720, 1600, 2f, isRound = false, isWear = false),
        )
        // 360dp 宽：旧逻辑 shortSide <= 360 会误判成手表。
        assertEquals(
            DeviceForm.PHONE,
            DeviceFormDetector.fromGeometry(1080, 1920, 3f, isRound = false, isWear = false),
        )
    }

    @Test
    fun squarePhoneUsesSquareWatchLayout() {
        assertEquals(
            DeviceForm.SQUARE_WATCH,
            DeviceFormDetector.fromGeometry(1080, 1080, 2.75f, isRound = false, isWear = false),
        )
        // 明显大于手表的方屏（800dp）不该再按紧凑手表处理。
        assertEquals(
            DeviceForm.PHONE,
            DeviceFormDetector.fromGeometry(1600, 1600, 2f, isRound = false, isWear = false),
        )
    }

    @Test
    fun roundScreenIsRoundWatch() {
        assertEquals(
            DeviceForm.ROUND_WATCH,
            DeviceFormDetector.fromGeometry(454, 454, 2f, isRound = true, isWear = false),
        )
    }

    @Test
    fun wearFeatureWinsOverGeometry() {
        assertEquals(
            DeviceForm.WEAR_OS,
            DeviceFormDetector.fromGeometry(1080, 2400, 2.75f, isRound = false, isWear = true),
        )
    }

    @Test
    fun labelsAreStable() {
        assertEquals("phone", DeviceFormDetector.label(DeviceForm.PHONE))
        assertEquals("square-watch", DeviceFormDetector.label(DeviceForm.SQUARE_WATCH))
        assertEquals("round-watch", DeviceFormDetector.label(DeviceForm.ROUND_WATCH))
        assertEquals("wear-os", DeviceFormDetector.label(DeviceForm.WEAR_OS))
    }
}
