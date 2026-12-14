package com.duanjuwu.watch.ui

import android.content.Context
import android.content.res.Configuration
import kotlin.math.min

/**
 * UI 档位：把「系统 / 设备 / 屏幕」三维归一成一个稳定的档位，供布局与代码共用。
 *
 * 分档原则（与 res 资源限定符一一对应，保证「代码判断」和「系统选布局」结论一致）：
 * - [WEAR]：WearOS 系统（layout-watch / uiMode=watch），系统手表，触控区最小、信息最简。
 * - [ROUND]：非 WearOS 但圆屏（layout-round），如圆屏 Android 表。
 * - [COMPACT]：小屏方表 / 超小方屏（values-w192dp 档，短边 ≤ 240dp 且接近正方）。
 * - [EXPANDED]：大屏（layout-sw600dp），平板 / 折叠屏展开 / 大屏横屏。
 * - [STANDARD]：普通手机竖屏（默认布局），基线档。
 *
 * 该对象只做判定，不含任何 Android View 依赖，[fromGeometry] 为纯函数便于 JVM 单测。
 */
internal enum class UiVariant {
    WEAR, ROUND, COMPACT, EXPANDED, STANDARD,
    ;

    /**
     * 该档位对应的布局资源目录限定符，空串表示默认 layout/。
     *
     * 与 res/ 目录严格对应（限定符必须是 Android 合法的）：
     * - WEAR     → layout-round/（资源优先级 round > uiMode，圆形 WearOS 表由 round 布局承接；方形 WearOS 走默认）
     * - ROUND    → layout-round/（isScreenRound）
     * - COMPACT  → 默认 layout/（小方屏与标准共用骨架，差异交给 values-w192dp / values-w240dp dimens）
     * - EXPANDED → layout-sw600dp/（最小宽度 ≥600dp）
     * - STANDARD → 默认 layout/
     */
    val layoutSuffix: String get() = when (this) {
        WEAR, ROUND -> "round"
        COMPACT, STANDARD -> ""
        EXPANDED -> "sw600dp"
    }

    /** 诊断/日志用稳定标签。 */
    val label: String get() = name.lowercase()

    /** 首页推荐网格列数：大屏更宽多列，紧凑/圆屏收窄避免海报过小。 */
    val homePosterSpan: Int get() = when (this) {
        EXPANDED -> 4
        STANDARD -> 3
        COMPACT, ROUND, WEAR -> 2
    }

    /** 收藏/历史双列瀑布列数：大屏 3 列，其余 2 列。 */
    val waterfallSpan: Int get() = when (this) {
        EXPANDED -> 3
        else -> 2
    }

    companion object {
        /** 小屏方表短边上界（dp）：与 values-w192dp 档衔接。 */
        const val COMPACT_MAX_SHORT_DP = 240
        /** 大屏下界（dp）：与 layout-sw600dp 对齐。 */
        const val EXPANDED_MIN_SMALL_WIDTH_DP = 600

        fun of(context: Context): UiVariant {
            val app = context.applicationContext
            val config = app.resources.configuration
            val metrics = app.resources.displayMetrics
            return from(
                wear = DeviceFormDetector.isWearOs(context),
                round = config.isScreenRoundCompat(),
                shortSideDp = min(metrics.widthPixels, metrics.heightPixels) / metrics.density.coerceAtLeast(0.01f),
                smallestWidthDp = config.smallestScreenWidthDp,
                uiModeWatch = config.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_WATCH,
            )
        }

        /**
         * 纯函数判定，优先级与资源限定符匹配优先级一致：
         * WearOS（系统特征/uiMode）> 圆屏 > 紧凑小方屏 > 大屏 > 标准。
         *
         * [smallestWidthDp] 为 0 时表示未知，回退用 [shortSideDp] 判断大屏，
         * 避免 JVM 单测构造 Configuration 困难。
         */
        fun from(
            wear: Boolean,
            round: Boolean,
            shortSideDp: Float,
            smallestWidthDp: Int,
            uiModeWatch: Boolean,
        ): UiVariant = when {
            wear || uiModeWatch -> WEAR
            round -> ROUND
            shortSideDp <= COMPACT_MAX_SHORT_DP -> COMPACT
            (if (smallestWidthDp > 0) smallestWidthDp else shortSideDp.toInt()) >= EXPANDED_MIN_SMALL_WIDTH_DP -> EXPANDED
            else -> STANDARD
        }
    }
}

private fun Configuration.isScreenRoundCompat(): Boolean =
    android.os.Build.VERSION.SDK_INT >= 23 && isScreenRound
