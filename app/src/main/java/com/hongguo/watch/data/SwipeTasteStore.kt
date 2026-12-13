// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.data

import android.content.Context

/**
 * 口味档案的本机存储。只存三类轻量数据：题材权重、最近看过的、收藏过的。
 * 全部走 SharedPreferences（apply 异步落盘），不碰数据库、不需要账号。
 */
class SwipeTasteStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cached: SwipeTasteProfile? = null

    fun profile(): SwipeTasteProfile {
        cached?.let { return it }
        val loaded = SwipeTasteProfile(
            tagScores = readTagScores(),
            seen = readIds(KEY_SEEN),
            liked = readIds(KEY_LIKED),
        )
        cached = loaded
        return loaded
    }

    /** 记一次反馈，返回更新后的档案。 */
    fun learn(
        seriesId: String,
        tags: List<String>,
        weight: Float,
        liked: Boolean? = null,
    ): SwipeTasteProfile {
        val next = SwipeTaste.learned(profile(), seriesId, tags, weight, liked)
        cached = next
        writeTagScores(next.tagScores)
        if (seriesId.isNotBlank()) {
            writeIds(KEY_SEEN, next.seen.toList().takeLast(MAX_SEEN))
        }
        writeIds(KEY_LIKED, next.liked.toList())
        return next
    }

    /** 换账号/口味跑偏时清空。 */
    fun reset() {
        cached = SwipeTasteProfile()
        prefs.edit().clear().apply()
    }

    private fun readTagScores(): Map<String, Float> {
        val raw = prefs.getStringSet(KEY_TAGS, emptySet()).orEmpty()
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Float>(raw.size)
        raw.forEach { entry ->
            val sep = entry.lastIndexOf(SEP_TAG)
            if (sep <= 0) return@forEach
            val tag = entry.substring(0, sep)
            val score = entry.substring(sep + 1).toFloatOrNull() ?: return@forEach
            if (tag.isNotBlank() && score != 0f) out[tag] = score
        }
        return out
    }

    private fun writeTagScores(scores: Map<String, Float>) {
        val set = scores.entries
            .filter { it.key.isNotBlank() && it.value != 0f }
            .mapTo(HashSet(scores.size)) { "${it.key}$SEP_TAG${it.value}" }
        prefs.edit().putStringSet(KEY_TAGS, set).apply()
    }

    private fun readIds(key: String): Set<String> = prefs.getString(key, "")
        .orEmpty()
        .split(SEP_ID)
        .filter { it.isNotBlank() }
        .toSet()

    private fun writeIds(key: String, ids: List<String>) {
        prefs.edit().putString(key, ids.joinToString(SEP_ID.toString())).apply()
    }

    private companion object {
        const val PREFS_NAME = "swipe_taste"
        const val KEY_TAGS = "tag_scores"
        const val KEY_SEEN = "seen_ids"
        const val KEY_LIKED = "liked_ids"
        const val MAX_SEEN = 400
        const val SEP_TAG = '\u0001'
        const val SEP_ID = '\u0002'
    }
}
