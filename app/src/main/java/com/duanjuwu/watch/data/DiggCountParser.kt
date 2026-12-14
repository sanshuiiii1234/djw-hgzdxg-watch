// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.json.JSONObject

/**
 * 剧集点赞数解析。
 *
 * 红果不同端点对「赞」的字段名不一致（推荐流、榜单、详情各写各的），
 * 这里按优先级逐个试，拿不到就返回 0（UI 显示「点赞」而不是假数字）。
 */
object DiggCountParser {

    private val DIRECT_KEYS = listOf(
        "digg_count",
        "diggCount",
        "digg_cnt",
        "diggCnt",
        "like_count",
        "likeCount",
        "like_cnt",
        "praise_count",
        "praiseCount",
        "thumb_count",
        "thumbCount",
        "up_count",
        "upCount",
    )

    private val NESTED_KEYS = listOf(
        "series_data",
        "book_data",
        "video_detail",
        "key_metrics",
        "stat_info",
    )

    fun parse(node: JSONObject): Long {
        for (key in DIRECT_KEYS) {
            val n = positiveLong(node, key)
            if (n > 0L) return n
        }
        for (nested in NESTED_KEYS) {
            val parent = node.optJSONObject(nested) ?: continue
            for (key in DIRECT_KEYS) {
                val n = positiveLong(parent, key)
                if (n > 0L) return n
            }
        }
        return 0L
    }

    /** 「1.2万点赞」「3567赞」这类文案兜底；解析不出返回 0。 */
    fun parseLabel(text: String): Long {
        val cleaned = text.trim()
            .removeSuffix("点赞")
            .removeSuffix("赞")
            .trim()
        val match = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([万亿]?)").find(cleaned) ?: return 0L
        val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val unit = when (match.groupValues[2]) {
            "万" -> 10_000.0
            "亿" -> 100_000_000.0
            else -> 1.0
        }
        return (value * unit).toLong().coerceAtLeast(0L)
    }

    private fun positiveLong(node: JSONObject, key: String): Long {
        if (!node.has(key)) return 0L
        return when (val raw = node.opt(key)) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull() ?: 0L
            else -> 0L
        }.coerceAtLeast(0L)
    }
}
