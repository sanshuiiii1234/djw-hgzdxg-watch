// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.res.ColorStateList
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.EdgeEffect
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 玻璃质感前景：让界面文字与图标在玻璃/照片背景上统一成「白色半透明」。
 *
 * 两个独立开关（2.22.3-beta 起拆开）：
 *  1. **磨砂白化**（[applyFrosted]）—— 只要切到透明玻璃风格就生效，**不再要求必须选照片**。
 *     所有 TextView 文字、TextView 的 compound 图标、ImageView 里的矢量图标
 *     统一换成白色半透明，层级靠原色明度映射成不同 alpha 保留。
 *     照片类 ImageView（Coil 加载出来的 BitmapDrawable）不动，避免封面/头像被染白。
 *  2. **描边**（[apply]）—— 仍由「玻璃描边字」开关 + 是否有照片决定，
 *     用 setShadowLayer 画外圈暗描边，保证白字在任意照片上都读得清。
 *
 * 原始颜色/阴影记在 WeakHashMap 里，关闭时完整还原；重复施加幂等。
 * 跳过 EditText（输入框有光标/选区，改色会影响编辑）。
 *
 * 颜色与描边由纯函数 [frostedColor] / [strokeRadiusPx] / [strokeColor] 计算，便于 JVM 单测。
 */
object GlassForeground {
    private data class Shadow(val radius: Float, val dx: Float, val dy: Float, val color: Int)
    private data class TextLook(
        val colors: ColorStateList?,
        val color: Int,
        val drawableTint: ColorStateList?,
        val compoundAccent: Boolean,
    )
    private data class ImageLook(val tint: ColorStateList?, val accent: Boolean)
    private data class ControlLook(
        val progress: ColorStateList?,
        val thumb: ColorStateList?,
        val secondary: ColorStateList?,
        val track: ColorStateList?,
        val button: ColorStateList?,
    )

    private val originals = WeakHashMap<TextView, Shadow>()
    private val originalText = WeakHashMap<TextView, TextLook>()
    private val originalImage = WeakHashMap<ImageView, ImageLook>()
    private val originalControls = WeakHashMap<View, ControlLook>()
    /** 2.22.25-beta：转圈加载圈的原始 indeterminateTint，切回原生时精确还原。 */
    private val originalSpinners = WeakHashMap<ProgressBar, ColorStateList?>()

    /** 已挂过「子项挂载即补色」的 RecyclerView，避免重复注册监听。 */
    private val hookedLists = WeakHashMap<RecyclerView, Boolean>()

    /** 白色半透明的 alpha 下限/上限：太淡在照片上读不清，太实就失去玻璃感。 */
    private const val FROSTED_ALPHA_MIN = 0.60f
    private const val FROSTED_ALPHA_MAX = 0.95f

    /**
     * 金黄前景映射成的**中性灰**（三通道相等）。
     *
     * 2.22.13-beta：用户要求「所有黄色图标文字改为灰色半透明，滑块同理」。
     * 2.22.8 曾整体转灰被纠偏成白色，这次只针对**金黄强调色**去色相，
     * 白色/灰色前景仍走白色半透明，互不干扰。
     *
     * [FROSTED_GRAY_RGB] 是铺满三通道的 ARGB 低 24 位——单写 `0xB8` 只有蓝通道，
     * 会得到偏蓝的怪色。
     */
    private const val FROSTED_GRAY = 0xB8
    private const val FROSTED_GRAY_RGB = 0x00B8B8B8

    /** 控件（滑块/开关/单选圈）去金黄后的灰色半透明：开启/进度态与未开启态。 */
    private const val CONTROL_ON = 0xE6D2D2D2.toInt()
    private const val CONTROL_OFF = 0x809A9A9A.toInt()
    private const val CONTROL_TRACK_ON = 0x99D2D2D2.toInt()
    private const val CONTROL_TRACK_OFF = 0x4D9A9A9A.toInt()

    /**
     * 描边半径（px）：随字号增大但 clamp，避免小字糊成一团、大字描边过细。
     * 纯函数。
     */
    fun strokeRadiusPx(textSizePx: Float, density: Float): Float {
        val base = textSizePx * 0.16f
        val minPx = 1.5f * density
        val maxPx = 4.5f * density
        return base.coerceIn(minPx, maxPx)
    }

