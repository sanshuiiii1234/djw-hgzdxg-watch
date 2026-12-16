package com.duanjuwu.watch.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面转场判定规则回归测试。
 *
 * 2.24.2-beta：详情页 / 播放页此前漏配半透明主题，落到不透明主题后 SLIDE 转场
 * 被窗口黑底盖住、真机看不到过渡。修复后，凡 [PageAnim.canAnimateTarget] 判定为
 * 可动画的页面，都必须在 Manifest 配半透明主题（Theme.HongguoWatch.Settings /
 * AccountSync），转场才能透出下层形成层次。本测试锁定「哪些页面该做动画」的约定，
 * 防止后续新增页面时再次漏配。
 */
class PageAnimTest {

    private fun cn(simple: String) = "com.duanjuwu.watch.ui.$simple"

    @Test
    fun launcherPages_haveNoEnterTransition() {
        // 开屏与首页由系统拉起，不做进入动画，避免冷启动闪一下
        assertFalse(PageAnim.canAnimateTarget(cn("SplashActivity")))
        assertFalse(PageAnim.canAnimateTarget(cn("MainActivity")))
    }

    @Test
    fun detailAndPlayer_areAnimatable() {
        // 这两个是首页最频繁的跳转目标，必须参与转场（并据约定配半透明主题）
        assertTrue(PageAnim.canAnimateTarget(cn("DetailActivity")))
        assertTrue(PageAnim.canAnimateTarget(cn("PlayerActivity")))
    }

    @Test
    fun settingsFamily_allAnimatable() {
        val pages = listOf(
            "SettingsActivity", "UpdateActivity", "FavoritesFoldersActivity",
            "DisplaySettingsActivity", "PersonalizationActivity", "DeviceActivity",
            "DanmakuSettingsActivity", "TimeLockActivity", "AboutActivity",
            "ReleaseNotesActivity", "ReleaseHistoryActivity", "AccountSyncActivity",
        )
        pages.forEach { assertTrue("$it should animate", PageAnim.canAnimateTarget(cn(it))) }
    }

    @Test
    fun unknownAndNull_targets() {
        // canAnimateTarget 只排除首页/开屏两个具体类名；是否本包页面由 startActivity
        // 处的 target.packageName == packageName 判断，不在这个纯函数里。
        assertTrue(PageAnim.canAnimateTarget(null))
        assertTrue(PageAnim.canAnimateTarget("com.other.app.ExternalActivity"))
    }

    @Test
    fun accountSync_usesScale_otherPagesUseSlide() {
        assertTrue(PageAnim.kindOf(cn("AccountSyncActivity")) == PageAnim.Kind.SCALE)
        assertTrue(PageAnim.kindOf(cn("SettingsActivity")) == PageAnim.Kind.SLIDE)
        assertTrue(PageAnim.kindOf(cn("DetailActivity")) == PageAnim.Kind.SLIDE)
        assertTrue(PageAnim.kindOf(cn("PlayerActivity")) == PageAnim.Kind.SLIDE)
    }
}
