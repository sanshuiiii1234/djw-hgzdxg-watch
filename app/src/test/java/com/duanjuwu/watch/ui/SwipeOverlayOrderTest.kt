// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归守卫：播放器的手势层是 match_parent + clickable，且会在代码里 bringToFront。
 * 刷剧那几层如果 elevation 不高于它，触摸会全部被手势层吃掉，
 * 表现为「所有按钮都点不了」。这里直接读布局，钉住层级关系。
 */
class SwipeOverlayOrderTest {

    private val layout: String by lazy {
        val candidates = listOf(
            File("src/main/res/layout/activity_player.xml"),
            File("app/src/main/res/layout/activity_player.xml"),
        )
        candidates.firstOrNull { it.exists() }?.readText()
            ?: error("activity_player.xml not found")
    }

    private fun elevationOf(id: String): Float {
        val start = layout.indexOf("@+id/$id\"")
        assertTrue("缺少 $id", start >= 0)
        val block = layout.substring(start, (start + 600).coerceAtMost(layout.length))
        val match = Regex("""android:elevation="([\d.]+)dp\"""").find(block)
        return match?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
    }

    @Test
    fun `swipe overlays sit above gesture layer`() {
        val gesture = elevationOf("gestureLayer")
        assertTrue("手势层应保持 1dp", gesture == 1f)
        listOf("swipeChrome", "swipeTopTabs", "swipeBack").forEach { id ->
            assertTrue("$id 必须高于手势层，否则点击被吞", elevationOf(id) > gesture)
        }
    }
}
