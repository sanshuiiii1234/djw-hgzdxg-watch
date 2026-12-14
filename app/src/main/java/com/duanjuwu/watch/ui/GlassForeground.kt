// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * 玻璃质感描边字：给普通 TextView 叠一层外发光/描边，让文字浮在照片背景上依然清晰。
 *
 * 做法（不自定义 View、不改布局）：
 *  - 用 TextView.setShadowLayer 画「外圈暗描边」，模拟玻璃边缘对光的折射；
 *  - 原始 shadow 记在 WeakHashMap 里，关闭时完整还原，重复施加幂等；
 *  - 跳过 EditText（输入框有光标/选区，加描边会影响编辑）。
 *
 * 描边半径/颜色由纯函数 [strokeRadiusPx] / [strokeColor] 计算，便于 JVM 单测。
 */
object GlassForeground {
    private data class Shadow(val radius: Float, val dx: Float, val dy: Float, val color: Int)
    private val originals = WeakHashMap<TextView, Shadow>()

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
     * 递归给视图树里的 TextView 施加玻璃描边。幂等，可安全重复调用。
     * @param enabled true=施加；false=还原到原始状态。
     * @param strength 描边强度 0..1。
     */
    fun apply(root: View, enabled: Boolean, strength: Float = 1f, density: Float = 1f) {
        walk(root, enabled, strength, density)
    }

    private fun walk(view: View, enabled: Boolean, strength: Float, density: Float) {
        if (view is TextView && view !is EditText) {
            applyToTextView(view, enabled, strength, density)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                walk(view.getChildAt(i), enabled, strength, density)
            }
        }
    }

    private fun applyToTextView(view: TextView, enabled: Boolean, strength: Float, density: Float) {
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
}
