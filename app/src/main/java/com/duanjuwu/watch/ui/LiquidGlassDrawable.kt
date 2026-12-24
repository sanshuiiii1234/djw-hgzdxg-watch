// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.graphics.Bitmap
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
import android.view.View
import com.duanjuwu.watch.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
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
 * ## 性能（2.22.2-beta 重做）
 * 旧实现每帧重画 5 层（4 个渐变 shader + clipPath + 旋转），且每个实例自驱 Choreographer，
 * 设置页 6 张卡片同屏时一帧 6 次重画整页 —— 手表上明显掉帧。现在：
 *  - **静态层缓存**：底色 + 顶部柔光 + 边缘描边只在尺寸变化时画一次，存成 Bitmap，
 *    之后每帧只 `drawBitmap`；只有流光带与漂移光斑逐帧（各 1 次绘制）。
 *  - **全局节拍**：[GlassTicker] 一个回调驱动全部实例，共享相位；
 *    同屏超过 [GlassTicker.MAX_ANIMATED] 张时其余保持静态玻璃。
 *  - **场景闸门**：转场 / 列表滚动 / 退后台时暂停逐帧，把帧预算让给动画。
 *
 * 不用 ValueAnimator：手表 ROM 常把 animator_duration_scale 置 0。
 * 通过 [applyLiquidGlass] / [applyGlassStyle] 直接替换 View 的 background，不改布局结构。
 */
