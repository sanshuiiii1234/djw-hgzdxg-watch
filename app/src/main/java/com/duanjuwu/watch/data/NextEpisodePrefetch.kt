// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import com.duanjuwu.watch.upstream.Rendition

/**
 * 下一集取流预取缓存。
 *
 * 切集的几秒卡顿来自联网解析播放地址（[ContentRepository.streamSelection]：12s deadline +
 * 多线路探测）。本类在当前集播放中提前把下一集的**完整清晰度阶梯**拉好，切集时本地命中，
 * 用 [ContentRepository.selectFromLadder] 按当集实际画质上限重新选档，跳过联网。
 *
 * 只缓存阶梯元数据（几 KB），不缓存视频数据本身，流量开销可忽略；地址有时效性，故带 TTL，
 * 过期不命中并回落联网。key 同时绑定 seriesId + episodeId，换剧/跳集不会串台。
 */
class NextEpisodePrefetch(
    /** 注入时间以做确定性单测；默认系统时钟。 */
    private val nowMs: () -> Long = { System.currentTimeMillis() },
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

    /** 同时只保留一集（下一集）：内存占用小，切集场景够用。 */
    private var entry: Entry? = null

    /** 是否启用；预留给「省流模式」等，默认开。 */
    @Volatile
    var enabled: Boolean = true

    /** 缓存一条取流结果；空阶梯不入缓存（避免命中后仍要联网）。 */
    fun store(seriesId: String, episodeId: String, renditions: List<Rendition>, offeredQualities: List<Int>) {
        if (!enabled || seriesId.isBlank() || episodeId.isBlank() || renditions.isEmpty()) return
        entry = Entry(Key(seriesId, episodeId), renditions, offeredQualities, nowMs())
    }

    /**
     * 命中则消费并返回条目；未命中、过期、换剧/跳集均返回 null。
     * 消费后清空，避免旧地址被二次复用；失败侧由调用方回落联网。
     */
    fun take(seriesId: String, episodeId: String, ttlMs: Long = DEFAULT_TTL_MS): Entry? {
        val current = entry ?: return null
        if (current.key != Key(seriesId, episodeId)) return null
        if (!isFresh(current, ttlMs)) {
            entry = null
            return null
        }
        entry = null
        return current
    }

    /** 是否已有该集的新鲜结果（避免重复预取）；不消费。 */
    fun has(seriesId: String, episodeId: String, ttlMs: Long = DEFAULT_TTL_MS): Boolean {
        val current = entry ?: return false
        if (current.key != Key(seriesId, episodeId)) return false
        return isFresh(current, ttlMs) && current.renditions.isNotEmpty()
    }

    /** 当前缓存目标，供切集时判断「预取的是不是即将播放的这一集」。 */
    fun target(): Key? = entry?.key

    fun clear() {
        entry = null
    }

    /** 时钟回拨（now < fetched）视为失效，避免永久命中。 */
    private fun isFresh(value: Entry, ttlMs: Long): Boolean {
        val age = nowMs() - value.fetchedAtMs
        return age in 0L until ttlMs.coerceAtLeast(0L)
    }

    companion object {
        /** 播放地址通常数分钟内有效；5 分钟兼顾命中率与过期安全。 */
        const val DEFAULT_TTL_MS = 5 * 60 * 1000L
    }
}