    /**
     * 描边颜色：半透明深色，保证白色文字在任意照片上都有一圈暗边托底。
     * alpha 由前景强度 [strength]（0..1）决定。纯函数。
     */
    fun strokeColor(strength: Float): Int {
        val s = strength.coerceIn(0f, 1f)
        val alpha = (0x30 + (0x50 * s).roundToInt()).coerceIn(0x30, 0x80)
        // 用位运算构造 ARGB（黑 + alpha），避免依赖 android.graphics.Color，便于 JVM 单测。
        return (alpha shl 24)
    }

    /**
     * 把原色映射成玻璃上的前景色：
     * - **金黄强调色** → 中性灰半透明（2.22.13-beta，用户要求「所有黄色图标文字改为灰色半透明」）；
     * - 其余不透明前景色 → 白色半透明（2.22.9-beta 起的统一白化）。
     *
     * 层级靠原色明度映射成不同 alpha 保留：越亮的原色 → alpha 越高。
     * 纯函数，便于 JVM 单测。
     */
    fun frostedColor(original: Int, strength: Float = 1f): Int {
        val a = (original ushr 24) and 0xFF
        val r = (original ushr 16) and 0xFF
        val g = (original ushr 8) and 0xFF
        val b = original and 0xFF
        // 透明度接近全透明的原色（占位/隐藏态）保持原样，不强行提亮。
        if (a < 0x40) return original
        val s = strength.coerceIn(0f, 1f)
        val luminance = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        val alpha = (FROSTED_ALPHA_MIN + (FROSTED_ALPHA_MAX - FROSTED_ALPHA_MIN) * luminance) * s
        val alphaInt = (alpha * 255f).roundToInt().coerceIn(0x40, 0xFF)
        val accent = isAccentColorInt(original)
        val rgb = if (accent) FROSTED_GRAY_RGB else 0x00FFFFFF
        return (alphaInt shl 24) or rgb
    }

    /** 递归给视图树里的 TextView 施加玻璃描边。幂等，可安全重复调用。 */
    fun apply(root: View, enabled: Boolean, strength: Float = 1f, density: Float = 1f) {
        walk(root) { view ->
            if (view is TextView && view !is EditText) {
                applyStroke(view, enabled, strength, density)
            }
        }
    }

    /**
     * 递归把文字与图标统一成白色半透明。幂等；关闭时还原到原始颜色。
     * RecyclerView 会额外挂「子项挂载即补色」，滚动出来的新行同样生效。
     */
    fun applyFrosted(root: View, enabled: Boolean, strength: Float = 1f) {
        walk(root) { view ->
            when {
                view is TextView && view !is EditText -> applyFrostedText(view, enabled, strength)
                view is ImageView -> applyFrostedImage(view, enabled, strength)
            }
        }
        if (enabled) hookRecyclerViews(root, strength)
    }

