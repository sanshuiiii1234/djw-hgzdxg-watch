// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Context
import com.duanjuwu.watch.data.safeSharedPreferences

/**
 * 记录退出时停在哪个一级页面（首页 / 我的 / 收藏历史离线）。
 *
 * 任务栈被系统丢弃（低内存、ROM 清理）后重进时据此恢复，
 * 避免每次重新进入都落到首页。只在短时间内有效，久了仍按新启动回首页。
 */
internal object LastScreen {
    data class Snapshot(val mode: String, val segment: String)

    private const val PREFS = "last_screen"
    private const val KEY_MODE = "mode"
    private const val KEY_SEGMENT = "segment"
    private const val KEY_AT = "at"

    /** 超过这个时长再打开就当作新一次使用，回首页。 */
    private const val TTL_MS = 30 * 60 * 1000L

    fun save(context: Context, mode: String, segment: String) {
        context.safeSharedPreferences(PREFS).edit()
            .putString(KEY_MODE, mode)
            .putString(KEY_SEGMENT, segment)
            .putLong(KEY_AT, System.currentTimeMillis())
            .apply()
    }

    fun restore(context: Context): Snapshot? {
        val prefs = context.safeSharedPreferences(PREFS)
        val at = prefs.getLong(KEY_AT, 0L)
        if (at <= 0L || System.currentTimeMillis() - at > TTL_MS) return null
        val mode = prefs.getString(KEY_MODE, null) ?: return null
        val segment = prefs.getString(KEY_SEGMENT, null).orEmpty()
        return Snapshot(mode, segment)
    }
}
