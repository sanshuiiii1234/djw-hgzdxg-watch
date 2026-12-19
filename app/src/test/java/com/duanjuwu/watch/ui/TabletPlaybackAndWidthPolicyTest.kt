package com.duanjuwu.watch.ui

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 平板播放/限宽回归测试：
 * - 播放页必须整屏铺满（restrict=false 时不再限宽，竖屏/横屏切换都恢复 MATCH_PARENT）；
 * - 平板全屏键要明确切换横竖屏，不能依赖系统自动旋转开关或 USER 的当前方向。
 */
class TabletPlaybackAndWidthPolicyTest {

    @Test
    fun playerNeverLimitsContentWidth() {
        assertEquals(-1, WatchUi.contentWidthMaxDp(smallestWidthDp = 800, portrait = true, phone = true, restrict = false))
        // 普通页面在平板竖屏仍居中限宽 520dp
        assertEquals(520, WatchUi.contentWidthMaxDp(smallestWidthDp = 800, portrait = true, phone = true, restrict = true))
        // 横屏不限制
        assertEquals(-1, WatchUi.contentWidthMaxDp(smallestWidthDp = 800, portrait = false, phone = true, restrict = true))
        // 4 寸手机竖屏 400dp
        assertEquals(400, WatchUi.contentWidthMaxDp(smallestWidthDp = 400, portrait = true, phone = true, restrict = true))
        // 手表不限宽
        assertEquals(-1, WatchUi.contentWidthMaxDp(smallestWidthDp = 300, portrait = true, phone = false, restrict = true))
    }

    @Test
    fun tabletUsesExplicitOrientationToggle() {
        assertTrue(
            WatchUi.playerOrientation(landscapePreferred = true, largeScreen = true, phone = true) ==
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
        )
        assertTrue(
            WatchUi.playerOrientation(landscapePreferred = false, largeScreen = true, phone = true) ==
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
        )
        // 手机仍跟随系统旋转
        assertTrue(
            WatchUi.playerOrientation(landscapePreferred = false, largeScreen = false, phone = true) ==
                ActivityInfo.SCREEN_ORIENTATION_USER,
        )
        // 手表锁竖屏
        assertTrue(
            WatchUi.playerOrientation(landscapePreferred = false, largeScreen = false, phone = false) ==
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        )
    }
}
