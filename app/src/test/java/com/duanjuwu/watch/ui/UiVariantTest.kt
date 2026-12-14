package com.duanjuwu.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * UI 档位判定：验证「系统 / 设备 / 屏幕」三维归一化的优先级与边界。
 * 优先级须与资源限定符匹配优先级一致，否则「代码判断」和「系统选布局」会错位。
 */
class UiVariantTest {

    @Test
    fun wearOsAlwaysWins() {
        // 即便屏幕又大又方，WearOS 系统特征优先。
        assertEquals(
            UiVariant.WEAR,
            UiVariant.from(wear = true, round = false, shortSideDp = 700f, smallestWidthDp = 700, uiModeWatch = false),
        )
        assertEquals(
            UiVariant.WEAR,
            UiVariant.from(wear = false, round = true, shortSideDp = 400f, smallestWidthDp = 400, uiModeWatch = true),
        )
    }

    @Test
    fun roundBeatsCompactAndExpanded() {
        // 圆屏优先于尺寸：小圆表不该落到 COMPACT，大圆屏也不该落到 EXPANDED。
        assertEquals(
            UiVariant.ROUND,
            UiVariant.from(wear = false, round = true, shortSideDp = 200f, smallestWidthDp = 200, uiModeWatch = false),
        )
        assertEquals(
            UiVariant.ROUND,
            UiVariant.from(wear = false, round = true, shortSideDp = 700f, smallestWidthDp = 700, uiModeWatch = false),
        )
    }

    @Test
    fun compactIsSmallSquareScreen() {
        assertEquals(
            UiVariant.COMPACT,
            UiVariant.from(wear = false, round = false, shortSideDp = 240f, smallestWidthDp = 240, uiModeWatch = false),
        )
        // 略大于紧凑上界 → 标准档。
        assertEquals(
            UiVariant.STANDARD,
            UiVariant.from(wear = false, round = false, shortSideDp = 241f, smallestWidthDp = 360, uiModeWatch = false),
        )
    }

    @Test
    fun expandedIsLargeScreen() {
        assertEquals(
            UiVariant.EXPANDED,
            UiVariant.from(wear = false, round = false, shortSideDp = 600f, smallestWidthDp = 720, uiModeWatch = false),
        )
        // 横屏手机：短边仍小，sw 未到 600 → 标准档，交回播放器横屏逻辑处理。
        assertEquals(
            UiVariant.STANDARD,
            UiVariant.from(wear = false, round = false, shortSideDp = 360f, smallestWidthDp = 360, uiModeWatch = false),
        )
    }

    @Test
    fun unknownSmallestWidthFallsBackToShortSide() {
        assertEquals(
            UiVariant.EXPANDED,
            UiVariant.from(wear = false, round = false, shortSideDp = 640f, smallestWidthDp = 0, uiModeWatch = false),
        )
    }

    @Test
    fun layoutSuffixMatchesResourceDirs() {
        // 资源优先级 round > uiMode：圆形 WearOS 与圆屏共用 layout-round/。
        assertEquals("round", UiVariant.WEAR.layoutSuffix)
        assertEquals("round", UiVariant.ROUND.layoutSuffix)
        assertEquals("sw600dp", UiVariant.EXPANDED.layoutSuffix)
        // COMPACT / STANDARD 共用默认 layout/，差异由 dimens 承担。
        assertEquals("", UiVariant.COMPACT.layoutSuffix)
        assertEquals("", UiVariant.STANDARD.layoutSuffix)
    }

    @Test
    fun labelsAreStable() {
        assertEquals("wear", UiVariant.WEAR.label)
        assertEquals("round", UiVariant.ROUND.label)
        assertEquals("compact", UiVariant.COMPACT.label)
        assertEquals("expanded", UiVariant.EXPANDED.label)
        assertEquals("standard", UiVariant.STANDARD.label)
    }

    @Test
    fun posterSpansAdaptToVariant() {
        // 大屏更宽 → 多列；手表/圆屏收窄 → 少列，避免海报挤成一条。
        assertEquals(4, UiVariant.EXPANDED.homePosterSpan)
        assertEquals(3, UiVariant.STANDARD.homePosterSpan)
        assertEquals(2, UiVariant.COMPACT.homePosterSpan)
        assertEquals(2, UiVariant.ROUND.homePosterSpan)
        assertEquals(2, UiVariant.WEAR.homePosterSpan)

        assertEquals(3, UiVariant.EXPANDED.waterfallSpan)
        assertEquals(2, UiVariant.STANDARD.waterfallSpan)
        assertEquals(2, UiVariant.COMPACT.waterfallSpan)
        assertEquals(2, UiVariant.ROUND.waterfallSpan)
    }
}
