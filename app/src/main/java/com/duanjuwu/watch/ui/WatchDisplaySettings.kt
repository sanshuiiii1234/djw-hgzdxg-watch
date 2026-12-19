package com.duanjuwu.watch.ui

import android.content.Context
import android.content.res.Configuration
import android.util.DisplayMetrics
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/** App-only display preferences. Read before Activity resources and views are created. */
internal data class WatchDisplaySettings(
    val scalePercent: Int = 100,
    val textPercent: Int = 100,
    val horizontalPercent: Int = AUTO_MARGIN,
    val verticalPercent: Int = AUTO_MARGIN,
    val shape: Shape = Shape.AUTO,
    /** 页面切换时的平移 / 缩放过渡。关掉后直接切换，省电也更快。 */
    val transitions: Boolean = true,
    /** 退出时退到后台而不是结束进程，再点图标直接回到原页面。 */
    val keepAlive: Boolean = true,
) {
    enum class Shape { AUTO, ROUND, RECTANGLE }

    fun useRoundLayout(systemRound: Boolean): Boolean = when (shape) {
        Shape.AUTO -> systemRound
        Shape.ROUND -> true
        Shape.RECTANGLE -> false
    }

    fun withDisplayResources(context: Context): Context {
        if (scalePercent == 100 && textPercent == 100) return context
        val metrics = context.resources.displayMetrics
        // 必须从当前 configuration 派生，不能用空的 Configuration()：
        // 否则手动缩放后 round/uiMode/orientation/smallestWidthDp 全部丢失，
        // 圆屏识别失效、UiVariant 判定与资源限定符选择错乱（多套 UI 会选错档）。
        val configuration = Configuration(context.resources.configuration).apply {
            if (scalePercent != 100) {
                densityDpi = effectiveDensity(metrics.densityDpi, min(metrics.widthPixels, metrics.heightPixels))
            }
            fontScale = context.resources.configuration.fontScale * textPercent / 100f
        }
        return context.createConfigurationContext(configuration)
    }

    fun effectiveDensity(stockDensity: Int, shortSidePx: Int): Int {
        val requested = (stockDensity * (scalePercent / 100f)).roundToInt().coerceAtLeast(1)
        if (shortSidePx <= 0 || requested <= stockDensity) return requested
        // Do not narrow the app's layout below 192dp, or below an already narrower device.
        val layoutLimit = shortSidePx * DisplayMetrics.DENSITY_DEFAULT / 192
        return min(requested, maxOf(stockDensity, layoutLimit))
    }

    fun save(context: Context) {
        preferences(context).edit()
            .putInt(SCALE, scalePercent)
            .putInt(TEXT, textPercent)
            .putInt(HORIZONTAL, horizontalPercent)
            .putInt(VERTICAL, verticalPercent)
            .putString(SHAPE, shape.name)
            .putBoolean(TRANSITIONS, transitions)
            .putBoolean(KEEP_ALIVE, keepAlive)
            .apply()
    }

    companion object {
        const val MIN_SCALE = 80
        const val MAX_SCALE = 145
        const val MIN_TEXT = 85
        const val MAX_TEXT = 135
        const val AUTO_MARGIN = -1
        const val MAX_MARGIN = 20
        const val SIZE_STEP = 5

        fun maximumScalePercent(stockDensity: Int, shortSidePx: Int): Int {
            if (stockDensity <= 0 || shortSidePx <= 0) return MAX_SCALE
            val limit = maxOf(stockDensity, shortSidePx * DisplayMetrics.DENSITY_DEFAULT / 192)
            return (MAX_SCALE downTo 100 step SIZE_STEP).first { percent ->
                (stockDensity * (percent / 100f)).roundToInt() <= limit
            }
        }

        private const val SCALE = "scale"
        private const val TEXT = "text"
        private const val HORIZONTAL = "horizontal"
        private const val VERTICAL = "vertical"
        private const val SHAPE = "shape"
        private const val TRANSITIONS = "transitions"
        private const val KEEP_ALIVE = "keep_alive"

        private fun preferences(context: Context) =
            context.getSharedPreferences("watch_display", Context.MODE_PRIVATE)

        fun load(context: Context): WatchDisplaySettings {
            // 偏好 XML 若被写坏（存储不足 / 升级中断 / 旧版本遗留），getSharedPreferences 会抛
            // RuntimeException，且之后每次调用都继续抛：旧实现会让所有版本（含降级回来的旧版）
            // 都在 attachBaseContext 阶段起不来，只有卸载重装才能恢复。这里发现损坏就删文件回默认。
            val prefs = try {
                preferences(context)
            } catch (_: Throwable) {
                resetBrokenPreferences(context)
                return WatchDisplaySettings()
            }
            return try {
                WatchDisplaySettings(
                    scalePercent = prefs.getInt(SCALE, 100).coerceIn(MIN_SCALE, MAX_SCALE),
                    textPercent = prefs.getInt(TEXT, 100).coerceIn(MIN_TEXT, MAX_TEXT),
                    horizontalPercent = prefs.getInt(HORIZONTAL, AUTO_MARGIN).coerceIn(AUTO_MARGIN, MAX_MARGIN),
                    verticalPercent = prefs.getInt(VERTICAL, AUTO_MARGIN).coerceIn(AUTO_MARGIN, MAX_MARGIN),
                    shape = Shape.entries.firstOrNull { it.name == prefs.getString(SHAPE, null) } ?: Shape.AUTO,
                    transitions = prefs.getBoolean(TRANSITIONS, true),
                    keepAlive = prefs.getBoolean(KEEP_ALIVE, true),
                )
            } catch (_: Throwable) {
                resetBrokenPreferences(context)
                WatchDisplaySettings()
            }
        }

        /** 删除损坏的 SharedPreferences 文件，让下次读取重建为空文件。 */
        private fun resetBrokenPreferences(context: Context) {
            runCatching {
                val dir = File(context.applicationContext.dataDir, "shared_prefs")
                File(dir, "watch_display.xml").delete()
                File(dir, "watch_display.xml.bak").delete()
            }
        }

        /** Preserve the old round-screen switch the first time the new settings are used. */
        fun migrateShape(context: Context, oldRound: Boolean?) {
            if (oldRound == null) return
            runCatching {
                val prefs = preferences(context)
                if (!prefs.contains(SHAPE)) {
                    val shape = if (oldRound) Shape.ROUND else Shape.RECTANGLE
                    prefs.edit().putString(SHAPE, shape.name).apply()
                }
            }
        }
    }
}
