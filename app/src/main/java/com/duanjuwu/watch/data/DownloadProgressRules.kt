package com.duanjuwu.watch.data

/**
 * 下载进度状态机的纯规则，便于 JVM 单测锚定。
 *
 * 历史 bug：进度用 `maxOf(raw, cur.percent)` 做"只增不减"保护，结果换线路时
 * 下载器回传的 0 被吞掉，线路 1 下到近 100% 失败后切线路 2/3，进度永远停在
 * 历史最高值 —— 出现"进度 100% 却仍在连接下载线路 3/4、速度还在变化"的假象。
 *
 * 正确语义：
 * - 同一线路内进度单调递增（下载器本身保证），无需额外 clamp 保护；
 * - 换线路必须诚实归零，再从新线路重新累计；
 * - DOWNLOADING 阶段最多展示到 99%，只有真正下完（SUCCEEDED）才允许 100%。
 */
object DownloadProgressRules {

    /** 归一到 0..100。 */
    fun clampPercent(raw: Int): Int = raw.coerceIn(0, 100)

    /**
     * 是否切换到了新线路。
     *
     * 并发竞速后线路可能出现「先 2 后 1」的回退顺序（2 号线路胜出但中途失败，
     * 剩下的 1 号重新竞速胜出），所以只要线号变化且非初始 0 就算换线，不能只认递增。
     */
    fun isNewLine(previousAttempt: Int, newAttempt: Int): Boolean =
        newAttempt > 0 && newAttempt != previousAttempt

    /**
     * 换线路后应呈现的进度：诚实回到 0；同一线路内按 [raw] 归一。
     * 不做 maxOf —— 那是历史 bug 的根因。
     */
    fun percentAfterStage(isNewLine: Boolean, raw: Int): Int =
        if (isNewLine) 0 else clampPercent(raw)

    /**
     * 展示用进度：未完成时最多 99%，完成才给 100%。
     * 避免"连接/重试阶段仍显示 100%"的自相矛盾。
     */
    fun displayPercent(raw: Int, completed: Boolean): Int =
        if (completed) 100 else clampPercent(raw).coerceAtMost(99)
}
