package com.duanjuwu.watch.data

/**
 * 刷剧（沉浸式短剧流）的剧单队列纯逻辑。
 *
 * 剧单只保存 seriesId 字符串列表（详情/标题在切换时按需拉取），
 * 只做「剧单 → 索引移动 → 取当前剧 id」的确定性变换，不碰网络、不碰播放器状态，
 * 便于 JVM 单测锁定边界语义（首部、末部、空队列、非法索引）。
 *
 * 约定：上滑看下一部（索引 +1，到末部**循环回首部**，符合抖音式无限刷），
 * 下滑看上一部（索引 -1，到首部**停在首部**，避免误触从末尾跳走）。
 */
object SwipeQueue {
    /**
     * 由推荐流的 seriesId 构造剧单。过滤掉空白 id，避免起播时空 seriesId。
     * 最多取 [limit] 部，控制一次刷剧的起播准备开销；id 去重保持首次出现顺序。
     */
    fun sanitize(ids: List<String>, limit: Int = 30): List<String> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>()
        return ids.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { seen.add(it) }
            .take(limit)
            .toList()
    }

    /** 归一化索引到 [0, size)；空队列返回 -1，供调用方判定"无剧可刷"。 */
    fun normalize(index: Int, size: Int): Int = if (size <= 0) -1 else index.floorMod(size)

    /** 下一部索引：末部循环回首部。 */
    fun nextIndex(index: Int, size: Int): Int {
        if (size <= 0) return -1
        return (normalize(index, size) + 1) % size
    }

    /**
     * 上一部索引：首部停住（不循环到末部）。
     * 这样从首部下滑不会突然跳到最后一部，手感更符合预期。
     */
    fun previousIndex(index: Int, size: Int): Int {
        if (size <= 0) return -1
        return (normalize(index, size) - 1).coerceAtLeast(0)
    }

    /** 取指定索引的剧 id；越界返回 null。 */
    fun at(queue: List<String>, index: Int): String? =
        if (index in queue.indices) queue[index] else null
}

/** Int.floorMod 的薄封装，避免为负索引手写取模。 */
private fun Int.floorMod(other: Int): Int = ((this % other) + other) % other
