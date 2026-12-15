package com.duanjuwu.watch.data

/**
 * 下载分段规划（纯逻辑，便于 JVM 单测）。
 *
 * 背景：镜像单连接会被限速（实测手表上仅 24 KB/s），但 GitHub 代理镜像支持
 * HTTP Range（206 Partial Content）。把安装包按字节切成 N 段、分摊到多条镜像
 * 同时下载，速度可以叠加，最后按序拼回整包再校验 SHA-256。
 */
internal object DownloadSegments {
    /** 最多切几段（4 段 ≈ 每条镜像 2 连接，避免把弱网手表打满）。 */
    const val MAX_SEGMENTS = 4

    /** 每段最小字节数：太小的文件分段收益低、开销高。 */
    const val MIN_SEGMENT_BYTES = 1024L * 1024L

    /** 小于该大小不分段，走原来的单连接竞速。 */
    const val MIN_TOTAL_BYTES = 2L * 1024L * 1024L

    data class Segment(
        val index: Int,
        val start: Long,
        val endInclusive: Long,
    ) {
        val length: Long get() = endInclusive - start + 1L
    }

    /**
     * 把 [totalBytes] 均匀切成若干段，首尾相接、无空隙无重叠。
     * 文件太小 / 总长未知（≤0）或只能切 1 段时返回 null，表示不分段。
     */
    fun plan(totalBytes: Long, maxSegments: Int = MAX_SEGMENTS): List<Segment>? {
        if (totalBytes < MIN_TOTAL_BYTES) return null
        val bySize = (totalBytes / MIN_SEGMENT_BYTES).toInt().coerceAtLeast(1)
        val count = minOf(maxSegments, bySize).coerceAtLeast(1)
        if (count <= 1) return null
        val base = totalBytes / count
        val remainder = totalBytes % count
        var cursor = 0L
        return (0 until count).map { i ->
            val len = base + if (i < remainder) 1L else 0L
            val seg = Segment(i, cursor, cursor + len - 1L)
            cursor += len
            seg
        }
    }

    /**
     * 校验 206 响应的 `Content-Range: bytes start-end/total` 是否恰好覆盖本段。
     * 格式不对、总长不符或区间错位都返回 false（调用方换源重试）。
     */
    fun contentRangeMatches(
        header: String?,
        start: Long,
        endInclusive: Long,
        totalBytes: Long,
    ): Boolean {
        val value = header?.trim() ?: return false
        val match = CONTENT_RANGE.find(value) ?: return false
        val gotStart = match.groupValues[1].toLongOrNull() ?: return false
        val gotEnd = match.groupValues[2].toLongOrNull() ?: return false
        val gotTotal = match.groupValues[3].toLongOrNull() ?: return false
        return gotStart == start && gotEnd == endInclusive && gotTotal == totalBytes
    }

    private val CONTENT_RANGE = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+)$", RegexOption.IGNORE_CASE)
}
