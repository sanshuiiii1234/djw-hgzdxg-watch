package com.duanjuwu.watch.data

/**
 * 首页/库页海报排列样式：
 * - [LIST]：单列列表（封面 + 标题/简介）；
 * - [GRID]：对齐宫格（所有封面同高、标题固定占两行，行列严格对齐）；
 * - [WATERFALL]：错落瀑布流（封面三档不等高，左右两列自然错落）。
 */
enum class LibraryLayoutStyle(val storageValue: String) {
    LIST("list"),
    GRID("grid"),
    WATERFALL("waterfall"),
    ;

    companion object {
        /** 解析持久化字符串；无法识别返回 null，由调用方按旧布尔键回落。 */
        fun parse(raw: String?): LibraryLayoutStyle? =
            entries.firstOrNull { it.storageValue == raw?.trim()?.lowercase() }
    }
}
