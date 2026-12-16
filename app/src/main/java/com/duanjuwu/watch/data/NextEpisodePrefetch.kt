// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.upstream.Rendition

/**
 * 下一集 / 刷剧相邻剧的取流预取缓存。
 *
 * 切集的几秒卡顿来自联网解析播放地址（[ContentRepository.streamSelection]：12s deadline +
 * 多线路探测）。本类在播放中提前把下一集（或刷剧下一部首集）的**完整清晰度阶梯**拉好，
 * 切集时本地命中，用 [ContentRepository.selectFromLadder] 按当集实际画质上限重新选档，跳过联网。
 *
 * 只缓存阶梯元数据（几 KB），不缓存视频数据本身，流量开销可忽略；地址有时效性，故带 TTL，
 * 过期不命中并回落联网。key 同时绑定 seriesId + episodeId，换剧/跳集不会串台。
 * 多条目 LRU：刷剧快速连滑时能同时缓存前 / 后若干部，容量外淘汰最旧的。
 */
class NextEpisodePrefetch(
    /** 注入时间以做确定性单测；默认系统时钟。 */
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    /** 最多缓存条数，超出淘汰最旧的。 */
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    data class Key(val seriesId: String, val episodeId: String)

    data class Entry(
        val key: Key,
        /** 全量清晰度阶梯，供本地按任意上限再选。 */
        val renditions: List<Rendition>,
        /** 上游声明过的清晰度集合（画质面板用）。 */
        val offeredQualities: List<Int>,
        val fetchedAtMs: Long,
    )

    /** 插入顺序，最近存入的在末尾；命中消费即移除。 */
    private val entries = LinkedHashMap<Key, Entry>()

    /** 是否启用；预留给「省流模式」等，默认开。 */
    @Volatile
    var enabled: Boolean = true

    /** 缓存一条取流结果；空阶梯不入缓存（避免命中后仍要联网）。 */
    @Synchronized
    fun store(seriesId: String, episodeId: String, renditions: List<Rendition>, offeredQualities: List<Int>) {
        if (!enabled || seriesId.isBlank() || episodeId.isBlank() || renditions.isEmpty()) return
        if (capacity <= 0) return
        pruneExpiredLocked()
        val key = Key(seriesId, episodeId)
        entries.remove(key)
        entries[key] = Entry(key, renditions, offeredQualities, nowMs())
        // 淘汰最旧的
        while (entries.size > capacity) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    /**
     * 命中则消费并返回条目；未命中、过期、换剧/跳集均返回 null。
     * 消费后移除，避免旧地址被二次复用；失败侧由调用方回落联网。
     */
    @Synchronized
    fun take(seriesId: String, episodeId: String, ttlMs: Long = DEFAULT_TTL_MS): Entry? {
        val key = Key(seriesId, episodeId)
        val current = entries[key] ?: return null
        if (!isFresh(current, ttlMs)) {
            entries.remove(key)
            return null
        }
        entries.remove(key)
        return current
    }

    /** 是否已有该集的新鲜结果（避免重复预取）；不消费。 */
    @Synchronized
    fun has(seriesId: String, episodeId: String, ttlMs: Long = DEFAULT_TTL_MS): Boolean {
        val current = entries[Key(seriesId, episodeId)] ?: return false
        return isFresh(current, ttlMs) && current.renditions.isNotEmpty()
    }

    /** 最近一次存入的目标，供普通连播判断「预取的是不是下一集」。 */
    @Synchronized
    fun target(): Key? = entries.values.lastOrNull()?.key

    /** 当前缓存的条数。 */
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
            val entry = iterator.next().value
            if (!isFresh(entry, DEFAULT_TTL_MS)) iterator.remove()
        }
    }

    /** 时钟回拨（now < fetched）视为失效，避免永久命中。 */
    private fun isFresh(value: Entry, ttlMs: Long): Boolean {
        val age = nowMs() - value.fetchedAtMs
        return age in 0L until ttlMs.coerceAtLeast(0L)
    }

    companion object {
        /** 播放地址通常数分钟内有效；5 分钟兼顾命中率与过期安全。 */
        const val DEFAULT_TTL_MS = 5 * 60 * 1000L
        /** 默认缓存 4 条：刷剧可覆盖前一部 + 后若干部。 */
        const val DEFAULT_CAPACITY = 4
    }
}
