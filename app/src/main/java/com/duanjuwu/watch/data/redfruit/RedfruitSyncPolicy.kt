// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.redfruit

import com.duanjuwu.watch.data.db.FavoriteEntity
import com.duanjuwu.watch.data.db.WatchHistoryEntity
import kotlin.math.abs

internal object RedfruitSyncPolicy {
    /**
     * 跨设备并发上报的时间窗：该窗口内以「最长有效进度」为准，避免另一台设备
     * 刚登录上报的较早集数把本机进度打回第一集；超过该窗口才按「最近写入」
     * 认可重看等主动回退。
     */
    const val RECENT_WRITE_WINDOW_MS: Long = 10 * 60 * 1_000L

    /** 云端历史缺 vid_index 时会解析成 0，不能作为有效进度参与覆盖。 */
    fun hasUsableProgress(row: WatchHistoryEntity): Boolean = row.episodeNumber > 0

    fun favoritesForLibrary(
        local: List<FavoriteEntity>,
        remote: List<FavoriteEntity>?,
        pending: Map<String, Boolean>,
    ): List<FavoriteEntity> {
        if (remote == null) return local
        return mergedFavorites(
            local = local,
            remote = remote.filter { pending[it.seriesId] != false },
            replaceLocal = true,
            preserveLocalIds = pending.filterValues { it }.keys,
        )
    }

    /**
     * 上传与云端去重口径：有效进度优先于缺集号的无效行，其次取最长集数，
     * 同集数取最近写入，位置打破同时间戳平局。
     */
    fun compareProgress(
        first: WatchHistoryEntity,
        second: WatchHistoryEntity,
    ): Int {
        val usable = hasUsableProgress(first).compareTo(hasUsableProgress(second))
        if (usable != 0) return usable
        return compareFurthest(first, second)
    }

    /**
     * 最近一次写入优先：有效进度优先于缺集号的无效行；同时间戳按集数、位置决胜。
     */
    fun compareRecentWrite(
        first: WatchHistoryEntity,
        second: WatchHistoryEntity,
    ): Int {
        val usable = hasUsableProgress(first).compareTo(hasUsableProgress(second))
        if (usable != 0) return usable
        val updated = first.updatedAt.compareTo(second.updatedAt)
        if (updated != 0) return updated
        return compareFurthest(first, second)
    }

    private fun compareFurthest(
        first: WatchHistoryEntity,
        second: WatchHistoryEntity,
    ): Int {
        val episode = first.episodeNumber.compareTo(second.episodeNumber)
        if (episode != 0) return episode
        val updated = first.updatedAt.compareTo(second.updatedAt)
        if (updated != 0) return updated
        val id = first.episodeId.isNotBlank().compareTo(second.episodeId.isNotBlank())
        if (id != 0) return id
        return first.positionMs.compareTo(second.positionMs)
    }

    /**
     * 结合「最新时间」与「最长进度」：
     * 时间差在 [RECENT_WRITE_WINDOW_MS] 内视为跨设备并发上报，取最长有效进度；
     * 明显更晚的写入才允许低集数胜出（重看已看完的剧）。
     */
    private fun combineRecentAndFurthest(entries: List<WatchHistoryEntity>): WatchHistoryEntity? {
        val furthest = entries.maxWithOrNull(::compareFurthest) ?: return null
        val newest = entries.maxWithOrNull(::compareRecentWrite) ?: return null
        return if (newest.updatedAt - furthest.updatedAt >= RECENT_WRITE_WINDOW_MS) {
            newest
        } else {
            furthest
        }
    }

    fun mergedHistory(
        local: List<WatchHistoryEntity>,
        remote: List<WatchHistoryEntity>,
        replaceLocal: Boolean = false,
        preferLatestWrite: Boolean = false,
    ): List<WatchHistoryEntity> = latestBySeries(
        if (replaceLocal) remote else local + remote,
        preferLatestWrite = preferLatestWrite,
    )

    fun latestBySeries(
        rows: List<WatchHistoryEntity>,
        preferLatestWrite: Boolean = false,
    ): List<WatchHistoryEntity> =
        rows
            .groupBy { it.seriesId }
            .values
            .mapNotNull { entries ->
                val usable = entries.filter(::hasUsableProgress)
                val candidates = usable.ifEmpty { entries }
                val best = if (preferLatestWrite) {
                    combineRecentAndFurthest(candidates)
                } else {
                    candidates.maxWithOrNull(::compareFurthest)
                } ?: return@mapNotNull null
                val maxCount = entries.maxOf { it.episodeCount }
                if (maxCount > best.episodeCount) best.copy(episodeCount = maxCount) else best
            }

    fun mergedFavorites(
        local: List<FavoriteEntity>,
        remote: List<FavoriteEntity>,
        replaceLocal: Boolean = false,
        preserveLocalIds: Set<String> = emptySet(),
    ): List<FavoriteEntity> {
        val candidates = if (replaceLocal) {
            remote + local.filter { it.seriesId in preserveLocalIds }
        } else {
            local + remote
        }
        return candidates
            .groupBy { it.seriesId }
            .values
            .map { rows ->
                val preferred = rows.maxByOrNull { it.updatedAt } ?: rows.first()
                val other = rows.firstOrNull { it !== preferred }
                preferred.copy(
                    seriesTitle = preferred.seriesTitle.ifBlank { other?.seriesTitle.orEmpty() },
                    cover = preferred.cover.ifBlank { other?.cover.orEmpty() },
                    episodeCount = maxOf(preferred.episodeCount, other?.episodeCount ?: 0),
                )
            }
    }

    fun progressToUpload(
        local: List<WatchHistoryEntity>,
        remote: List<WatchHistoryEntity>,
    ): List<WatchHistoryEntity> {
        val remoteBySeries = latestBySeries(remote).associateBy { it.seriesId }
        return local
            .filter { row ->
                remoteBySeries[row.seriesId]?.let { compareProgress(row, it) > 0 } ?: true
            }
            .sortedBy { it.updatedAt }
    }

    fun favoritesToAdd(
        local: List<FavoriteEntity>,
        remote: List<FavoriteEntity>,
    ): List<FavoriteEntity> {
        val remoteIds = remote.mapTo(mutableSetOf()) { it.seriesId }
        return local.filter { it.seriesId !in remoteIds }
    }

    fun confirmsAtLeastAsNew(
        local: WatchHistoryEntity,
        remote: WatchHistoryEntity?,
        positionToleranceMs: Long = 2_000L,
    ): Boolean {
        if (remote == null) return false
        if (compareProgress(remote, local) >= 0) return true
        return remote.episodeNumber == local.episodeNumber &&
            remote.updatedAt == local.updatedAt &&
            remote.episodeId == local.episodeId &&
            abs(remote.positionMs - local.positionMs) <= positionToleranceMs
    }
}
