package com.duanjuwu.watch.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 手表小屏度量与沉浸式辅助（含纯圆盘屏）。 */
object WatchUi {
    fun widthDp(context: Context): Int {
        val metrics = context.resources.displayMetrics
        return (metrics.widthPixels / metrics.density).roundToInt()
    }

    fun heightDp(context: Context): Int {
        val metrics = context.resources.displayMetrics
        return (metrics.heightPixels / metrics.density).roundToInt()
    }

    /**
     * 是否按紧凑手表版式处理。普通手机（含 360dp 宽）不再落进这个分支，
     * 否则会忽略系统栏 inset、边距按手表收紧、系统栏隐藏后底栏被手势条盖住。
     */
    fun isCompactWatch(context: Context): Boolean = DeviceFormDetector.isWatch(context)

    /** 设备形态：手机 / 方屏表 / 圆屏表 / WearOS。 */
    internal fun deviceForm(context: Context): DeviceForm = DeviceFormDetector.of(context)

    /**
     * 自动圆屏检测。仅信任系统 [Configuration.isScreenRound]；
     * **不再**把极小正方屏近似成圆盘——CD12 Max 等方屏大圆角机会被误判，
     * 导致默认边距过大或布局错位。方屏大圆角改走 [needsCornerSafeInset]。
     * 设置里「圆屏适配」仍可强制开/关。
     */
    fun isRoundScreen(context: Context): Boolean {
        val config = context.resources.configuration
        return Build.VERSION.SDK_INT >= 23 && config.isScreenRound
    }

    /**
     * 布局是否按圆屏处理：设置强制开/关优先，否则跟随 [isRoundScreen]。
     */
    fun useRoundLayout(context: Context): Boolean =
        WatchDisplaySettings.load(context).useRoundLayout(isRoundScreen(context))

    /** 小圆屏首页是否需要紧凑排版（避免顶栏和底栏把列表压成 0 高）。 */
    fun useCompactRoundHome(context: Context): Boolean =
        RoundHomeLayoutPolicy.isCompactRound(useRoundLayout(context), heightDp(context))

    /**
     * 普通方屏但大圆角（如 CD12 Max / 华强北方表）：四角仍会裁切 chrome，
     * 不能只靠「圆屏适配」开关。
     */
    fun needsCornerSafeInset(context: Context): Boolean = isCompactWatch(context)

    internal fun preferredInsets(context: Context): WatchDisplayGeometry.PreferredInsets {
        val metrics = context.resources.displayMetrics
        val settings = WatchDisplaySettings.load(context)
        return WatchDisplayGeometry.preferredInsets(
            widthPx = metrics.widthPixels,
            heightPx = metrics.heightPixels,
            platformDensity = context.applicationContext.resources.displayMetrics.density,
            layoutDensity = metrics.density,
            round = settings.useRoundLayout(isRoundScreen(context)),
            compact = needsCornerSafeInset(context),
            horizontalPercent = settings.horizontalPercent,
            verticalPercent = settings.verticalPercent,
        )
    }

    fun edgeInsetPx(context: Context): Int = preferredInsets(context).horizontal

    fun availableWidthDp(context: Context): Int =
        (widthDp(context) - 2 * (edgeInsetPx(context) / context.resources.displayMetrics.density)).roundToInt()
            .coerceAtLeast(1)

    /** 圆屏 / 大圆角方屏侧栏额外内收，避免贴圆弧。 */
    fun sideMeterMarginPx(context: Context): Int {
        val base = edgeInsetPx(context)
        if (WatchDisplaySettings.load(context).horizontalPercent >= 0) return base
        return when {
            useRoundLayout(context) -> (base * 0.85f).roundToInt()
            needsCornerSafeInset(context) -> (base * 0.7f).roundToInt().coerceAtLeast(dp(context, 8f))
            else -> dp(context, 6f)
        }
    }

