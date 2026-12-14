// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.data

import android.content.Context

/**
 * 口味档案的本机存储。只存三类轻量数据：题材权重、最近看过的、收藏过的。
 * 全部走 SharedPreferences（apply 异步落盘），不碰数据库、不需要账号。
 *
 * 2.17 起多存一份「剧 → 题材」小抄：详情页/播放器拿到过 tags 就记下来，
 * 下次冷启动补种口味、或收藏时卡片还没带 tags，都能直接查，不再多打接口。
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
            digged = readIds(KEY_DIGGED),
            hidden = readIds(KEY_HIDDEN),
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
        digged: Boolean? = null,
        hidden: Boolean? = null,
    ): SwipeTasteProfile {
        // 卡片还没回填 tags 时，用之前记过的小抄兜底，别让这次反馈白丢
        val effective = tags.ifEmpty { knownTags(seriesId) }
        val next = SwipeTaste.learned(
            profile(), seriesId, effective, weight, liked, digged, hidden,
        )
        cached = next
        writeTagScores(next.tagScores)
        if (effective.isNotEmpty() && seriesId.isNotBlank()) rememberTags(seriesId, effective)
        if (seriesId.isNotBlank()) {
            writeIds(KEY_SEEN, next.seen.toList().takeLast(MAX_SEEN))
        }
        writeIds(KEY_LIKED, next.liked.toList())
        writeIds(KEY_DIGGED, next.digged.toList())
        writeIds(KEY_HIDDEN, next.hidden.toList().takeLast(MAX_HIDDEN))
        return next
    }

    /** 这部剧本机是否点过「不感兴趣」（点过就整部不再出现）。 */
    fun isHidden(seriesId: String): Boolean =
        seriesId.isNotBlank() && seriesId in profile().hidden

    /** 这部剧本机是否点过赞。 */
    fun isDigged(seriesId: String): Boolean =
        seriesId.isNotBlank() && seriesId in profile().digged

    /** 记住一部剧的题材（详情页/播放器拿到就记），供之后学习与补种用。 */
    fun rememberTags(seriesId: String, tags: List<String>) {
        val genres = SwipeTags.genres(tags)
        if (seriesId.isBlank() || genres.isEmpty()) return
        val existing = knownTags(seriesId)
        if (existing == genres) return
        val raw = prefs.getStringSet(KEY_SERIES_TAGS, emptySet()).orEmpty().toMutableSet()
        raw.removeAll { it.substringBefore(SEP_ID) == seriesId }
        raw += "$seriesId$SEP_ID${genres.joinToString("$SEP_TAG")}"
        // 只留最近的一批，别让 SharedPreferences 无限长
        val trimmed = if (raw.size <= MAX_TAG_ENTRIES) {
            raw
        } else {
            raw.toList().takeLast(MAX_TAG_ENTRIES).toSet()
        }
        prefs.edit().putStringSet(KEY_SERIES_TAGS, trimmed).apply()
    }

    fun knownTags(seriesId: String): List<String> {
        if (seriesId.isBlank()) return emptyList()
        return prefs.getStringSet(KEY_SERIES_TAGS, emptySet()).orEmpty()
            .firstOrNull { it.substringBefore(SEP_ID) == seriesId }
            ?.substringAfter("$SEP_ID", "")
            ?.split(SEP_TAG)
            ?.filter { it.isNotBlank() }
            .orEmpty()
    }

    fun knownTags(seriesIds: Collection<String>): Map<String, List<String>> =
        seriesIds.mapNotNull { id ->
            knownTags(id).takeIf { it.isNotEmpty() }?.let { id to it }
        }.toMap()

    fun isSeeded(): Boolean = prefs.getBoolean(KEY_SEEDED, false)

    /**
     * 冷启动补种：只做一次。之后刷剧/收藏仍会实时学，
     * 但用户以前在 App 里看过、收藏过的题材不会白丢。
     */
    fun seedFromLibrary(
        seenIds: Set<String>,
        likedIds: Set<String>,
    ): SwipeTasteProfile {
        if (isSeeded()) return profile()
        val next = SwipeTaste.seeded(
            profile = profile(),
            seenIds = seenIds,
            likedIds = likedIds,
            tagsById = knownTags(likedIds + seenIds),
        )
        cached = next
        writeTagScores(next.tagScores)
        writeIds(KEY_SEEN, next.seen.toList().takeLast(MAX_SEEN))
        writeIds(KEY_LIKED, next.liked.toList())
        writeIds(KEY_DIGGED, next.digged.toList())
        writeIds(KEY_HIDDEN, next.hidden.toList().takeLast(MAX_HIDDEN))
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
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
        const val KEY_DIGGED = "digged_ids"
        const val KEY_HIDDEN = "hidden_ids"
        const val KEY_SERIES_TAGS = "series_tags"
        const val KEY_SEEDED = "seeded_v1"
        const val MAX_SEEN = 400
        const val MAX_HIDDEN = 400
        const val MAX_TAG_ENTRIES = 300
        const val SEP_TAG = '\u0001'
        const val SEP_ID = '\u0002'
    }
}
