// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Choreographer
import android.view.View
import com.duanjuwu.watch.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 液态玻璃背景（自绘，实时流光）。
 *
 * 为什么不用 RenderEffect：项目 minSdk 24，W527 设备多在 Android 10/11，
 * 系统背景模糊（API 31+）不可用；这里用纯 Canvas 画出「玻璃」的观感：
 *
 *  1. 半透明深色竖向渐变底 —— 玻璃的厚度；
 *  2. 顶部柔光 —— 光从上方打进玻璃的折射感；
 *  3. 缓缓漂移的暖色光斑 —— 液体感；
 *  4. 斜向扫过的流光带 —— 「实时渲染」的主要动效；
 *  5. 1dp 渐变描边 —— 玻璃边缘的高光。
 *
 * 动效由 [Choreographer] 按真实帧时间自驱（同 [WatchMotion]），绕开手表 ROM
 * 把 animator_duration_scale 置 0 导致 ValueAnimator 瞬间跳终态的问题；
 * 并且遵守「显示与交互 → 过渡效果」开关：关闭后停在静态玻璃，不再逐帧重绘。
 *
 * 通过 [applyLiquidGlass] 直接替换 View 的 background，不需要改布局结构。
 */
class LiquidGlassDrawable(
    private val density: Float,
    private val radiusPx: Float,
) : Drawable(), Choreographer.FrameCallback {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    private val path = Path()
    private val rimPath = Path()
    private val rectF = RectF()
    private val bandMatrix = Matrix()
    private val glowMatrix = Matrix()

    private var baseShader: Shader? = null
    private var glossShader: Shader? = null
    private var bandShader: Shader? = null
    private var rimShader: Shader? = null
    private var glowShader: Shader? = null

    private var w = 0f
    private var h = 0f
    private var bandW = 0f

    private var running = false
    private var visible = false
    private var startNs = 0L
    private var lastDrawNs = 0L
    /** 0..1，流光周期进度；关闭动效时停在 0.34（一段最好看的中段）。 */
    private var phase = 0.34f
    private var alphaValue = 255

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        w = bounds.width().toFloat()
        h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        val r = bounds.right.toFloat()
        val b = bounds.bottom.toFloat()
        val rad = radiusPx.coerceAtMost(min(w, h) / 2f)

        path.reset()
        rectF.set(l, t, r, b)
        path.addRoundRect(rectF, rad, rad, Path.Direction.CW)

        val inset = rimPaint.strokeWidth / 2f
        rimPath.reset()
        rectF.set(l + inset, t + inset, r - inset, b - inset)
        rimPath.addRoundRect(rectF, (rad - inset).coerceAtLeast(0f), (rad - inset).coerceAtLeast(0f), Path.Direction.CW)

        // 风格 1/2 走「通透玻璃」：底色 alpha 大幅降低，让背后的自定义照片透出来。
        // 风格 0 理论上不会挂本 Drawable（调用点已跳过），这里仍给一个偏不透明的兜底。
        val blur = PersonalGlassMode.blurEnabled
        val baseTop = if (blur) 0x4D else 0x54
        val baseMid = if (blur) 0x38 else 0x30
        val baseBot = if (blur) 0x59 else 0x46
        baseShader = LinearGradient(
            0f, t, 0f, b,
            intArrayOf(
                Color.argb(baseTop, 0x24, 0x25, 0x29),
                Color.argb(baseMid, 0x18, 0x19, 0x1C),
                Color.argb(baseBot, 0x10, 0x10, 0x12),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        // 顶部柔光：通透态更亮一点，玻璃边缘的折射感更强
        val glossTop = if (blur) 0x3D else 0x4A
        glossShader = LinearGradient(
            0f, t, 0f, t + h * 0.55f,
            intArrayOf(
                Color.argb(glossTop, 0xFF, 0xFF, 0xFF),
                Color.argb(0x10, 0xFF, 0xFF, 0xFF),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        // 斜向流光带（暖白，宽度约 40% 卡宽）
        bandW = max(1f, w * 0.42f)
        bandShader = LinearGradient(
            0f, 0f, bandW, 0f,
            intArrayOf(
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
                Color.argb(0x30, 0xFF, 0xF4, 0xD8),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        // 边缘描边：左上最亮，右下回一点光
        rimShader = LinearGradient(
            l, t, r, b,
            intArrayOf(
                Color.argb(0x8C, 0xFF, 0xFF, 0xFF),
                Color.argb(0x1A, 0xFF, 0xFF, 0xFF),
                Color.argb(0x38, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        // 暖色柔和光斑（液体折射的暗示）
        glowShader = RadialGradient(
            0f, 0f, max(w, h) * 0.62f,
            intArrayOf(
                Color.argb(0x24, 0xFF, 0xE6, 0xB8),
                Color.argb(0x00, 0xFF, 0xE6, 0xB8),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        // 原生风格下不该挂本 Drawable；即使残留也直接透出原背景，不画玻璃。
        if (!PersonalGlassMode.glassEnabled) return
        if (w <= 0f || h <= 0f || bounds.isEmpty) return
        ensureAnimating()

        basePaint.alpha = alphaValue
        glossPaint.alpha = alphaValue
        glowPaint.alpha = alphaValue
        bandPaint.alpha = alphaValue
        rimPaint.alpha = alphaValue

        // 1) 玻璃底
        basePaint.shader = baseShader
        canvas.drawPath(path, basePaint)

        // 2) 顶部柔光
        glossPaint.shader = glossShader
        canvas.drawPath(path, glossPaint)

        // 3) 漂移光斑：沿小椭圆缓慢移动，给「液体」的感觉
        val ang = phase * TWO_PI
        val gx = bounds.left + w * (0.24f + 0.06f * sin(ang))
        val gy = bounds.top + h * (0.20f + 0.06f * cos(ang))
        glowMatrix.setTranslate(gx, gy)
        glowShader?.setLocalMatrix(glowMatrix)
        glowPaint.shader = glowShader
        canvas.drawPath(path, glowPaint)

        // 4) 斜向扫过的流光带
        canvas.save()
        canvas.clipPath(path)
        canvas.rotate(-18f, bounds.exactCenterX(), bounds.exactCenterY())
        val span = w + h * 0.9f + bandW
        val x = -bandW + span * phase
        bandMatrix.setTranslate(bounds.left + x, 0f)
        bandShader?.setLocalMatrix(bandMatrix)
        bandPaint.shader = bandShader
        canvas.drawRect(
            bounds.left + x,
            bounds.top - h,
            bounds.left + x + bandW,
            bounds.bottom + h,
            bandPaint,
        )
        canvas.restore()

        // 5) 边缘高光描边
        rimPaint.shader = rimShader
        canvas.drawPath(rimPath, rimPaint)
    }

    // ------------------------------------------------------------ 动效驱动

    private fun animationsEnabled(): Boolean =
        PersonalGlassMode.glassEnabled && PageAnim.transitionsEnabled && PersonalGlassMode.liveEnabled

    private fun ensureAnimating() {
        if (running || !visible || !animationsEnabled()) return
        val cb = callback
        if (cb is View && (!cb.isAttachedToWindow || !cb.isShown)) return
        running = true
        startNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val cb = callback
        if (!visible || !animationsEnabled() ||
            (cb is View && (!cb.isAttachedToWindow || !cb.isShown))
        ) {
            running = false
            return
        }
        if (startNs == 0L) startNs = frameTimeNanos
        val elapsedMs = (frameTimeNanos - startNs) / 1_000_000f
        phase = (elapsedMs % PERIOD_MS) / PERIOD_MS
        // 手表上限制到约 30fps，省电也够顺滑
        if (lastDrawNs == 0L || frameTimeNanos - lastDrawNs >= FRAME_NS) {
            lastDrawNs = frameTimeNanos
            invalidateSelf()
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        this.visible = visible
        if (visible) {
            ensureAnimating()
        } else {
            running = false
        }
        return changed
    }

    // ------------------------------------------------------------ Drawable 常规

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getOutline(outline: Outline) {
        val b = bounds
        if (b.isEmpty) {
            outline.setEmpty()
            return
        }
        val rad = radiusPx.coerceAtMost(min(b.width(), b.height()) / 2f)
        outline.setRoundRect(b, rad)
    }

    private companion object {
        const val PERIOD_MS = 3600f
        const val FRAME_NS = 33_000_000L
        const val TWO_PI = 6.2831855f
    }
}

/**
 * 把某个 View 的背景换成液态玻璃（圆角按 dp 传入）。
 * 保留 View 原有 padding / 前景 / 点击逻辑不变。
 */
fun View.applyLiquidGlass(radiusDp: Float) {
    val d = resources.displayMetrics.density
    background = LiquidGlassDrawable(d, radiusDp * d)
}

/**
 * 按当前全局视觉风格给卡片挂载背景：
 * - 风格 0（原生）：还原成 [originalResId] 指定的原始背景（无玻璃）；
 * - 风格 1/2（玻璃）：挂上液态玻璃 Drawable。
 *
 * 用 View tag 记住原始背景的初始状态，避免重复调用时把「玻璃」当成原背景保存下来。
 */
fun View.applyGlassStyle(radiusDp: Float, originalResId: Int) {
    val tagKey = R.id.tag_original_background
    if (getTag(tagKey) == null) {
        setTag(tagKey, androidx.core.content.ContextCompat.getDrawable(context, originalResId))
    }
    background = if (PersonalGlassMode.glassEnabled) {
        val d = resources.displayMetrics.density
        LiquidGlassDrawable(d, radiusDp * d)
    } else {
        getTag(tagKey) as? android.graphics.drawable.Drawable
    }
}

/**
 * 把一棵视图树里所有「分组卡片」按当前风格挂玻璃或还原。
 *
 * 设置页这类页面有五六个分组卡片，背景都写在 style 里、没有 id，逐个绑定太碎；
 * 这里按两种方式识别后一次遍历覆盖全部：
 *  1. style 里打了 `tag_glass_block` 标记的（`Widget.HongguoWatch.SettingsGroup`）；
 *  2. 原始背景就是 [blockRes] 的（个别页面直接写 background，没走 style）。
 *
 * 已处理过的 View 用 tag 记住原背景，重复调用不会把「玻璃」误当成原背景存下来。
 */
fun View.applyGlassToBlocks(blockRes: Int, radiusDp: Float) {
    val sample = androidx.core.content.ContextCompat.getDrawable(context, blockRes) ?: return
    val target = sample.constantState
    val marker = context.getString(R.string.tag_glass_block)
    val tagKey = R.id.tag_original_background
    fun walk(v: View) {
        val handled = v.getTag(tagKey) != null
        val bg = v.background
        val byMarker = v.tag?.toString() == marker
        val byBackground = bg != null && bg.constantState != null && bg.constantState == target
        if (handled || byMarker || byBackground) {
            v.applyGlassStyle(radiusDp, blockRes)
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
    }
    walk(this)
}