    fun dp(context: Context, value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics,
        ).roundToInt()
    }

    /**
     * 手表弹窗可用宽度：屏幕宽减去两侧圆角安全边，避免窄面板 + 底栏按钮被裁。
     */
    fun dialogContentWidthPx(context: Context): Int {
        val metrics = context.resources.displayMetrics
        return WatchDialogLayout.contentWidthPx(
            screenWidthPx = metrics.widthPixels,
            edgeInsetPx = edgeInsetPx(context),
            minWidthPx = dp(context, 200f),
        )
    }

    /**
     * 更新说明区最大高度：为标题/元信息/三键预留空间，保证按钮始终可见。
     */
    fun updateNotesMaxHeightPx(context: Context): Int {
        val metrics = context.resources.displayMetrics
        return WatchDialogLayout.notesMaxHeightPx(
            screenHeightPx = metrics.heightPixels,
            reservedPx = dp(context, 220f),
            minHeightPx = dp(context, 72f),
        )
    }

    fun episodeColumns(context: Context): Int {
        val w = widthDp(context)
        val preferred = when {
            w < 280 -> 4
            w < 360 -> 5
            else -> 6
        }
        return preferred.coerceAtMost((availableWidthDp(context) / 43).coerceAtLeast(2))
    }

    /**
     * 统一旋转策略：手表锁竖屏，避免腕姿变化把界面翻过来；手机跟随用户旋转设置。
     * 播放器会用 [PlayerActivity] 自己的横屏逻辑覆盖这里的结果。
     */
    fun applyOrientation(activity: Activity) {
        activity.requestedOrientation = when (deviceForm(activity)) {
            DeviceForm.PHONE -> ActivityInfo.SCREEN_ORIENTATION_USER
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    /**
     * 播放页方向策略：
     * - 已要求横屏 → SENSOR_LANDSCAPE（允许倒装）；
     * - 平板/大屏 → SENSOR_PORTRAIT，明确切回竖屏，不受系统自动旋转开关影响；
     * - 普通手机 → USER（跟随系统旋转）；
     * - 手表 → PORTRAIT。
     */
    internal fun playerOrientation(
        landscapePreferred: Boolean,
        largeScreen: Boolean,
        phone: Boolean,
    ): Int = when {
        landscapePreferred -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        largeScreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        phone -> ActivityInfo.SCREEN_ORIENTATION_USER
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    /**
     * 手机竖屏时把手表版式居中限宽，避免选集网格与播放控件被拉到整屏宽度。
     * 窗口背景与内容同为 @color/bg，两侧留白不会有割裂感；横屏与手表不受影响。
     *
     * [restrict] 为 false（播放页/横屏）或不再满足限宽条件时，必须把曾经限过的
     * 根布局恢复成 MATCH_PARENT，否则平板旋转时（播放页走 onConfigurationChanged
     * 不重建）会一直卡在中间窄栏里，表现为「全屏键没反应、画面只有中间一小块」。
     */
    /** 竖屏限宽上限（dp）；返回 <=0 表示不做限宽，应恢复全宽。纯函数便于单测。 */
    internal fun contentWidthMaxDp(
        smallestWidthDp: Int,
        portrait: Boolean,
        phone: Boolean,
        restrict: Boolean,
    ): Int {
        if (!restrict || !phone || !portrait) return -1
        return when {
            smallestWidthDp >= 600 -> 520
            smallestWidthDp >= 400 -> 400
            else -> -1 // 窄手机本身就是手表尺寸，无需再收
        }
    }

    fun applyContentWidth(activity: Activity, root: View, restrict: Boolean = true) {
        val lp = root.layoutParams ?: return
        val config = activity.resources.configuration
        val maxDp = contentWidthMaxDp(
            smallestWidthDp = config.smallestScreenWidthDp,
            portrait = config.orientation == Configuration.ORIENTATION_PORTRAIT,
            phone = deviceForm(activity) == DeviceForm.PHONE,
            restrict = restrict,
        )
        if (maxDp <= 0) {
            if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT) return
            if (lp is android.widget.FrameLayout.LayoutParams) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.gravity = Gravity.START or Gravity.TOP
            } else {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            }
            root.layoutParams = lp
            return
        }
        val maxPx = dp(activity, maxDp.toFloat())
        if (lp is android.widget.FrameLayout.LayoutParams) {
            if (lp.width == maxPx && lp.gravity == Gravity.CENTER_HORIZONTAL) return
            lp.width = maxPx
            lp.gravity = Gravity.CENTER_HORIZONTAL
        } else {
            if (lp.width == maxPx) return
            lp.width = maxPx
        }
        root.layoutParams = lp
    }

    fun applyImmersive(activity: Activity) {
        val window = activity.window
        // 与 fitsSystemWindows=false 一致：内容可画入系统栏区域，由各页自行 padding。
        // 不使用 FLAG_LAYOUT_NO_LIMITS（会打乱 inset 与刘海避让）。
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    /**
     * 手表安全边距。小屏沉浸式时**忽略** systemBars inset——
     * 系统栏已隐藏，若仍按其高度 padding，底 Tab 会被挤出可视区。
     *
     * @param bottomChromeContentPadding 为 true 时，底栏用与设置页相同的四角几何，
     * 但以 **padding** 内收文字（全宽底色保留，避免 margin 挤成悬浮灰条）。
     * 显示设置保存钮等仍默认 false（整钮 margin 内收）。
     * @param topScale 顶部安全边的收紧系数（0..1）。首页内容多、上下留白显得空，
     * 传小于 1 的值收紧。2.22.2-beta 起该系数**同时**作用于顶栏/底栏的自动下限
     * （`barVerticalInset` 的 13% 短边）与圆角左右内收——旧版只缩放 preferred.top，
     * 会被自动下限顶回去，结果「改了没效果」。
     * @param bottomScale 底部安全边的收紧系数，含义同 [topScale]。
     */
    fun applySafePadding(
        view: View,
        topChrome: View? = null,
        bottomChrome: View? = null,
        bottomChromeContentPadding: Boolean = false,
        topScale: Float = 1f,
        bottomScale: Float = 1f,
    ) {
        fun apply(insets: WindowInsetsCompat?) {
            val context = view.context
            val preferred = preferredInsets(context)
            val compact = isCompactWatch(context)
            val wear = deviceForm(context) == DeviceForm.WEAR_OS
            // 手表隐藏系统栏，但 WearOS 3+ 底部还有手势条；不避让会被底 Tab 盖住。
            val types = WindowInsetsCompat.Type.displayCutout() or
                if (compact && !wear) 0 else WindowInsetsCompat.Type.systemBars()
            val system = insets?.getInsets(types) ?: Insets.NONE
            // 手势区只取底部：左右边缘也有手势检测区域，整圈套用会把圆表内容挤窄。
            val gesture = if (wear) {
                insets?.getInsets(WindowInsetsCompat.Type.systemGestures()) ?: Insets.NONE
            } else {
                Insets.NONE
            }
            val left = max(preferred.horizontal, system.left)
            val right = max(preferred.horizontal, system.right)
            var top = (max(preferred.top, system.top) * topScale.coerceIn(0f, 1f)).roundToInt()
            var bottom = (max(preferred.vertical, maxOf(system.bottom, gesture.bottom)) *
                bottomScale.coerceIn(0f, 1f)).roundToInt()
            if (topChrome != null || bottomChrome != null) {
                val settings = WatchDisplaySettings.load(context)
                // Resource metrics may exclude the hidden navigation bar, making a square watch look tall or wide.
                val size = windowSize(context)
                val round = settings.useRoundLayout(isRoundScreen(context))
                val shortEdge = min(size.x, size.y)
                val fallback = WatchDisplayGeometry.fallbackCornerRadius(
                    size.x, size.y, round, compact,
                )
                if (topChrome != null) {
                    val reported = roundedCornerRadius(insets, RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT)
                    val radius = if (round || reported == 0) fallback else reported
                    top = applyBarInsets(
                        topChrome, top, left, right, shortEdge, radius, settings,
                        scale = topScale,
                        // 系统真实上报了圆角就必须严格按几何来，不允许为了多显示内容而冒险。
                        strict = round || reported > 0,
                    )
                }
                if (bottomChrome != null) {
                    val reported = roundedCornerRadius(insets, RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT)
                    val radius = if (round || reported == 0) fallback else reported
                    bottom = applyBarInsets(
                        bottomChrome,
                        bottom,
                        left,
                        right,
                        shortEdge,
                        radius,
                        settings,
                        useContentPadding = bottomChromeContentPadding,
                        scale = bottomScale,
                        strict = round || reported > 0,
                    )
                }
            }
            view.setPadding(left, top, right, bottom)
        }
        apply(ViewCompat.getRootWindowInsets(view))
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            apply(insets)
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    private fun windowSize(context: Context): Point {
        val windows = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) {
            val bounds = windows.currentWindowMetrics.bounds
            return Point(bounds.width(), bounds.height())
        }
        @Suppress("DEPRECATION")
        return Point().also { windows.defaultDisplay.getRealSize(it) }
    }

    private fun roundedCornerRadius(insets: WindowInsetsCompat?, first: Int, second: Int): Int {
        if (Build.VERSION.SDK_INT < 31) return 0
        val window = insets?.toWindowInsets() ?: return 0
        return maxOf(window.getRoundedCorner(first)?.radius ?: 0, window.getRoundedCorner(second)?.radius ?: 0)
    }

    private fun applyBarInsets(
        bar: View,
        vertical: Int,
        left: Int,
        right: Int,
        shortEdge: Int,
        radius: Int,
        settings: WatchDisplaySettings,
        useContentPadding: Boolean = false,
        scale: Float = 1f,
        strict: Boolean = true,
    ): Int {
        val s = scale.coerceIn(0f, 1f)
        // 自动下限（13% 短边 / 30% 圆角半径）同样吃收紧系数：
        // 旧版只缩放传入的 vertical，下限会把顶/底栏重新推回原位，等于没改。
        val base = WatchDisplayGeometry.barVerticalInset(
            vertical, shortEdge, radius, settings.verticalPercent < 0,
        )
        val safeVertical = if (strict) base else (base * s).roundToInt().coerceAtLeast(dp(bar.context, 8f))
        val params = bar.layoutParams as? ViewGroup.MarginLayoutParams ?: return safeVertical
        // 收紧时把「假想圆角半径」按同一系数缩放：cornerSideInset 对 r/v 是齐次的，
        // 这样顶/底栏在假想圆弧里的相对位置不变，左右内收同步收窄（内容区反而变宽），
        // 而不会出现「上下收一点、左右被圆角挤成两条窄栏」。
        // 仅在系统未上报真实圆角（非 strict）时启用，真实圆角一律严格按几何来。
        val effectiveRadius = if (strict) radius else (radius * s).roundToInt()
        val arcInset = WatchDisplayGeometry.cornerSideInset(effectiveRadius, safeVertical)
        val side = if (settings.horizontalPercent < 0 && arcInset > 0) arcInset + dp(bar.context, 2f) else 0
        val extra = (side - left).coerceAtLeast(0)
        val extraRight = (side - right).coerceAtLeast(0)
        if (useContentPadding) {
            // 全宽底色 + 内容内收：清 margin，避免悬浮灰条；左右用与设置页相同的侧向安全量
            if (params.leftMargin != 0 || params.rightMargin != 0) {
                params.leftMargin = 0
                params.rightMargin = 0
                bar.layoutParams = params
            }
            if (bar.paddingLeft != extra || bar.paddingRight != extraRight) {
                bar.setPadding(extra, bar.paddingTop, extraRight, bar.paddingBottom)
            }
        } else {
            if (params.leftMargin != extra || params.rightMargin != extraRight) {
                params.leftMargin = extra
                params.rightMargin = extraRight
                bar.layoutParams = params
            }
        }
        return safeVertical
    }
}
