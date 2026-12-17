package com.duanjuwu.watch.data

/**
 * 瀑布流「阶梯排列」：封面高度不再按剧集 id 随机分档（容易两列恰好齐平），
 * 而是按海报在列表中的序号沿固定阶梯序列取四档高度：
 * 左列逐张升高、右列逐张降低，两列反向错开形成台阶，循环一轮后再从头阶梯。
 */
object WaterfallStagger {
    /** 四档封面高度（dp）：低 → 中低 → 中高 → 高，相邻档差 24dp。 */
    val HEIGHTS_DP = intArrayOf(144, 168, 192, 216)

    /**
     * 8 项阶梯周期：偶数位（两列时的左列）档位 0→1→2→3 逐级升高，
     * 奇数位（右列）档位 3→2→1→0 逐级降低，左右列反向错落成阶梯。
     */
    private val LADDER = intArrayOf(0, 3, 1, 2, 2, 1, 3, 0)

    /** 第 [ordinal] 张海报（从 0 起）的档位索引 0..3；负值按首档处理。 */
    fun levelAt(ordinal: Int): Int {
        if (ordinal < 0) return 0
        return LADDER[ordinal % LADDER.size]
    }

    /** 第 [ordinal] 张海报的封面高度（dp）。 */
    fun heightDp(ordinal: Int): Int = HEIGHTS_DP[levelAt(ordinal)]
}
