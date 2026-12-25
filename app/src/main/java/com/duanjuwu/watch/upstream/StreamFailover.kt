// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

/**
 * 播放失败时沿清晰度阶梯自动切流：排除已失败档，再走 [StreamLadder.select]。
 * 不改用户清晰度设置；会话内最多 [MAX_ATTEMPTS] 次切流/兼容回退合计。
 */
object StreamFailover {
    /** 单集会话内自动恢复上限（切流 + 解码策略切换合计）。 */
    const val MAX_ATTEMPTS = 4

    /** 首帧后卡缓冲无进度超时（毫秒）。 */
    const val STALL_TIMEOUT_MS = 12_000L

    fun key(rendition: Rendition): String =
        "${rendition.quality}|${CodecLabels.normalize(rendition.codec)}|${rendition.url}"

    fun key(qualityLabel: String, codec: String, url: String): String {
        val q = Regex("(\\d{3,4})").find(qualityLabel)?.value?.toIntOrNull()
            ?: qualityNumber(qualityLabel)
        return "$q|${CodecLabels.normalize(codec)}|$url"
    }

    /** Selects a mirror of the same rendition without changing quality or codec. */
    fun pickBackup(rendition: Rendition, excludeKeys: Set<String>): Rendition? {
        val remaining = rendition.backupUrls.distinct().filter { url ->
            url != rendition.url && key(rendition.copy(url = url)) !in excludeKeys
        }
        val url = remaining.firstOrNull() ?: return null
        return rendition.copy(url = url, backupUrls = remaining.drop(1), isCdnBackup = true)
    }

    /**
     * 在排除已失败档后选下一档。preferAvc 时先尽 AVC（含降档），再才 HEVC。
     * @param allowAboveCap 见 [StreamLadder.select]；软解 fragile 路径应传 false。
     * @return null 表示当前策略下已无候选。
     */
    fun pick(
        renditions: List<Rendition>,
        maxQuality: Int,
        excludeKeys: Set<String>,
        preferAvc: Boolean = true,
        avcOnly: Boolean = false,
        allowAboveCap: Boolean = true,
    ): Rendition? {
        if (renditions.isEmpty()) return null
        val hasFailedBvc2 = ByteVc2Support.isBlockedForSession()
        val pool = renditions.filter { rendition ->
            key(rendition) !in excludeKeys &&
                // 本进程 bvc2 已播失败：所有 bvc2 档不再参与选流（重启/重开开关恢复）
                !(hasFailedBvc2 && CodecLabels.isBvc2(rendition.codec))
        }
        if (pool.isEmpty()) return null
        // avcOnly 会话：内置 bvc2 软解可用时，把 ≤720p 的 bvc2 档纳入可播集合（AVC 仍优先）。
        val relaxedAvcOnly = avcOnly &&
            ByteVc2Support.isSelectable() &&
            ByteVc2Support.needsIjkSoftDecode() &&
            pool.any { CodecLabels.isBvc2(it.codec) }
        val effectivePool = if (relaxedAvcOnly) {
            pool.filter { it.isAvc || CodecLabels.isBvc2(it.codec) }
        } else {
            pool
        }
        if (effectivePool.isEmpty()) return null
        return StreamLadder(effectivePool).select(
            maxQuality = maxQuality.coerceIn(240, 1080),
            preferAvc = preferAvc,
            avcOnly = avcOnly && !relaxedAvcOnly,
            allowAboveCap = allowAboveCap,
        )
    }

    fun hasCandidate(
        renditions: List<Rendition>,
        maxQuality: Int,
        excludeKeys: Set<String>,
        preferAvc: Boolean = true,
        avcOnly: Boolean = false,
        allowAboveCap: Boolean = true,
    ): Boolean = pick(
        renditions = renditions,
        maxQuality = maxQuality,
        excludeKeys = excludeKeys,
        preferAvc = preferAvc,
        avcOnly = avcOnly,
        allowAboveCap = allowAboveCap,
    ) != null

    /** 下一档为 HEVC/bytevc1 或 bytevc2（VVC）时，优先走 IJK 软解更安全。 */
    fun shouldPreferIjkSoft(next: Rendition): Boolean =
        next.isHevc || CodecLabels.isBvc2(next.codec)

    fun describe(rendition: Rendition): String {
        val q = if (rendition.quality > 0) "${rendition.quality}p" else "auto"
        val codec = rendition.codec.ifBlank { "?" }
        return "$q · $codec"
    }
}
