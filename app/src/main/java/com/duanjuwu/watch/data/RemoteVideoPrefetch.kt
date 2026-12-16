// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import java.io.Closeable

/**
 * 视频头预取缓存：后台提前对下一集/刷剧下一部的加密流做 prepare + warm，
 * 把加密头与首包字节留在本地。切集起播时命中即跳过这一次 HTTP Range 探测（首帧来得更早），
 * 未命中回落原路径，不更糟。
 *
 * 值类型用 [Closeable]（[com.duanjuwu.watch.upstream.RemoteVideo] 正是 Closeable），
 * 便于 JVM 单测注入假对象验证缓存逻辑，无需联网。
 *
 * 所有权：RemoteVideo 持有 OkHttp 连接与解密上下文，且播放器 release 会 close 它。故缓存命中用
 * [take] —— 取出即从缓存移除，把 close 责任交给播放器；绝不返回仍被缓存引用的对象，避免
 * 「已关闭对象被再次启用」。切剧/换频道/退后台用 [clear] 主动关闭并清理。
 *
 * key 绑定 url（解密流 url 唯一）。带 TTL 防止视频地址过期，带容量上限防内存膨胀。
 */
class RemoteVideoPrefetch(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    data class Entry(val video: Closeable, val storedAtMs: Long)

    /** 插入顺序，最近存入的在末尾。 */
    private val entries = LinkedHashMap<String, Entry>()

    @Volatile
    var enabled: Boolean = true

    /** 存入一条已 prepare 的远程视频；同 url 覆盖。空白 key 不入。 */
    @Synchronized
    fun store(url: String, video: Closeable) {
        if (!enabled || url.isBlank() || capacity <= 0) return
        pruneExpiredLocked()
        // 同 url 覆盖：先关闭旧对象，避免连接/解密上下文泄漏
        entries.remove(url)?.let { runCatching { it.video.close() } }
        entries[url] = Entry(video, nowMs())
        while (entries.size > capacity) {
            val oldest = entries.entries.iterator().next()
            runCatching { oldest.value.video.close() }
            entries.remove(oldest.key)
        }
    }

    /**
     * 命中并转移所有权：返回后调用方负责 close；缓存不再持有。
     * 过期条目在这里就地关闭并不命中。
     */
    @Synchronized
    fun take(url: String): Closeable? {
        if (url.isBlank()) return null
        val entry = entries.remove(url) ?: return null
        if (!isFreshLocked(entry)) {
            runCatching { entry.video.close() }
            return null
        }
        return entry.video
    }

    /** 只看是否命中（不消费），用于预取阶段避免重复 prepare 同一 url。 */
    @Synchronized
    fun has(url: String): Boolean {
        if (url.isBlank()) return false
        val entry = entries[url] ?: return false
        if (!isFreshLocked(entry)) {
            entries.remove(url)
            runCatching { entry.video.close() }
            return false
        }
        return true
    }

    /** 丢弃并关闭全部（切剧/换频道/退后台）。 */
    @Synchronized
    fun clear() {
        entries.values.forEach { runCatching { it.video.close() } }
        entries.clear()
    }

    /** 丢弃单个 url（切走某集时）。 */
    @Synchronized
    fun discard(url: String) {
        val entry = entries.remove(url) ?: return
        runCatching { entry.video.close() }
    }

    @Synchronized
    fun size(): Int = entries.size

    private fun isFreshLocked(entry: Entry): Boolean =
        nowMs() - entry.storedAtMs in 0..TTL_MS

    private fun pruneExpiredLocked() {
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            val e = it.next().value
            if (!isFreshLocked(e)) {
                runCatching { e.video.close() }
                it.remove()
            }
        }
    }

    companion object {
        /** 视频地址有时效性， TTL 内复用。 */
        const val TTL_MS = 3 * 60 * 1000L
        /** 同时缓存的预热视频条数；刷剧快速连滑时前后各一。 */
        const val DEFAULT_CAPACITY = 4
    }
}