class LiquidGlassDrawable(
    private val density: Float,
    val radiusPx: Float,
    /**
     * 底色额外加实量（0..255）。0 = 页面卡片用的通透玻璃；弹窗传约 100 让底色
     * 落在 70% 不透明左右——弹窗上承载的是正文与选项，2.22.13-beta 用户反馈
     * 「弹窗提示太过透明、不好看清」，需要更实的底换对比度。
     */
    val alphaBoost: Int = 0,
) : Drawable() {

    private val staticPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }
    private val buildPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val path = Path()
    private val rimPath = Path()
    private val rectF = RectF()
    private val bandMatrix = Matrix()
    private val glowMatrix = Matrix()

    private var bandShader: Shader? = null
    private var glowShader: Shader? = null

    /** 静态层（底 + 柔光 + 描边）缓存；尺寸/风格变化才重建。 */
    private var staticLayer: Bitmap? = null
    private var staticLayerKey: Int = 0
    /** 已按哪个视觉风格重建过静态层；用于 applyGlassStyle 检测「通透 ↔ 雾面」切换并触发重绘。 */
    private var builtStyle: Int = -1

    private var w = 0f
    private var h = 0f
    private var bandW = 0f
    private var left = 0f
    private var top = 0f

    private var visible = false
    private var alphaValue = 255

    /** 当前实例是否在 GlassTicker 的动画名单里（超预算时为 false，只画静态层）。 */
    private var animated = false

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        w = bounds.width().toFloat()
        h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        left = bounds.left.toFloat()
        top = bounds.top.toFloat()
        val right = bounds.right.toFloat()
        val bottom = bounds.bottom.toFloat()
        val rad = radiusPx.coerceAtMost(min(w, h) / 2f)

        path.reset()
        rectF.set(left, top, right, bottom)
        path.addRoundRect(rectF, rad, rad, Path.Direction.CW)

        val inset = rimPaint.strokeWidth / 2f
        rimPath.reset()
        rectF.set(left + inset, top + inset, right - inset, bottom - inset)
        rimPath.addRoundRect(rectF, (rad - inset).coerceAtLeast(0f), (rad - inset).coerceAtLeast(0f), Path.Direction.CW)

        // 斜向流光带（纯白，宽度约 42% 卡宽；2.22.19-beta 去掉暖黄色相）
        bandW = max(1f, w * 0.42f)
        bandShader = LinearGradient(
            0f, 0f, bandW, 0f,
            intArrayOf(
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
                Color.argb(0x30, 0xFF, 0xFF, 0xFF),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        // 柔和光斑（液体折射的暗示；2.22.19-beta 改为纯白，不再带暖黄）
        glowShader = RadialGradient(
            0f, 0f, max(w, h) * 0.62f,
            intArrayOf(
                Color.argb(0x24, 0xFF, 0xFF, 0xFF),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        rebuildStaticLayer()
        invalidateSelf()
    }

    /**
     * 静态层：玻璃底 + 顶部柔光 + 边缘描边。只在 bounds 或风格变化时跑一次，
     * 之后每帧只是 `drawBitmap`，把逐帧成本从 3 次渐变绘制降到 1 次贴图。
     */
    private fun rebuildStaticLayer() {
        // 不 recycle：上一张可能仍被 RenderThread 持有，交给 GC 更安全。
        staticLayer = null
        if (w <= 0f || h <= 0f) return
        val key = styleKey()
        staticLayerKey = key
        builtStyle = key
        val widthPx = w.toInt().coerceAtLeast(1)
        val heightPx = h.toInt().coerceAtLeast(1)
        // 过大卡片不缓存（避免大图占内存），退回逐帧直画。
        if (widthPx.toLong() * heightPx.toLong() > MAX_STATIC_LAYER_PX) return
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-left, -top)
        buildPaint.alpha = 255
        rimPaint.alpha = 255
        drawBlendedStatic(canvas)
        staticLayer = bitmap
    }

    /**
     * 按当前模糊强度绘制静态层：0 = 通透玻璃，1 = 雾面磨砂，中间在两张静态层之间渐变。
     * 这样只用滑块就能从通透连续过渡到雾面，不需要两档独立风格。
     */
    private fun drawBlendedStatic(canvas: Canvas) {
        val amount = materialBlurAmount()
        when {
            amount <= 0.001f -> drawLiquidStatic(canvas)
            amount >= 0.999f -> drawFrostedStatic(canvas)
            else -> {
                drawLiquidStatic(canvas)
                val layerAlpha = (amount * 255f).roundToInt().coerceIn(1, 255)
                val save = canvas.saveLayerAlpha(left, top, left + w, top + h, layerAlpha)
                drawFrostedStatic(canvas)
                canvas.restoreToCount(save)
            }
        }
    }

    private fun materialBlurAmount(): Float =
        PersonalGlassMode.frostAmountFor(PersonalGlassMode.style, PersonalGlassMode.blurStrength)

    /**
     * 通透风格静态层：深色半透底 + 顶部柔光 + 斜向描边。
     * 保持 v2.26.0 玻璃观感——不改这里的参数与绘制顺序。
     */
    private fun drawLiquidStatic(canvas: Canvas) {
        val (baseTop, baseMid, baseBot) = baseAlphas()
        buildPaint.shader = LinearGradient(
            0f, top, 0f, top + h,
            intArrayOf(
                Color.argb(baseTop, 0x24, 0x25, 0x29),
                Color.argb(baseMid, 0x18, 0x19, 0x1C),
                Color.argb(baseBot, 0x10, 0x10, 0x12),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, buildPaint)

        // 顶部柔光
        buildPaint.shader = LinearGradient(
            0f, top, 0f, top + h * 0.55f,
            intArrayOf(
                Color.argb(0x4A, 0xFF, 0xFF, 0xFF),
                Color.argb(0x10, 0xFF, 0xFF, 0xFF),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, buildPaint)

        // 边缘描边：左上最亮，右下回一点光
        rimPaint.shader = LinearGradient(
            left, top, left + w, top + h,
            intArrayOf(
                Color.argb(0x8C, 0xFF, 0xFF, 0xFF),
                Color.argb(0x1A, 0xFF, 0xFF, 0xFF),
                Color.argb(0x38, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(rimPath, rimPaint)
    }

    /**
     * 雾面玻璃静态层（DSH 肥鱼式材质）：
     * 乳白磨砂底 + 大范围顶部雾光 + 左上径向高光 + 上亮下淡的竖向描边。
     * 背景已由 [PersonalBackgroundLayer] 预模糊，卡片只负责“磨砂 + 柔和受光”的质感。
     */
    private fun drawFrostedStatic(canvas: Canvas) {
        // 弹窗等宿主会传 alphaBoost：磨砂底与通透底一样必须加实，否则 100% 模糊时
        // 磨砂底只有 30–40% 不透明，底下页面的文字会整片透出来，弹窗读不清。
        // 页面卡片（alphaBoost=0）在模糊滑块调高时也要跟着加实：背景照片被虚化后仍有
        // 大片明暗，白字压在 32–43% 的底上对比度不够（设置页、关于页卡片同样看不清）。
        // 所以 boost 取两者较大值：模糊越强卡片越实；弹窗始终按 100 处理。
        // 同时按 boost 压低顶部乳雾/高光，避免白雾把白字对比度冲淡。
        val boost = frostedBoostFor(alphaBoost, materialBlurAmount())
        val glowScale = 1f - 0.55f * (boost / 100f)
        fun scaled(alpha: Int): Int = (alpha * glowScale).roundToInt().coerceIn(0, 255)
        // 1) 磨砂底：比通透更偏灰白、略实，透出背后的模糊色彩
        buildPaint.shader = LinearGradient(
            0f, top, 0f, top + h,
            intArrayOf(
                Color.argb(boostedAlpha(0x66, 0xE6, boost), 0x3E, 0x40, 0x46),
                Color.argb(boostedAlpha(0x52, 0xD8, boost), 0x32, 0x34, 0x38),
                Color.argb(boostedAlpha(0x6E, 0xE8, boost), 0x26, 0x27, 0x2B),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, buildPaint)

        // 2) 顶部乳雾：大范围柔光让上半部“起雾”
        buildPaint.shader = LinearGradient(
            0f, top, 0f, top + h * 0.62f,
            intArrayOf(
                Color.argb(scaled(0x42), 0xFF, 0xFF, 0xFF),
                Color.argb(scaled(0x14), 0xFF, 0xFF, 0xFF),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, buildPaint)

        // 3) 左上径向高光：磨砂表面的柔和受光
        buildPaint.shader = RadialGradient(
            left + w * 0.16f, top + h * 0.10f, max(w, h) * 0.85f,
            intArrayOf(
                Color.argb(scaled(0x22), 0xFF, 0xFF, 0xFF),
                Color.argb(scaled(0x08), 0xFF, 0xFF, 0xFF),
                Color.argb(0x00, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, buildPaint)

        // 4) 竖向描边：上白 59% → 下白 8%，上亮下淡
        rimPaint.shader = LinearGradient(
            left, top, left, top + h,
            intArrayOf(
                Color.argb(0x96, 0xFF, 0xFF, 0xFF),
                Color.argb(0x24, 0xFF, 0xFF, 0xFF),
                Color.argb(0x14, 0xFF, 0xFF, 0xFF),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(rimPath, rimPaint)
    }

    /** 静态层缓存键：风格 + 模糊强度百分比（滑块变化时触发重算一次）。 */
    private fun styleKey(): Int {
        val percent = (materialBlurAmount() * 100f).roundToInt().coerceIn(0, 100)
        return PersonalGlassMode.style.coerceIn(0, 2) * 101 + percent
    }

    /**
     * 通透玻璃底色三段 alpha（上 / 中 / 下），已叠加 [alphaBoost]。
     *
     * 底色 alpha 压低，让背后的自定义照片透出来；[alphaBoost] 用于弹窗这类需要
     * 更高对比度的宿主——同一个 Drawable 既能画通透卡片也能画加实面板。
     */
    private fun baseAlphas(): Triple<Int, Int, Int> {
        // 页面卡片 alphaBoost=0 保持原通透三段；弹窗传 100 时抬到约 85–92% 不透明，
        // 保证在虚化背景 + 底下页面内容之上正文仍清晰可读。
        val top = boostedAlpha(0x54, 0xEA, alphaBoost)
        val mid = boostedAlpha(0x30, 0xDA, alphaBoost)
        val bot = boostedAlpha(0x46, 0xE2, alphaBoost)
        return Triple(top, mid, bot)
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        // 原生风格下不该挂本 Drawable；即使残留也直接透出原背景，不画玻璃。
        if (!PersonalGlassMode.glassEnabled) return
        if (w <= 0f || h <= 0f || bounds.isEmpty) return
        if (staticLayerKey != styleKey()) rebuildStaticLayer()

        val live = GlassTicker.animationsEnabled() && !GlassTicker.holding && isGlassActive()
        animated = live
        if (live) GlassTicker.register(this)

        // 1) 静态层（底 + 柔光 + 描边）：贴图
        val layer = staticLayer
        if (layer != null && !layer.isRecycled) {
            staticPaint.alpha = alphaValue
            canvas.drawBitmap(layer, left, top, staticPaint)
        } else {
            drawStaticFallback(canvas)
        }
        if (!live) return

        glowPaint.alpha = alphaValue
        bandPaint.alpha = alphaValue
        val phase = GlassTicker.phase

        // 2) 漂移光斑：沿小椭圆缓慢移动，给「液体」的感觉
        val ang = phase * TWO_PI
        val gx = bounds.left + w * (0.24f + 0.06f * sin(ang))
        val gy = bounds.top + h * (0.20f + 0.06f * cos(ang))
        glowMatrix.setTranslate(gx, gy)
        glowShader?.setLocalMatrix(glowMatrix)
        glowPaint.shader = glowShader
        canvas.drawPath(path, glowPaint)

        // 3) 斜向扫过的流光带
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
    }

    /** 超大卡片不缓存静态层时的逐帧兜底（仅底 + 柔光 + 描边）。 */
    private fun drawStaticFallback(canvas: Canvas) {
        val amount = materialBlurAmount()
        buildPaint.alpha = alphaValue
        rimPaint.alpha = alphaValue
        when {
            amount <= 0.001f -> drawLiquidStatic(canvas)
            amount >= 0.999f -> drawFrostedStatic(canvas)
            else -> {
                drawLiquidStatic(canvas)
                buildPaint.alpha = 255
                rimPaint.alpha = 255
                val layerAlpha = (alphaValue * amount).roundToInt().coerceIn(1, 255)
                val save = canvas.saveLayerAlpha(left, top, left + w, top + h, layerAlpha)
                drawFrostedStatic(canvas)
                canvas.restoreToCount(save)
            }
        }
        buildPaint.alpha = 255
        rimPaint.alpha = 255
    }

    /** 全局视觉风格是否已与该 Drawable 的静态层不一致（通透 ↔ 雾面切换后需要重绘）。 */
    fun isStyleStale(): Boolean = builtStyle != styleKey()

    /** 是否值得继续逐帧：宿主 View 必须挂载且可见。 */
    fun isGlassActive(): Boolean {
        if (!visible) return false
        val cb = callback
        if (cb is View) return cb.isAttachedToWindow && cb.isShown
        return cb != null
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        this.visible = visible
        if (!visible) {
            animated = false
            GlassTicker.unregister(this)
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
        const val TWO_PI = 6.2831855f
        /**
         * 静态层缓存上限（px）：约 1100x1100，超出不缓存。
         * 平板横屏下整宽卡片可达百万像素级；过低的阈值会让大卡片退回逐帧重画渐变，
         * 20fps 流光在平板上明显卡顿。单张上限约 4.8MB，配合 largeHeap 足够。
         */
        const val MAX_STATIC_LAYER_PX = 1_200_000L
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
 * 已经是玻璃且圆角/加实量一致时不重复 new，避免每次 onResume 都重建静态层。
 *
 * @param alphaBoost 底色额外加实量（0..255），弹窗用约 100 提高文字对比度。
 */
fun View.applyGlassStyle(radiusDp: Float, originalResId: Int, alphaBoost: Int = 0) {
    val tagKey = R.id.tag_original_background
    if (getTag(tagKey) == null) {
        setTag(tagKey, androidx.core.content.ContextCompat.getDrawable(context, originalResId))
    }
    // 2.22.14-beta：另外记下 View **真正原本**的背景（可能是 selector / ripple / null）。
    // tag_original_background 记的是传入的资源（实心卡片），合并小玻璃时若按它还原，
    // 行会变成一块实心黑块，比小玻璃更糟。
    val trueKey = R.id.tag_true_original_background
    if (getTag(trueKey) == null && !isGlassDrawable(background)) {
        setTag(trueKey, OriginalViewBackground(background))
    }
    if (PersonalGlassMode.glassEnabled) {
        val d = resources.displayMetrics.density
        // 2.38.2-beta：圆角跟随 View 真正原本的背景，保证原生 ↔ 玻璃同形，杜绝胶囊变形。
        val originalForRadius = (getTag(trueKey) as? OriginalViewBackground)?.drawable
            ?: getTag(tagKey) as? android.graphics.drawable.Drawable
        val effectiveDp = pickGlassRadiusDp(cornerRadiusDpOf(originalForRadius, d), radiusDp)
        val existing = background as? LiquidGlassDrawable
        if (existing != null &&
            kotlin.math.abs(existing.radiusPx - effectiveDp * d) < 0.5f &&
            existing.alphaBoost == alphaBoost
        ) {
            // 通透 ↔ 雾面切换：静态层材质不同，同一实例需要主动重绘一次。
            if (existing.isStyleStale()) existing.invalidateSelf()
            return
        }
        background = LiquidGlassDrawable(d, effectiveDp * d, alphaBoost)
    } else {
        // 2.22.18-beta：优先还原 View **真正原本**的背景。自动推断挂玻璃的路径传进来的
        // originalResId 统一是 firstRes（如 bg_setting_block），若原背景是水波纹/别的面板，
        // 原生风格下会被替换成一块实心卡片背景（正是「更新日志返回后出现分格线」的成因）。
        val trueOriginal = getTag(trueKey) as? OriginalViewBackground
        val original = if (trueOriginal != null) {
            trueOriginal.drawable
        } else {
            getTag(tagKey) as? android.graphics.drawable.Drawable
        }
        if (original != null && background !== original) background = original
    }
}

/**
 * 把卡片底色 alpha 按 [boost] 从「页面卡片值 [base]」抬向「弹窗目标值 [target]」。
 * boost=0 原样返回；boost>=100 到达 target（弹窗用，保证正文在虚化背景上可读）。
 * 纯函数，便于单测。
 */
internal fun boostedAlpha(base: Int, target: Int, boost: Int): Int {
    if (boost <= 0) return base.coerceIn(0, 255)
    val t = (boost.coerceAtMost(100) / 100f)
    return (base + (target - base) * t).roundToInt().coerceIn(0, 255)
}

/**
 * 雾面磨砂底的有效加实量：弹窗传 [alphaBoost]=100 保持最高不透明度；页面卡片传 0，
 * 随着模糊强度从 0→1 把 boost 抬到 [FROST_READABILITY_BOOST]，避免虚化照片透底导致白字看不清。
 * 通透（blur=0）时 boost 仍为 0，页面卡片维持原通透观感。
 */
internal fun frostedBoostFor(alphaBoost: Int, blurAmount: Float): Int {
    val blurBoost = (blurAmount.coerceIn(0f, 1f) * FROST_READABILITY_BOOST).roundToInt()
    return max(alphaBoost, blurBoost).coerceIn(0, 100)
}

/** 页面卡片在 100% 模糊时的磨砂底加实量（约 77–84% 不透明），低于弹窗的 85–92%。 */
internal const val FROST_READABILITY_BOOST = 80

/** 记忆 View 真正原本的背景；用包装对象区分「未记录」与「原背景为 null」。 */
internal class OriginalViewBackground(val drawable: Drawable?)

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
    val roots = listOf(blockRes)
    applyGlassToBlocks(roots, radiusDp)
}

/**
 * 递归取出 Drawable 的所有「实心填充色」（ARGB），用于按**色值**匹配控件背景。
 *
 * 2.22.10-beta 根因修复：旧实现按 `Drawable.ConstantState` 引用比对，但 ConstantState
 * **没有重写 equals/hashCode**（纯引用相等），而 View 从 XML inflate 出来的 background 与
 * `ContextCompat.getDrawable()` 拿到的 ConstantState 引用不同 → `byBackground` 与整个
 * `applyGlassChips` 从 2.22.4 起**从未命中过**（设置页卡片之所以生效，靠的是 style 里的
 * `tag_glass_block` 字符串标记）。改用确定性的填充色值比对。
 *
 * 覆盖：ColorDrawable / GradientDrawable(shape solid) / Inset / Layer / StateList（各状态都取）。
 * 渐变（gradient）没有 solid 填充 → 返回空，天然排除视频遮罩。
 */
internal fun solidFillColors(d: android.graphics.drawable.Drawable?): List<Int> {
    if (d == null) return emptyList()
    return when (d) {
        is android.graphics.drawable.ColorDrawable -> listOf(d.color)
        is android.graphics.drawable.GradientDrawable -> {
            // 只有 solid 填充才有色值；纯渐变（视频遮罩）返回 0 → 视为无填充。
            // getColor() 返回 ColorStateList（API 24+），取默认态色值。
            val c = d.color?.defaultColor ?: 0
            if (c != 0) listOf(c) else emptyList()
        }
        is android.graphics.drawable.InsetDrawable -> solidFillColors(d.drawable)
        // 水波纹只是点击反馈（selectableItemBackground 的白色 mask 会被误当成实心填充，
        // 匹配到 bg_qr_panel 的白色，导致列表每一行都被挂成独立小玻璃块）。整体跳过。
        is android.graphics.drawable.RippleDrawable -> emptyList()
        is android.graphics.drawable.LayerDrawable -> {
            val out = ArrayList<Int>()
            for (i in 0 until d.numberOfLayers) out += solidFillColors(d.getDrawable(i))
            out
        }
        is android.graphics.drawable.StateListDrawable -> {
            val out = ArrayList<Int>()
            for (i in 0 until d.stateCount) out += solidFillColors(d.getStateDrawable(i))
            out
        }
        else -> emptyList()
    }
}

/** 是否本项目自己挂上去的玻璃 Drawable（避免把玻璃当原背景反复处理）。 */
private fun isGlassDrawable(d: android.graphics.drawable.Drawable?): Boolean =
    d is LiquidGlassDrawable || d is GlassAccentDrawable

/**
 * 2.38.2-beta：从原生背景 Drawable 解析圆角半径（px），读不到返回 null。
 *
 * 根除「部分胶囊形状变化」的根因之一：玻璃挂载时调用方传的 radiusDp 与原生 XML
 * 的 `<corners android:radius>` 经常对不上（如首页「推荐」胶囊原生 14dp、挂玻璃传
 * 10f；批量挂载统一 10f 却命中 8dp 的 bg_panel 与 14dp 的 bg_stat_tile），
 * 导致原生 ↔ 玻璃切换瞬间圆角从 14dp 变 10dp 或反之，看起来「胶囊形状变了」。
 * 这里直接读取原始 drawable 的真实圆角，让玻璃与原生始终同形。
 *
 * 覆盖 GradientDrawable（矩形/shape）以及常见包裹层（selector / layer / inset）。
 */
internal fun cornerRadiusPxOf(d: android.graphics.drawable.Drawable?): Float? =
    // 2.38.3-beta 修复启动崩溃：SDK 28 的 GradientDrawable.getCornerRadii() 在
    // 未设置四角半径时内部直接 mRadiusArray.clone() 抛 NPE（平台原生抛出，Kotlin
    // 的 `?.` 拦不住），任何没设圆角的 shape 背景都会让启动首帧崩在 RecyclerView
    // 布局的挂玻璃流程里。这里统一兜住异常，读不到圆角就当没有，回退调用方传入值。
    runCatching { cornerRadiusPxOfInner(d) }.getOrNull()

private fun cornerRadiusPxOfInner(d: android.graphics.drawable.Drawable?): Float? = when (d) {
    null -> null
    is android.graphics.drawable.GradientDrawable -> {
        val r = runCatching { d.cornerRadius }.getOrDefault(0f)
        if (r > 0f) {
            r
        } else {
            // 四角分别指定时取最大值（胶囊/顶部圆角等），保证外轮廓一致。
            // 注意：该 getter 在个别 ROM/低版本上可能抛 NPE，交给外层 runCatching 兜底。
            val radii: FloatArray? = d.cornerRadii
            radii?.maxOrNull()?.takeIf { it > 0f }
        }
    }
    is android.graphics.drawable.InsetDrawable -> cornerRadiusPxOf(d.drawable)
    is android.graphics.drawable.LayerDrawable -> {
        (0 until d.numberOfLayers)
            .mapNotNull { runCatching { cornerRadiusPxOf(d.getDrawable(it)) }.getOrNull() }
            .maxOrNull()
    }
    is android.graphics.drawable.StateListDrawable -> {
        (0 until d.stateCount)
            .mapNotNull { runCatching { cornerRadiusPxOf(d.getStateDrawable(it)) }.getOrNull() }
            .maxOrNull()
    }
    // 水波纹/纯色/其它未知 Drawable 无圆角信息，返回 null 让调用方用传入值兜底。
    else -> null
}

/** 把解析出的 px 圆角转成 dp；非正/异常返回 null。纯函数便于单测。 */
internal fun cornerRadiusDpOf(d: android.graphics.drawable.Drawable?, density: Float): Float? {
    if (density <= 0f) return null
    val px = cornerRadiusPxOf(d) ?: return null
    if (px <= 0f) return null
    return px / density
}

/**
 * 决定最终用于玻璃的圆角 dp：优先继承原生背景的真实圆角，读不到时才用调用方传入值。
 * 纯函数便于 JVM 单测。
 */
internal fun pickGlassRadiusDp(originalDp: Float?, fallbackDp: Float): Float =
    if (originalDp != null && originalDp > 0f) originalDp else fallbackDp

/**
 * 2.22.4-beta：全局玻璃覆盖。把一组「卡片/面板类」实心背景统一挂玻璃，
 * 避免只覆盖 bg_setting_block 导致账号页统计块、更新页版本卡、弹窗等仍是实心黑块。
 *
 * 匹配依据（任一命中即挂）：
 *  1. style 打了 `tag_glass_block` 标记；
 *  2. 原始背景的**实心填充色**与 [blockRes] 任一资源的填充色相同（色值比对，确定性）。
 *
 * 已处理过的 View 用 tag 记住原背景，重复调用不会把玻璃误存成原背景。
 */
fun View.applyGlassToBlocks(blockRes: List<Int>, radiusDp: Float, mergeInside: Boolean = false) {
    if (blockRes.isEmpty()) return
    val targetColors = blockRes.flatMap { res ->
        solidFillColors(androidx.core.content.ContextCompat.getDrawable(context, res))
    }.toSet()
    val marker = context.getString(R.string.tag_glass_block)
    val tagKey = R.id.tag_original_background
    val firstRes = blockRes.first()
    fun walk(v: View) {
        val handled = v.getTag(tagKey) != null
        val bg = v.background
        val byMarker = v.tag?.toString() == marker
        val byBackground = !isGlassDrawable(bg) &&
            solidFillColors(bg).any { it in targetColors }
        // 2.22.14-beta：祖先已经是一整块玻璃时，后代不再各自挂玻璃（用户反馈
        // 「取消所有的相连小玻璃块，换成大的一整块」）。显式打标记的分组卡片例外——
        // 它是用户要的那块大玻璃本身。
        val insideGlass = mergeInside && !byMarker && v.hasGlassAncestor()
        if (insideGlass) {
            // 祖先玻璃内的内嵌强调玻璃本来就是透明态（只在按压/选中显形），
            // 不能再还原成原生实心背景（否则选中胶囊又会变回实心金黄）。
            val bgNow = v.background
            if (!(bgNow is GlassAccentDrawable && bgNow.embedded)) v.restoreNativeBackground()
        } else if (handled || byMarker || byBackground) {
            v.applyGlassStyle(radiusDp, firstRes)
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
    }
    walk(this)
}

/**
 * 玻璃强调块（2.22.9-beta）：播放大圆 / 选集格 / 清晰度档 / 立即播放按钮等原本是
 * **金黄实心 selector**（#FFC93C）。用户要明确的是「透出后面画面 + 文字图标白色半透明」——
 * 2.22.8 用 backgroundTintList 叠在不透明实心 solid 上根本透不出来（本轮「没变化」的根因），
 * 必须**整体替换背景**。本类画一块通透的深色半透明圆角玻璃（透出背景、给白字对比度），
 * 随宿主 View 的 isSelected/isPressed 切到更亮的选中态；原生风格由
 * [View.applyGlassAccentBlock] 还原原 drawable，本类不绘制。
 * 颜色由纯函数 [glassAccentColor] 计算，便于 JVM 单测。
 */
class GlassAccentDrawable(
    private val density: Float,
    val radiusDp: Float,
    /**
     * 2.22.14-beta：内嵌态。祖先已经是一整块玻璃时，子控件不该再各自成块
     * （用户反馈「取消所有的相连小玻璃块，换成大的一整块」）。内嵌态下常态
     * **完全不画**，只在按压 / 选中时显形，保留点击反馈但不再有一圈独立玻璃。
     */
    val embedded: Boolean = false,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x80FFFFFF.toInt()
    }
    private val rect = RectF()
    /**
     * 强调块也复用液态玻璃材质：通透风格下是带顶部柔光/描边的玻璃，
     * 雾面风格下是乳白磨砂玻璃，和卡片保持同一套观感（此前只画一层平涂深灰半透明，
     * 在模糊背景上看起来仍是「没覆盖玻璃」的实心块）。
     * 不设置 callback，不会注册逐帧流光，保持静态低开销。
     */
    private val material = LiquidGlassDrawable(density, radiusDp * density)
    private var alphaValue = 255

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        material.setBounds(bounds)
    }

    override fun draw(canvas: Canvas) {
        if (!PersonalGlassMode.glassEnabled) return
        val b = bounds
        if (b.isEmpty) return
        val host = callback as? android.view.View
        val highlight = host?.isSelected == true || host?.isPressed == true
        // 内嵌态：常态透明，只在按压 / 选中时给一点反馈。
        if (embedded && !highlight) return
        val rad = radiusDp * density
        if (embedded) {
            paint.color = glassAccentColor(true)
            rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            canvas.drawRoundRect(rect, rad, rad, paint)
            strokePaint.alpha = alphaValue
            val inset = strokePaint.strokeWidth / 2f
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
            canvas.drawRoundRect(rect, rad, rad, strokePaint)
            return
        }
        if (material.bounds != b) material.setBounds(b)
        material.alpha = alphaValue
        material.draw(canvas)
        if (highlight) {
            // 选中 / 按压时叠一层柔白高光 + 描边，保留可点击/选中反馈。
            paint.color = 0x40FFFFFF
            rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            canvas.drawRoundRect(rect, rad, rad, paint)
            strokePaint.alpha = alphaValue
            val inset = strokePaint.strokeWidth / 2f
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
            canvas.drawRoundRect(rect, rad, rad, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        paint.alpha = alpha
        strokePaint.alpha = alpha
        material.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * 玻璃强调块颜色：通透的深色半透明玻璃（透出后面的照片/视频），选中态更亮一点。
 *
 * 为什么不是纯白：这些块上承载的是**白色半透明文字/图标**（frostedColor 统一白化），
 * 纯白玻璃块配白字会白成一片看不清。深色半透明玻璃既实现「透明玻璃覆盖」（透出背景、
 * 不再是实心黄或实心黑），又给白字足够对比度——液态玻璃的标准做法。金黄实心被替换掉。
 * 纯函数，便于 JVM 单测。
 */
internal fun glassAccentColor(highlighted: Boolean): Int {
    val alpha = if (highlighted) 0x9E else 0x5C
    val shade = if (highlighted) 0x3A else 0x22
    return (alpha shl 24) or (shade shl 16) or (shade shl 8) or shade
}

/**
 * 给单个强调块按当前风格整体替换/还原背景，幂等。
 * 用 [R.id.tag_original_accent_bg] 记住原 drawable（**独立于面板的 tag_original_background**，
 * 否则面板先挂玻璃后，强调块会把玻璃误当成原背景存下，关闭时还原不回去）。
 * 同时处理两类金黄元素：① background 是 selector（bg_play_accent/bg_play_now…）；
 * ② Button 用 backgroundTint=accent（首页搜索按钮）——玻璃风格下清掉金黄 tint，
 * 让下面挂的半透明白玻璃透出，原生风格精确还原 tint。
 */
fun View.applyGlassAccentBlock(radiusDp: Float, embedded: Boolean = false) {
    val tagKey = R.id.tag_original_accent_bg
    val tintKey = R.id.tag_original_tint
    if (PersonalGlassMode.glassEnabled) {
        val density = resources.displayMetrics.density
        // 2.38.2-beta：优先继承原背景（含 selector）的真实圆角；Button 靠 tint 着色、
        // 原背景无圆角信息时回退传入值，保证原生 ↔ 玻璃同形。
        val originalForRadius = background.takeIf { it !is GlassAccentDrawable }
        val storedForRadius = getTag(tagKey) as? android.graphics.drawable.Drawable
        val effectiveDp = pickGlassRadiusDp(
            cornerRadiusDpOf(originalForRadius, density)
                ?: cornerRadiusDpOf(storedForRadius, density),
            radiusDp,
        )
        val existing = background as? GlassAccentDrawable
        if (existing != null &&
            kotlin.math.abs(existing.radiusDp - effectiveDp) < 0.5f &&
            existing.embedded == embedded
        ) {
            // 风格可能在通透/雾面之间切换：让玻璃材质按当前风格重绘。
            existing.invalidateSelf()
            return
        }
        if (existing == null) {
            setTag(tagKey, background)
            setTag(tintKey, OriginalViewTint(backgroundTintList))
        }
        backgroundTintList = null // 去掉金黄/深灰 tint，让玻璃 Drawable 透出
        background = GlassAccentDrawable(density, effectiveDp, embedded)
    } else {
        val original = getTag(tagKey) as? Drawable
        if (original != null && background !== original) background = original
        val marker = getTag(tintKey) as? OriginalViewTint
        if (marker != null) {
            backgroundTintList = marker.tint
            setTag(tintKey, null)
        }
    }
}

/**
 * 2.22.14-beta：祖先链上是否已经有一整块玻璃。
 *
 * 用户反馈「取消所有的相连小玻璃块，换成大的一整块」——同一张分组卡片里的行/按钮
 * 不该各自再成一块玻璃。判断到根为止，任意一层祖先挂着 [LiquidGlassDrawable] 即为 true。
 */
private fun View.hasGlassAncestor(): Boolean {
    var p: android.view.ViewParent? = parent
    while (p is View) {
        val pv: View = p
        if (isGlassDrawable(pv.background)) return true
        p = pv.parent
    }
    return false
}

/** 记忆强调块染色前的原 backgroundTintList；用包装对象区分「未处理」与「原值为 null」。 */
internal class OriginalViewTint(val tint: android.content.res.ColorStateList?)

/**
 * 把单个 View 上已挂的玻璃 / 强调玻璃还原成原生背景（幂等）。
 *
 * 2.22.12-beta：主设置页用户反馈「分的玻璃太多了，取消单独的小块玻璃，只保留囊括所有控件的
 * 大块平滑玻璃」。历史版本里行级控件被 [applyGlassToBlocks] / [applyGlassChips] 挂过玻璃，
 * 只靠「以后不再挂」不够——已挂的必须显式还原，否则它们仍是一块块小玻璃。
 */
fun View.restoreNativeBackground() {
    when (val bg = background) {
        is LiquidGlassDrawable -> {
            // 2.22.14-beta：优先还原 View 真正原本的背景（selector / ripple / null）。
            // 旧路径用 tag_original_background（传入的实心卡片资源），会把行还原成一块
            // 实心黑块——合并小玻璃时正是要避免这个。
            val trueOriginal = getTag(R.id.tag_true_original_background) as? OriginalViewBackground
            background = if (trueOriginal != null) {
                trueOriginal.drawable
            } else {
                getTag(R.id.tag_original_background) as? Drawable
            }
        }
        is GlassAccentDrawable -> {
            background = getTag(R.id.tag_original_accent_bg) as? Drawable
            val tint = getTag(R.id.tag_original_tint) as? OriginalViewTint
            if (tint != null) {
                backgroundTintList = tint.tint
                setTag(R.id.tag_original_tint, null)
            }
        }
        else -> Unit
    }
}

/**
 * 2.22.12-beta：只给「带 `tag_glass_block` 标记的分组卡片」挂玻璃，
 * 树里其余 View 上已挂的玻璃 / 强调玻璃一律还原成原生背景。
 *
 * 用户反馈「分的玻璃太多了，取消单独的小块玻璃，只保留囊括所有控件的大块平滑玻璃」。
 * 与 [applyGlassToBlocks] 的区别是：不再按背景色值推断（那条路径会把分组内的行也挂上玻璃），
 * 只认显式标记；标记之外的玻璃一律还原，保证页面只剩几块大玻璃。
 */
fun View.applyGlassToMarkedBlocks(blockRes: List<Int>, radiusDp: Float) {
    if (blockRes.isEmpty()) return
    val marker = context.getString(R.string.tag_glass_block)
    val firstRes = blockRes.first()
    fun walk(v: View) {
        if (v.tag?.toString() == marker) {
            v.applyGlassStyle(radiusDp, firstRes)
        } else {
            v.restoreNativeBackground()
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
    }
    walk(this)
}

/**
 * 2.22.14-beta：兜底合并 —— 把「祖先已经是整块玻璃」的 View 上残留的小玻璃一律还原。
 *
 * 用户反馈「取消所有的相连小玻璃块，换成大的一整块」。页面里玻璃可能来自多条路径
 * （[applyGlassToBlocks] / [applyGlassChips] / 子类直接调 [applyGlassStyle]），
 * 逐条路径加判断容易漏；这里在全部挂载跑完之后统一扫一遍，只要祖先链上已有玻璃
 * 就把当前 View 的玻璃还原成原生背景。
 *
 * 显式打了 `tag_glass_block` 标记的分组卡片不还原——那正是用户要的那块大玻璃。
 */
fun View.mergeGlassIntoAncestors() {
    val marker = context.getString(R.string.tag_glass_block)
    fun walk(v: View) {
        val bgNow = v.background
        val embeddedAccent = bgNow is GlassAccentDrawable && bgNow.embedded
        if (v.tag?.toString() != marker && !embeddedAccent && v.hasGlassAncestor()) {
            v.restoreNativeBackground()
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
    }
    walk(this)
}

/**
 * 递归给一棵视图树里所有「金黄/深灰实心块」整体替换为玻璃：按原始背景的**实心填充色**
 * 匹配 [chipRes]（如 bg_quality_chip / bg_episode_cell / bg_play_accent / bg_play_now），
 * 命中即 [View.applyGlassAccentBlock]。
 *
 * 2.22.10-beta 根因修复：此前按 `constantState` 引用比对，但 ConstantState 没有重写
 * equals/hashCode（纯引用相等），XML inflate 的 background 与 `ContextCompat.getDrawable()`
 * 拿到的引用不同 → **从未命中过**（用户连续三轮反馈「没有变化」的真凶）。改用色值比对。
 *
 * 2.22.9-beta 起不再用 tint 叠加（叠在不透明实心 solid 上透不出背景），改为整体替换背景。
 * RecyclerView 会额外挂子项挂载监听，滚动出来的新档位同样生效。
 */
fun View.applyGlassChips(
    chipRes: List<Int>,
    radiusDp: Float = 8f,
    excludeIds: Set<Int> = emptySet(),
    mergeInside: Boolean = false,
) {
    if (chipRes.isEmpty()) return
    val targetColors = chipRes.flatMap { res ->
        solidFillColors(androidx.core.content.ContextCompat.getDrawable(context, res))
    }.toSet()
    if (targetColors.isEmpty()) return
    fun applyTo(v: View) {
        // 2.22.13-beta：排除名单里的 View 整棵子树跳过（如首页底栏 Tab——它们长在
        // 已经是一整块玻璃的 tabBar 上，选中胶囊再单独成块会显得碎）。
        if (excludeIds.isNotEmpty() && v.id in excludeIds) {
            v.restoreNativeBackground()
            return
        }
        val bg = v.background
        val byBackground = !isGlassDrawable(bg) &&
            solidFillColors(bg).any { it in targetColors }
        // Button 用 backgroundTint=accent（如首页「搜索」）：背景 drawable 不是 accent 资源，
        // 但 tint 默认色是金黄。这类也走玻璃替换——清掉金黄 tint + 挂半透明白玻璃。
        val byAccentTint = isAccentTint(v.backgroundTintList)
        // 2.22.22-beta：原生风格下也必须处理「已经是 GlassAccentDrawable」的控件——
        // 此前 byBackground 因 isGlassDrawable 为 false 直接跳过它，切回原生时
        // 强调块（个性化页 chip / 底部「完成」/ 分段胶囊等）既不再绘制也没还原原背景，
        // 整块消失。这里无条件把这类 View 交给 applyGlassAccentBlock：
        // 玻璃态幂等跳过，原生态按 tag_original_accent_bg 精确还原。
        if (bg is GlassAccentDrawable || byBackground || byAccentTint) {
            // 2.22.14-beta：祖先已是一整块玻璃时改走内嵌态（常态透明、只在按压/选中显形），
            // 不再让每个相连的子控件各自成一块玻璃。
            v.applyGlassAccentBlock(radiusDp, embedded = mergeInside && v.hasGlassAncestor())
        }
        if (v is androidx.recyclerview.widget.RecyclerView) {
            if (v.getTag(R.id.tag_chip_list_hooked) != true) {
                v.setTag(R.id.tag_chip_list_hooked, true)
                v.addOnChildAttachStateChangeListener(
                    object : androidx.recyclerview.widget.RecyclerView.OnChildAttachStateChangeListener {
                        override fun onChildViewAttachedToWindow(child: View) {
                            walkChip(child, targetColors, excludeIds, mergeInside) {
                                it.applyGlassAccentBlock(
                                    radiusDp,
                                    embedded = mergeInside && it.hasGlassAncestor(),
                                )
                            }
                        }
                        override fun onChildViewDetachedFromWindow(child: View) = Unit
                    },
                )
            }
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) applyTo(v.getChildAt(i))
        }
    }
    applyTo(this)
}

/**
 * 判断 View 的背景 tint 是否为金黄色强调色（如 Button 的 backgroundTint=@color/accent）。
 * 判定：默认态颜色 r 高、g 中、b 低（金黄特征），且完全不透明。纯函数近似，便于单测。
 */
internal fun isAccentTint(tint: android.content.res.ColorStateList?): Boolean {
    val c = tint?.defaultColor ?: return false
    return isAccentColorInt(c)
}

/** [isAccentTint] 的纯函数核心，接收 ARGB 色值，便于 JVM 单测。 */
internal fun isAccentColorInt(c: Int): Boolean {
    if (((c ushr 24) and 0xFF) < 0xF0) return false
    val r = (c ushr 16) and 0xFF
    val g = (c ushr 8) and 0xFF
    val b = c and 0xFF
    return r >= 0xD0 && g in 0x80..0xE0 && b <= 0x70
}

private fun walkChip(
    v: View,
    targetColors: Set<Int>,
    excludeIds: Set<Int>,
    mergeInside: Boolean,
    act: (View) -> Unit,
) {
    if (excludeIds.isNotEmpty() && v.id in excludeIds) return
    val bg = v.background
    if ((!isGlassDrawable(bg) && solidFillColors(bg).any { it in targetColors }) ||
        isAccentTint(v.backgroundTintList)
    ) {
        act(v)
    }
    if (v is android.view.ViewGroup) {
        for (i in 0 until v.childCount) {
            walkChip(v.getChildAt(i), targetColors, excludeIds, mergeInside, act)
        }
    }
}

/**
 * 递归清掉视图树里的实色背景，让外层玻璃透出后面画面。
 *
 * 2.22.15-beta：从 [WatchAlertDialogs] 的私有实现提成顶层通用函数，供筛选全屏面板、
 * 个性化外观页等「独立 Dialog / 不走基类挂载」的场景复用。白名单一致：
 * 保留自己的玻璃、selector / ripple（点击反馈），其余实色一律清空。
 */
internal fun View.clearOpaqueBackgrounds() {
    val bg = background
    if (bg != null && shouldKeepOpaqueBackground(bg).not()) {
        background = null
    }
    if (this is android.view.ViewGroup) {
        for (i in 0 until childCount) {
            getChildAt(i).clearOpaqueBackgrounds()
        }
    }
}

private fun shouldKeepOpaqueBackground(d: Drawable): Boolean {
    if (d is LiquidGlassDrawable || d is GlassAccentDrawable) return true
    if (d is android.graphics.drawable.StateListDrawable ||
        d is android.graphics.drawable.RippleDrawable
    ) return true
    return false
}
