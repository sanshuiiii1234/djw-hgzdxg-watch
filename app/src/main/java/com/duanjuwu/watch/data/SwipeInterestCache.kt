// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import android.content.Context
import com.duanjuwu.watch.data.model.HomeCategory

/**
 * 题材频道映射的小缓存：label ↔ selector id。
 *
 * 分类落地页的题材列表很少变，但请求一次要几百毫秒；
 * 存下来（3 天有效）就能让「按口味找同题材」在后台零等待启动。
 */
class SwipeInterestCache(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(now: Long = System.currentTimeMillis()): List<HomeCategory> {
        val savedAt = prefs.getLong(KEY_SAVED_AT, 0L)
        if (savedAt <= 0L || now - savedAt > TTL_MS) return emptyList()
        return SwipeInterestCodec.decode(prefs.getString(KEY_DATA, "").orEmpty())
    }

    fun write(categories: List<HomeCategory>, now: Long = System.currentTimeMillis()) {
        val genres = categories.filter { it.filters.keys.any { key -> key == "genre" } }
        if (genres.isEmpty()) return
        prefs.edit()
            .putString(KEY_DATA, SwipeInterestCodec.encode(genres))
            .putLong(KEY_SAVED_AT, now)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "swipe_interest"
        const val KEY_DATA = "genres"
        const val KEY_SAVED_AT = "saved_at"
        const val TTL_MS = 3L * 24 * 60 * 60 * 1000
    }
}

/**
 * 题材频道列表的编解码：一行一个频道，`label \u0001 type \u0001 id`。
 * 抽成纯函数，方便单测（不依赖 Android）。
 */
object SwipeInterestCodec {

    private const val ROW_SEP = '\n'
    private const val FIELD_SEP = '\u0001'

    fun encode(categories: List<HomeCategory>): String = categories
        .mapNotNull { cat ->
            val entry = cat.filters.entries.firstOrNull { it.key == "genre" } ?: return@mapNotNull null
            if (cat.label.isBlank() || entry.value.isBlank()) return@mapNotNull null
            "${cat.label}$FIELD_SEP${entry.key}$FIELD_SEP${entry.value}"
        }
        .distinct()
        .joinToString(ROW_SEP.toString())

    fun decode(raw: String): List<HomeCategory> {
        if (raw.isBlank()) return emptyList()
        return raw.split(ROW_SEP).mapNotNull { row ->
            val parts = row.split(FIELD_SEP)
            if (parts.size != 3) return@mapNotNull null
            val label = parts[0].trim()
            val type = parts[1].trim()
            val id = parts[2].trim()
            if (label.isEmpty() || type.isEmpty() || id.isEmpty()) return@mapNotNull null
            HomeCategory(
                id = "$type:$id",
                label = label,
                filters = mapOf(type to id),
            )
        }.distinctBy { it.id }
    }
}