    private fun walk(view: View, action: (View) -> Unit) {
        action(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                walk(view.getChildAt(i), action)
            }
        }
    }

    private fun applyStroke(view: TextView, enabled: Boolean, strength: Float, density: Float) {
        if (enabled) {
            if (!originals.containsKey(view)) {
                originals[view] = Shadow(view.shadowRadius, view.shadowDx, view.shadowDy, view.shadowColor)
            }
            val radius = strokeRadiusPx(view.textSize, density)
            view.setShadowLayer(radius, 0f, radius * 0.35f, strokeColor(strength))
        } else {
            val original = originals.remove(view)
            if (original != null) {
                view.setShadowLayer(original.radius, original.dx, original.dy, original.color)
            }
        }
    }

    private fun applyFrostedText(view: TextView, enabled: Boolean, strength: Float) {
        if (!enabled) {
            originalText.remove(view)?.let { look ->
                if (look.colors != null) view.setTextColor(look.colors) else view.setTextColor(look.color)
                view.compoundDrawableTintList = look.drawableTint
            }
            return
        }
        if (!originalText.containsKey(view)) {
            originalText[view] = TextLook(
                view.textColors,
                view.currentTextColor,
                view.compoundDrawableTintList,
                // 图标颜色看图标自己（底栏用 drawableTop 的金色图标，文字色是灰的），
                // 不能跟着文字色走，否则金色图标永远变不成灰。
                view.compoundDrawables.any { it != null && isAccentColorInt(dominantColor(it) ?: 0) },
            )
        }
        val base = originalText[view] ?: return
        view.setTextColor(frostedColor(base.color, strength))
        // compound 图标（底栏用 drawableTop）：按图标自身原色映射——
        // 金色图标 → 灰色半透明，白色图标 → 白色半透明。
        val hasCompound = view.compoundDrawables.any { it != null }
        if (hasCompound) {
            val source = if (base.compoundAccent) 0xFFFFC93C.toInt() else 0xFFFFFFFF.toInt()
            view.compoundDrawableTintList = ColorStateList.valueOf(frostedColor(source, strength))
        }
    }

    private fun applyFrostedImage(view: ImageView, enabled: Boolean, strength: Float) {
        if (!enabled) {
            originalImage.remove(view)?.let { look -> view.imageTintList = look.tint }
            return
        }
        // 2.22.4-beta 修复白屏回归：之前对所有非 BitmapDrawable 的 ImageView 挂白色 tint，
        // Coil 加载中的封面是 shape 占位图（GradientDrawable），被染白后即使加载完成换成位图，
        // tint 仍挂在 View 上 → 封面永久纯白。现在只处理「明确的矢量图标」：
        //  - 位图（封面/头像/贴纸）一律跳过；
        //  - 非矢量（shape 占位、layer-list 等）一律跳过；
        //  - 仅 VectorDrawable（含 StateList/Inset/Layer 包裹的矢量）才染。
        // 底栏图标是 TextView 的 compound drawable，已由 applyFrostedText 覆盖，不依赖这里。
        val drawable = view.drawable ?: return
        // 2.22.20-beta：顶栏品牌三角 brandIcon 是位图（brand_triangle.png），此前一律跳过
        // 位图，导致收藏 / 历史 / 离线三个页面标题前的金色三角一直是金黄色。这里按 id
        // 放行这一个明确的品牌图标，其余位图（封面 / 头像 / 贴纸）仍保持跳过。
        if (!isVectorIcon(drawable) && view.id != com.duanjuwu.watch.R.id.brandIcon) return
        if (!originalImage.containsKey(view)) {
            originalImage[view] = ImageLook(
                view.imageTintList,
                // 图标自身是金黄（ic_*_gold）→ 映射成灰；白色图标保持白。
                isAccentColorInt(dominantColor(drawable) ?: 0),
            )
        }
        val base = originalImage[view] ?: return
        val source = if (base.accent) 0xFFFFC93C.toInt() else 0xFFFFFFFF.toInt()
        view.imageTintList = ColorStateList.valueOf(frostedColor(source, strength))
    }

    /**
     * 取 Drawable 的主色（ARGB）：把图标缩到 1x1 画一次读回像素。
     *
     * 2.22.13-beta 需要区分「金色图标」与「白色图标」——矢量图标的金黄写在
     * `android:fillColor` 里，运行时拿不到，只能渲染取色。失败（异常 / 全透明）
     * 返回 null，调用方按白色处理，不会误把白图标染灰。
     */
    private fun dominantColor(drawable: android.graphics.drawable.Drawable): Int? = runCatching {
        val size = 8
        val bitmap = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888,
        )
        val canvas = android.graphics.Canvas(bitmap)
        // getBounds() 返回的是 Drawable 内部那个可变 Rect（不是拷贝）——必须先复制保存，
        // 否则 setBounds(0,0,4,4) 会把保存值一起改掉，恢复后图标永远只剩 4×4 像素（看不见）。
        val saved = android.graphics.Rect(drawable.bounds)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        drawable.bounds = saved
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        bitmap.recycle()
        // 2.22.20-beta：原来只读中心一个像素，镂空描边图标（星形 / 时钟 / 下载箭头 / 三角）
        // 中心是透明的 → 返回 null 被当成白色图标。改为对所有可见像素做 alpha 加权平均。
        var sr = 0L; var sg = 0L; var sb = 0L; var sa = 0L
        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 0x20) continue
            sr += ((px ushr 16) and 0xFF).toLong() * a
            sg += ((px ushr 8) and 0xFF).toLong() * a
            sb += (px and 0xFF).toLong() * a
            sa += a
        }
        if (sa == 0L) return@runCatching null
        val r = (sr / sa).toInt()
        val g = (sg / sa).toInt()
        val b = (sb / sa).toInt()
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }.getOrNull()

    /**
     * 2.22.13-beta：把滑块 / 开关 / 单选圈的金黄 tint 换成灰色半透明。
     *
     * 用户要求「所有黄色图标文字改为灰色半透明，滑块同理」，并确认开关一起改。
     * 这些控件的 thumb / track / progress 颜色来自主题 `colorControlActivated`（金黄），
     * 既不在 [applyFrosted] 的 TextView / ImageView 覆盖范围内，也没有 background 可换，
     * 只能直接改 tint。原始 tint 记在 [originalControls]，关闭时精确还原。
     */
    fun applyAccentControls(root: View, enabled: Boolean) {
        walk(root) { view ->
            when (view) {
                is android.widget.SeekBar -> applyControl(view, enabled) { look, on ->
                    view.progressTintList = if (on) onTint(look.progress, CONTROL_ON) else look.progress
                    view.secondaryProgressTintList =
                        if (on) onTint(look.secondary, CONTROL_OFF) else look.secondary
                    view.thumbTintList = if (on) onTint(look.thumb, CONTROL_ON) else look.thumb
                }
                is androidx.appcompat.widget.SwitchCompat -> applyControl(view, enabled) { look, on ->
                    view.thumbTintList = if (on) stateTint(look.thumb, CONTROL_ON, CONTROL_OFF) else look.thumb
                    view.trackTintList =
                        if (on) stateTint(look.track, CONTROL_TRACK_ON, CONTROL_TRACK_OFF) else look.track
                }
                is android.widget.CompoundButton -> applyControl(view, enabled) { look, on ->
                    view.buttonTintList = if (on) stateTint(look.button, CONTROL_ON, CONTROL_OFF) else look.button
                }
                else -> Unit
            }
        }
    }

    private inline fun applyControl(
        view: View,
        enabled: Boolean,
        act: (ControlLook, Boolean) -> Unit,
    ) {
        if (!enabled) {
            originalControls.remove(view)?.let { act(it, false) }
            return
        }
        val look = originalControls.getOrPut(view) {
            when (view) {
                is android.widget.SeekBar -> ControlLook(
                    view.progressTintList, view.thumbTintList, view.secondaryProgressTintList, null, null,
                )
                is androidx.appcompat.widget.SwitchCompat -> ControlLook(
                    null, view.thumbTintList, null, view.trackTintList, null,
                )
                is android.widget.CompoundButton -> ControlLook(
                    null, null, null, null, view.buttonTintList,
                )
                else -> ControlLook(null, null, null, null, null)
            }
        }
        act(look, true)
    }

    /** 只替换「金黄」的默认态；原本就是灰/白的 tint 不动，避免误伤。 */
    private fun onTint(original: ColorStateList?, gray: Int): ColorStateList? =
        if (original == null || isAccentColorInt(original.defaultColor)) {
            ColorStateList.valueOf(gray)
        } else {
            original
        }

    /** 开关/单选圈要保留开/关两态：checked 用亮灰，未 checked 用暗灰。 */
    private fun stateTint(original: ColorStateList?, on: Int, off: Int): ColorStateList? {
        if (original != null && !isAccentColorInt(original.defaultColor)) return original
        return ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked),
            ),
            intArrayOf(on, off),
        )
    }

    /** 递归判断 drawable 是否为矢量图标（含常见包裹层），避免误伤封面占位图。 */
    private fun isVectorIcon(d: android.graphics.drawable.Drawable?): Boolean = when (d) {
        is android.graphics.drawable.VectorDrawable -> true
        is android.graphics.drawable.StateListDrawable ->
            d.current != null && isVectorIcon(d.current)
        is android.graphics.drawable.InsetDrawable -> isVectorIcon(d.drawable)
        is android.graphics.drawable.LayerDrawable ->
            (0 until d.numberOfLayers).any { isVectorIcon(d.getDrawable(it)) }
        is androidx.core.graphics.drawable.WrappedDrawable -> isVectorIcon(d.wrappedDrawable)
        else -> false
    }

    /**
     * 2.22.22-beta：点击反馈（水波纹 / selectableItemBackground）颜色按风格切换——
     * 原生风格保持主题原本的金黄；玻璃风格改成半透明白。
     *
     * 不再只依赖 RippleDrawable.setColor()（部分 ROM / AppCompat 包装链上它不会
     * 真正改到水波纹的颜色，用户反馈玻璃 UI 下点击设置行仍是黄色）。玻璃风格直接
     * 把背景/前景上的纯水波纹 Drawable 换成本项目自建的白色 RippleDrawable，并把原
     * Drawable 记在 View tag 里；切回原生时原样放回，原生仍是主题原本的金黄。
     * 幂等，可在 onResume / post 里反复调用。
     */
    fun applyRippleFeedback(root: View, white: Boolean) {
        walk(root) { view ->
            applyRippleSlot(view, foreground = false, white = white)
            applyRippleSlot(view, foreground = true, white = white)
        }
    }

    /**
     * 2.22.24-beta：滚动到边缘的过度滚动发光（overscroll / EdgeEffect）颜色按风格切换。
     *
     * 2.22.19 曾在 themes.xml 把 `colorEdgeEffect` 写死白色，2.22.21 为保留原生黄撤回，
     * 但当时只补了点击水波纹 [applyRippleFeedback] 的按风格切换，**漏掉了滚动边缘发光**——
     * 玻璃 UI 下把列表拉到边缘仍是主题默认的金黄。这里补上：玻璃风格把可滚动 View 的
     * 四个 EdgeEffect 染成半透明白，原生风格还原为主题原本的金黄色。
     *
     * EdgeEffect 由 View 在首次过度滚动时懒创建，取色机制按容器不同：
     *  - 普通 View（ScrollView/HorizontalScrollView）：glow 字段是 View 基类的
     *    mEdgeGlowTop/Bottom/Left/Right。API 31+ 有公开 setEdgeEffectColor（含后续懒创建）；
     *    API 24-30 反射给已创建的 glow 调 setColor（API 21+）。
     *  - RecyclerView：glow 由 EdgeEffectFactory 懒创建（mTopGlow 等），不走基类的
     *    setEdgeEffectColor。用自定义 factory 给后续新建的 glow 上色 + 反射补已存在的。
     * 目标色是确定的（玻璃白 / 原生主题金），幂等，可在多次 apply 里反复调用。
     */
    fun applyEdgeGlowFeedback(root: View, white: Boolean) {
        walk(root) { view ->
            when (view) {
                is RecyclerView -> applyRecyclerViewEdgeGlow(view, white)
                is ScrollView, is HorizontalScrollView -> applyPlainViewEdgeGlow(view, white)
            }
        }
    }

    /**
     * 2.22.25-beta：下拉刷新圈与各处「转圈圈」加载圈的颜色按风格切换——
     * 原生风格保持主题原本的金黄（accent），玻璃风格改成白色半透明。
     *
     * 只处理两类「刷新圆圈」：
     *  - [SwipeRefreshLayout] 的下拉刷新圈（`setColorSchemeColors`）；
     *  - 处于 indeterminate 状态的圆形 [ProgressBar]（首页中心 loading、详情页
     *    评论/图片 loading、加载更多 footer、收藏夹/更新页 loading 等）。
     * 水平进度条（播放进度 / 下载进度 / 观看进度）是内容指示而非「刷新圈」，
     * 白化后反而看不清进度，**刻意不处理**。
     *
     * ProgressBar 原色记在 [originalSpinners]（可为 null，表示跟随主题），切回原生时
     * 原样放回；SwipeRefreshLayout 无公开 getter 读原 scheme，原生风格按已知配置
     * 还原为 accent 金 + bg_elevated 底，玻璃风格按纯函数 [refreshSpinnerColor] 上白。
     * 幂等，可在多次 apply 里反复调用。
     */
    fun applyProgressFeedback(root: View, white: Boolean) {
        walk(root) { view ->
            when {
                view is SwipeRefreshLayout -> applySwipeRefreshSpinner(view, white)
                view is ProgressBar && view.isIndeterminate -> applyIndeterminateSpinner(view, white)
            }
        }
    }

    private fun applySwipeRefreshSpinner(refresh: SwipeRefreshLayout, white: Boolean) {
        val colors = intArrayOf(refreshSpinnerColor(white, ACCENT_GOLD))
        refresh.setColorSchemeColors(*colors)
        if (white) {
            // 玻璃风格：刷新圈底也换成深色半透明，和玻璃面板一致，避免白圈挂在亮照片上读不清。
            refresh.setProgressBackgroundColorSchemeColor(SPINNER_BG_GLASS)
        } else {
            refresh.setProgressBackgroundColorSchemeColor(SPINNER_BG_NATIVE)
        }
    }

    private fun applyIndeterminateSpinner(bar: ProgressBar, white: Boolean) {
        if (white) {
            if (!originalSpinners.containsKey(bar)) {
                originalSpinners[bar] = bar.indeterminateTintList
            }
            bar.indeterminateTintList = ColorStateList.valueOf(SPINNER_WHITE)
        } else {
            originalSpinners.remove(bar)?.let { bar.indeterminateTintList = it }
        }
    }

    /** 刷新/加载圆圈纯色逻辑：玻璃=不透明白（转圈要足够清晰），原生=主题金黄。 */
    internal fun refreshSpinnerColor(white: Boolean, nativeColor: Int): Int =
        if (white) SPINNER_WHITE else nativeColor

    private const val SPINNER_WHITE = 0xFFFFFFFF.toInt()
    private const val SPINNER_BG_GLASS = 0x66141414
    private const val SPINNER_BG_NATIVE = 0xFF141414.toInt()

    private fun applyPlainViewEdgeGlow(view: View, white: Boolean) {
        val color = edgeGlowColor(white, ACCENT_GOLD)
        if (Build.VERSION.SDK_INT >= 31) {
            // API 31+：View.setEdgeEffectColor 会作用于已创建 + 后续懒创建的四个 glow。
            // 走反射调用是为兼容 compileSdk 未暴露该方法的构建环境；失败则退回逐字段上色。
            val called = runCatching {
                val m = View::class.java.getMethod("setEdgeEffectColor", Int::class.javaPrimitiveType)
                m.invoke(view, color)
            }.isSuccess
            if (!called) setExistingGlowColors(view, PLAIN_GLOW_FIELDS, color)
        } else {
            // API 24-30：无公开 API，只能给已创建的 glow 上色（多次 apply 会补）。
            setExistingGlowColors(view, PLAIN_GLOW_FIELDS, color)
        }
    }

    private fun applyRecyclerViewEdgeGlow(rv: RecyclerView, white: Boolean) {
        val color = edgeGlowColor(white, ACCENT_GOLD)
        // factory 只影响「之后新建」的 glow；已存在的靠反射补色。
        rv.edgeEffectFactory = object : RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
                super.createEdgeEffect(view, direction).apply { setColor(color) }
        }
        setExistingGlowColors(rv, RV_GLOW_FIELDS, color)
    }

    private fun setExistingGlowColors(view: View, names: Array<String>, color: Int) {
        names.forEach { name ->
            runCatching {
                findField(view.javaClass, name)?.let { field ->
                    field.isAccessible = true
                    (field.get(view) as? EdgeEffect)?.setColor(color)
                }
            }
        }
    }

    private fun findField(clazz: Class<*>, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = clazz
        while (c != null) {
            val field = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (field != null) return field
            c = c.superclass
        }
        return null
    }

    /** overscroll 边缘发光纯色逻辑：玻璃=半透明白，原生=传入的主题色（accent 金）。 */
    internal fun edgeGlowColor(white: Boolean, nativeColor: Int): Int =
        if (white) EDGE_GLOW_WHITE else nativeColor

    private val PLAIN_GLOW_FIELDS = arrayOf(
        "mEdgeGlowTop", "mEdgeGlowBottom", "mEdgeGlowLeft", "mEdgeGlowRight",
    )
    private val RV_GLOW_FIELDS = arrayOf(
        "mTopGlow", "mBottomGlow", "mLeftGlow", "mRightGlow",
    )
    private const val EDGE_GLOW_WHITE = 0x40FFFFFF
    private const val ACCENT_GOLD = 0xFFFFC93C.toInt()

    private class OriginalRipple(val original: android.graphics.drawable.Drawable?, val glass: android.graphics.drawable.Drawable?)

    /**
     * 2.22.23-beta 纯函数：玻璃强调块已接管的 View，水波纹反馈必须放手。
     *
     * [accentTagged]：该 View 已由 applyGlassAccentBlock 挂过强调玻璃（首页「搜索」按钮、
     * 完成键、chip 等；切回原生后标记仍保留），其背景/按压反馈由玻璃强调块自行管理。
     * [slotIsRipple]：当前背景/前景是否仍是 RippleDrawable。
     *
     * 返回 true 表示本次 applyRippleSlot 不得接管该槽位（并清掉可能残留的旧 ripple 标记）。
     * 2.22.22 的回归正是漏掉了这条判断：saved != null 时无条件把背景写回 saved.glass，
     * 而 applyForegroundWhenReady 有同步/布局/post/240ms 四次施加，晚到的那次会把搜索按钮
     * 已挂好的 GlassAccentDrawable 覆盖回原生水波纹（金黄 tint 仍在），于是「搜索键变回去了」。
     *
     * [white]：玻璃风格才让位给强调块；原生风格仍要把之前替换的水波纹原样还原，故不因
     * accentTagged 放手。槽位已非 RippleDrawable（玻璃强调块/面板）时两种风格都必须放手。
     */
    internal fun shouldYieldRippleToGlass(accentTagged: Boolean, slotIsRipple: Boolean, white: Boolean): Boolean =
        !slotIsRipple || (white && accentTagged)

    private fun applyRippleSlot(view: View, foreground: Boolean, white: Boolean) {
        val tagKey = if (foreground) com.duanjuwu.watch.R.id.tag_ripple_original_fg
        else com.duanjuwu.watch.R.id.tag_ripple_original_bg
        val slot = if (foreground) view.foreground else view.background
        val saved = view.getTag(tagKey) as? OriginalRipple
        // 强调玻璃块 / 已被换成非水波纹的槽位：绝不再写回，清掉旧标记后放手。
        val accentTagged = view.getTag(com.duanjuwu.watch.R.id.tag_original_accent_bg) != null
        if (shouldYieldRippleToGlass(accentTagged, slot is android.graphics.drawable.RippleDrawable, white)) {
            if (saved != null) view.setTag(tagKey, null)
            return
        }
        if (white) {
            if (saved != null) {
                // 已经换过：仅当槽位仍是我们自己的白色水波纹时确保颜色；否则放手不覆盖。
                if (slot !== saved.glass) {
                    if (foreground) view.foreground = saved.glass else view.background = saved.glass
                }
                return
            }
            if (slot !is android.graphics.drawable.RippleDrawable) return
            // 只替换「纯水波纹」（selectableItemBackground / borderless）。
            // 带内容图层的自定义 ripple 保守走 setColor，避免丢内容。
            val glass = if (slot.numberOfLayers <= 1) {
                createWhiteRipple()
            } else {
                slot.setColor(ColorStateList.valueOf(RIPPLE_WHITE))
                slot
            }
            if (foreground) view.foreground = glass else view.background = glass
            view.setTag(tagKey, OriginalRipple(slot, glass))
        } else {
            if (saved == null) return
            if (foreground) view.foreground = saved.original else view.background = saved.original
            view.setTag(tagKey, null)
        }
    }

    private fun createWhiteRipple(): android.graphics.drawable.RippleDrawable {
        val color = ColorStateList.valueOf(RIPPLE_WHITE)
        // bounded 矩形水波纹：与原 selectableItemBackground 的行内反馈一致
        return android.graphics.drawable.RippleDrawable(
            color,
            null,
            android.graphics.drawable.ColorDrawable(0xFFFFFFFF.toInt()),
        )
    }

    private const val RIPPLE_WHITE = 0x40FFFFFF.toInt()

    /** 列表滚动出来的新子项也要补色：挂一次 child-attach 监听即可。 */
    private fun hookRecyclerViews(root: View, strength: Float) {
        walk(root) { view ->
            if (view !is RecyclerView) return@walk
            if (hookedLists.put(view, true) != null) return@walk
            view.addOnChildAttachStateChangeListener(
                object : RecyclerView.OnChildAttachStateChangeListener {
                    override fun onChildViewAttachedToWindow(child: View) {
                        applyFrosted(child, true, strength)
                        // 新挂载的列表行同样应用当前风格的水波纹反馈色（玻璃白 / 原生金色）。
                        applyRippleFeedback(child, PersonalGlassMode.glassEnabled)
                        // 2.22.25-beta：列表内延迟绑定的转圈圈（如加载更多 footer）按风格上色。
                        applyProgressFeedback(child, PersonalGlassMode.glassEnabled)
                    }

                    override fun onChildViewDetachedFromWindow(child: View) = Unit
                },
            )
        }
    }
}
