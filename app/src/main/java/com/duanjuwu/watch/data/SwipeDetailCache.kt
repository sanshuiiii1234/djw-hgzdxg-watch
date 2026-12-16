// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.SeriesDetail

/**
 * 刷剧相邻剧「详情」预取缓存。
 *
 * 刷剧切一部剧要联网两次：先 `repo.detail(id)` 拉详情（可能 12s 目录兜底）拿首集，
 * 再 `streamSelection()` 取流；这是刷剧切剧明显卡顿的主因。本类在播放当前部时提前把相邻剧的
 * 详情拉好，配合 [NextEpisodePrefetch] 缓存的首集阶梯，切剧时两次联网均可跳过。
 *
 * 详情是纯数据、不消费（用户可能来回滑回看），带 TTL 防过期，容量外淘汰最旧的。
 */
class SwipeDetailCache(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    data class Entry(val detail: SeriesDetail, val fetchedAtMs: Long)

    /** 插入顺序，最近存入的在末尾。 */
    private val entries = LinkedHashMap<String, Entry>()

    /** 是否启用；预留省流开关，默认开。 */
    @Volatile
    var enabled: Boolean = true

    @Synchronized
    fun store(seriesId: String, detail: SeriesDetail) {
        if (!enabled || seriesId.isBlank() || capacity <= 0) return
        pruneExpiredLocked()
        entries.remove(seriesId)
        entries[seriesId] = Entry(detail, nowMs())
        while (entries.size > capacity) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    /** 命中且新鲜返回详情；未命中/过期返回 null（调用方回落联网）。不消费。 */
    @Synchronized
    fun get(seriesId: String, ttlMs: Long = DEFAULT_TTL_MS): SeriesDetail? {
        val current = entries[seriesId] ?: return null
        if (!isFresh(current, ttlMs)) {
            entries.remove(seriesId)
            return null
        }
        return current.detail
    }

    @Synchronized
    fun has(seriesId: String, ttlMs: Long = DEFAULT_TTL_MS): Boolean = get(seriesId, ttlMs) != null

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    private fun pruneExpiredLocked() {
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            if (!isFresh(iterator.next().value, DEFAULT_TTL_MS)) iterator.remove()
        }
    }

    private fun isFresh(value: Entry, ttlMs: Long): Boolean {
        val age = nowMs() - value.fetchedAtMs
        return age in 0L until ttlMs.coerceAtLeast(0L)
    }

    companion object {
        /** 详情 / 分集列表相对 Videosrc 稳定，10 分钟 TTL；过期回落联网。 */
        const val DEFAULT_TTL_MS = 10 * 60 * 1000L
        const val DEFAULT_CAPACITY = 4
    }
}
