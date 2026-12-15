// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Snapshot 的纯逻辑单测（JVM）：wantsPhoto / glassEnabled 只依赖风格常量与路径，
 * 不碰 Bitmap / Context。覆盖「声明有照片但 bitmap 未解码」这一兜底场景。
 */
class PersonalLookCacheSnapshotTest {

    private fun snapshot(style: Int, path: String, bitmap: android.graphics.Bitmap? = null) =
        PersonalLookCache.Snapshot(
            style = style,
            path = path,
            glassForeground = true,
            live = true,
            bitmap = bitmap,
        )

    @Test
    fun wantsPhotoTrueWhenGlassStyleHasPathEvenWithoutBitmap() {
        val s = snapshot(PersonalGlassMode.STYLE_GLASS, "/files/personal_bg.jpg")
        assertTrue(s.glassEnabled)
        assertFalse(s.hasPhoto)
        // 关键：声明有照片路径，即使 bitmap 还没解码，也要标记待兜底补解码。
        assertTrue(s.wantsPhoto)
    }

    @Test
    fun wantsPhotoFalseForOriginalStyleOrEmptyPath() {
        assertFalse(snapshot(PersonalGlassMode.STYLE_ORIGINAL, "/files/personal_bg.jpg").wantsPhoto)
        assertFalse(snapshot(PersonalGlassMode.STYLE_GLASS, "").wantsPhoto)
    }

    @Test
    fun bitmapIsGatedByStyleNotExposedForOriginal() {
        // snapshot() 的门禁逻辑由 PersonalLookCache 保证；这里只验证风格常量的语义。
        assertTrue(PersonalGlassMode.glassEnabledFor(PersonalGlassMode.STYLE_GLASS))
        assertTrue(PersonalGlassMode.glassEnabledFor(PersonalGlassMode.STYLE_BLUR))
        assertFalse(PersonalGlassMode.glassEnabledFor(PersonalGlassMode.STYLE_ORIGINAL))
    }
}
