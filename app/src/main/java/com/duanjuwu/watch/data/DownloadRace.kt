package com.duanjuwu.watch.data

import java.util.concurrent.atomic.AtomicInteger

/**
 * 多条下载线路并发竞速的纯逻辑。
 *
 * 只负责「谁先拿到第一块数据谁就是本轮胜者」：
 * - 每条候选线路同时发起请求，读到第一块响应体后调用 [tryWin]；
 * - 只有第一条线路能赢（CAS），其余线路全部落败并被上层取消连接；
 * - 落败线路随时可凭 [isLost] 判断自己已被淘汰，不再回调进度。
 *
 * 抽出来便于 JVM 单测锚定竞态语义。
 */
internal class DownloadRace {
    private val winner = AtomicInteger(-1)

    /** 尝试成为本轮胜者；只有第一个成功。 */
    fun tryWin(index: Int): Boolean = winner.compareAndSet(-1, index)

    /** 当前胜者下标；尚未产生返回 -1。 */
    fun winnerIndex(): Int = winner.get()

    fun isWinner(index: Int): Boolean = winner.get() == index

    /** 已有其它线路获胜，当前线路是否已被淘汰。 */
    fun isLost(index: Int): Boolean {
        val w = winner.get()
        return w >= 0 && w != index
    }
}
