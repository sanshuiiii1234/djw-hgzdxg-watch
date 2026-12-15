// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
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
    private data class TextLook(val colors: ColorStateList?, val color: Int, val drawableTint: ColorStateList?)
    private data class ImageLook(val tint: ColorStateList?)

    private val originals = WeakHashMap<TextView, Shadow>()
    private val originalText = WeakHashMap<TextView, TextLook>()
    private val originalImage = WeakHashMap<ImageView, ImageLook>()

    /** 已挂过「子项挂载即补色」的 RecyclerView，避免重复注册监听。 */
    private val hookedLists = WeakHashMap<RecyclerView, Boolean>()

    /** 白色半透明的 alpha 下限/上限：太淡在照片上读不清，太实就失去玻璃感。 */
    private const val FROSTED_ALPHA_MIN = 0.60f
    private const val FROSTED_ALPHA_MAX = 0.95f

    /** 色度差阈值：max-min 超过它即视为强调色（金黄等），保留原色相不染白。 */
    private const val ACCENT_SATURATION_MIN = 40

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
     * 把原色映射成玻璃上的前景色（2.22.5-beta 修正）：
 *  - 强调色（金黄等有色相的强调色，如 #FFC93C）：保留原色 RGB，只按强度调 alpha，
      不再抹成灰白——用户反馈「黄色图标/文字被渲染成灰色透明，太违和」。
     *  - 中性色（黑白灰正文）：RGB 映射为白，alpha 按明度落到 [MIN, MAX]，保留层级。
     *
     * 判定强调色：饱和度足够高（max-min 超过阈值）且不是接近黑/白的低明度色。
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
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val brightness = hi / 255f
        // 有色度且明度不太低 → 视为强调色：保留原 RGB，只按强度调 alpha。
        val isAccent = (hi - lo) >= ACCENT_SATURATION_MIN
        if (isAccent) {
            val alphaInt = (a * s).roundToInt().coerceIn(0x40, 0xFF)
            return (alphaInt shl 24) or (r shl 16) or (g shl 8) or b
        }
        val alpha = (FROSTED_ALPHA_MIN + (FROSTED_ALPHA_MAX - FROSTED_ALPHA_MIN) * brightness) * s
        val alphaInt = (alpha * 255f).roundToInt().coerceIn(0x40, 0xFF)
        return (alphaInt shl 24) or 0x00FFFFFF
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
            )
        }
        val base = originalText[view] ?: return
        view.setTextColor(frostedColor(base.color, strength))
        // compound 图标（底栏用 drawableTop）：跟随文字原色染色——
        // 2.22.5-beta：之前恒染白，把选中态的金色 tab 图标也染成灰白。现在用文字原色
        // 经 frostedColor 映射，金字配金图标、白字配白图标，不再违和。
        val hasCompound = view.compoundDrawables.any { it != null }
        if (hasCompound) {
            view.compoundDrawableTintList =
                ColorStateList.valueOf(frostedColor(base.color, strength))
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
        if (!isVectorIcon(drawable)) return
        if (!originalImage.containsKey(view)) {
            originalImage[view] = ImageLook(view.imageTintList)
        }
        view.imageTintList = ColorStateList.valueOf(frostedColor(0xFFFFFFFF.toInt(), strength))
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

    /** 列表滚动出来的新子项也要补色：挂一次 child-attach 监听即可。 */
    private fun hookRecyclerViews(root: View, strength: Float) {
        walk(root) { view ->
            if (view !is RecyclerView) return@walk
            if (hookedLists.put(view, true) != null) return@walk
            view.addOnChildAttachStateChangeListener(
                object : RecyclerView.OnChildAttachStateChangeListener {
                    override fun onChildViewAttachedToWindow(child: View) {
                        applyFrosted(child, true, strength)
                    }

                    override fun onChildViewDetachedFromWindow(child: View) = Unit
                },
            )
        }
    }
}
