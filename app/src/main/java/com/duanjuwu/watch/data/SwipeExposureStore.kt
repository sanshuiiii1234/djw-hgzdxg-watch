// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import android.content.Context

/**
 * 刷剧的「曝光历史」：记录最近推到用户面前的剧，供 [SwipeRecommender] 做曝光去重。
 *
 * 只存本机、不需要账号。每次进刷剧 / 换一批时把这一批 id 记为「刚曝光」，
 * 下次再排时这些剧会被压到队尾，从而不再「每次进去都是那几部」。
 * 条目带时间戳，超过 [TTL_MS] 自动视为过期（相当于红果的曝光频控窗口）。
 */
class SwipeExposureStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cached: Map<String, Long>? = null

    /** 未过期的曝光：id -> 最近一次曝光时间（毫秒）。 */
    fun read(now: Long = System.currentTimeMillis()): Map<String, Long> {
        cached?.let { return it }
        val loaded = SwipeExposureCodec.prune(
            SwipeExposureCodec.decode(prefs.getString(KEY_DATA, "").orEmpty()),
            now,
            TTL_MS,
        )
        cached = loaded
        return loaded
    }

    /**
     * 记录一批刚曝光的剧：刷新它们的时间戳，并淘汰过期项与超限项。
     * 只写内存缓存 + apply 落盘，不阻塞调用方。
     */
    fun record(
        ids: Collection<String>,
        now: Long = System.currentTimeMillis(),
    ) {
        if (ids.isEmpty()) return
        val next = SwipeExposureCodec.record(read(now), ids, now, TTL_MS, MAX_ENTRIES)
        cached = next
        prefs.edit().putString(KEY_DATA, SwipeExposureCodec.encode(next)).apply()
    }

    fun clear() {
        cached = emptyMap()
        prefs.edit().remove(KEY_DATA).apply()
    }

    private companion object {
        const val PREFS_NAME = "swipe_exposure"
        const val KEY_DATA = "ids"
        /** 曝光窗口：一天。一天前推过的剧重新视为「新鲜」，避免剧库小的时候无剧可刷。 */
        const val TTL_MS = 24L * 60 * 60 * 1000
        /** 容量上限，避免 SharedPreferences 无限增长。 */
        const val MAX_ENTRIES = 150
    }
}

/**
 * 曝光历史的编解码与淘汰，抽成纯函数便于 JVM 单测（不依赖 Android）。
 * 输出按时间升序，最旧的在前——[record] 超限时删最旧的。
 */
object SwipeExposureCodec {

    private const val ROW_SEP = '\n'
    private const val FIELD_SEP = '\u0001'

    fun encode(map: Map<String, Long>): String = map.entries
        .sortedBy { it.value }
        .joinToString(ROW_SEP.toString()) { "${it.key}$FIELD_SEP${it.value}" }

    fun decode(raw: String): Map<String, Long> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, Long>()
        raw.split(ROW_SEP).forEach { row ->
            val parts = row.split(FIELD_SEP)
            if (parts.size != 2) return@forEach
            val id = parts[0].trim()
            val at = parts[1].toLongOrNull() ?: return@forEach
            if (id.isEmpty()) return@forEach
            // 同一 id 重复出现取最近时间
            out[id] = maxOf(out[id] ?: Long.MIN_VALUE, at)
        }
        return out
    }

    /** 丢掉超过 [ttlMs] 的旧曝光。 */
    fun prune(map: Map<String, Long>, now: Long, ttlMs: Long): Map<String, Long> =
        map.filter { now - it.value < ttlMs }

    /**
     * 合并一批新曝光：[ids] 的时间戳刷新为 [now]，其余保留；
     * 再淘汰过期项，超过 [maxEntries] 时删最旧的。
     */
    fun record(
        current: Map<String, Long>,
        ids: Collection<String>,
        now: Long,
        ttlMs: Long,
        maxEntries: Int,
    ): Map<String, Long> {
        val merged = LinkedHashMap(current)
        ids.forEach { id ->
            if (id.isNotBlank()) merged[id] = now
        }
        val live = prune(merged, now, ttlMs)
        if (maxEntries <= 0 || live.size <= maxEntries) return live
        return live.entries
            .sortedBy { it.value }
            .drop(live.size - maxEntries)
            .associate { it.key to it.value }
    }
}
