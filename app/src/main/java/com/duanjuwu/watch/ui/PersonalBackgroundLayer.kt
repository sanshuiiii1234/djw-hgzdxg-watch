// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * 把个性化照片背景铺到 Activity 的 window，并在布局完成后给前景文字施加玻璃描边。
 *
 * 背景用「照片 centerCrop + 从上到下的深色 scrim」：scrim 保证白字/金色图标在任意照片上都可读，
 * 也让液态玻璃控件（半透明深色）叠上去仍成立。纯 Canvas 绘制，不用系统模糊（minSdk 24）。
 *
 * 性能（2.22.2-beta）：照片 + scrim **整块预渲染成一张 Bitmap**，之后每帧只 `drawBitmap`；
 * 旧实现每帧重算 centerCrop 矩阵 + 两次全屏渐变/贴图着色器，是掉帧的主要来源之一。
 */
object PersonalBackgroundLayer {
    /** 惰性创建，避免 JVM 单测（无 Looper）加载本 object 时初始化失败。 */
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    /** 内容容器与页面根布局的原始背景，用于还原（关闭照片背景时原样恢复）。 */
    private val originalBackgrounds = WeakHashMap<View, Drawable?>()

    /**
     * 最近一次合成的整屏背景（照片/模糊 + scrim）。
     *
     * 每个 Activity 都有自己的 content 与 Drawable，之前每进一页都要在首帧重新做一次
     * centerCrop/模糊/渐变合成；手表上这会拖慢进入转场（动画帧被首帧绘制卡住、看起来跳帧）。
     * 页面大小 / 照片 / 风格 / 模糊强度都相同时直接复用同一张只读 Bitmap。
     * 单条缓存即可覆盖「首页 ↔ 设置」这类相邻页面转场；源图或参数变化会立即重建。
     */
    private var cachedBackdrop: Bitmap? = null
    private var cachedBackdropKey: Int = 0
    private var cachedBackdropSource: Bitmap? = null

    /**
     * 把照片铺到内容容器（`android.R.id.content`）上。传 null 恢复默认纯黑。
     *
     * 为什么不是 window 背景：`PageAnim.ensureOpaque` 会给 content 容器填 `@color/bg`，
     * 各页面根布局也自带不透明 `@color/bg`，两层都会把 window 背景盖住（照片看不见）。
     * content 容器本身是全宽、且页面转场位移的就是它——照片铺这一层既不被遮挡，转场也自然。
     *
     * 同一张 bitmap 重复调用不会重建 Drawable（避免转场中重复预渲染）。
     */
    fun install(activity: Activity, bitmap: Bitmap?) {
        val content = activity.findViewById<View>(android.R.id.content) as? ViewGroup ?: return
        if (!originalBackgrounds.containsKey(content)) {
            originalBackgrounds[content] = content.background
        }
        val existing = content.background as? PhotoBackdropDrawable
        val blur = PersonalGlassMode.blurStrength.coerceIn(0f, 1f)
        if (bitmap == null) {
            content.background = originalBackgrounds[content]
        } else if (existing == null || existing.source !== bitmap ||
            existing.styleAtCreate != PersonalGlassMode.style
        ) {
            // 风格（通透/雾面）变化时重建：既重算预渲染缓存，也借 setBackground 触发整层重绘。
            content.background = PhotoBackdropDrawable(bitmap, activity.resources.displayMetrics.density)
        } else if (existing.blurAtCreate != blur) {
            // 同一风格下拖动模糊滑块：保留 Drawable，仅标记强度并重绘（draw 内按 key 重算缓存）。
            existing.blurAtCreate = blur
            existing.invalidateSelf()
        }

        // 页面根布局自带不透明 @color/bg：有照片时置透明让照片透出来，无照片时还原。
        val root = if (content.childCount > 0) content.getChildAt(0) else null
        if (root != null) {
            if (!originalBackgrounds.containsKey(root)) {
                originalBackgrounds[root] = root.background
            }
            val want = if (bitmap == null) originalBackgrounds[root] else null
            if (root.background !== want) root.background = want
        }
    }

    /**
     * 在视图树布局完成后对前景施加/还原玻璃质感。
     * 用 pre-draw 监听而非立即遍历——onCreate 时子 View 未必已 measure，
     * 但 textSize/shadow 与 measure 无关，post 一次即可覆盖绝大多数情况；
     * 再挂一次性 OnGlobalLayoutListener 兜底布局后才 attach 的视图。
     *
     * @param enabled 是否施加描边字（仍由「玻璃描边字」开关 + 是否有照片决定）。
     * @param strength 描边强度 0..1。
     * @param frosted 是否把文字/图标统一成白色半透明。2.22.3-beta 起与 [enabled] 解耦：
     * 只要切到玻璃风格就生效，不再要求必须选照片——用户反馈「切了透明玻璃，
     * 字体图标没跟着变」。
     */
    /** 每个页面待执行的延后前景补跑（覆盖式排期，避免 onContentChanged + onResume 各排一遍）。 */
    private val pendingForeground = WeakHashMap<View, Runnable>()

    fun applyForegroundWhenReady(
        activity: Activity,
        enabled: Boolean,
        strength: Float,
        frosted: Boolean = enabled,
        whiteFeedback: Boolean = frosted,
    ) {
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        val density = activity.resources.displayMetrics.density
        val applyNow = Runnable {
            GlassForeground.apply(root, enabled, strength, density)
            GlassForeground.applyFrosted(root, frosted, 1f)
            // 2.22.13-beta：滑块 / 开关 / 单选圈的金黄 tint 同样去色，与文字图标一致。
            GlassForeground.applyAccentControls(root, frosted)
            // 2.22.21-beta：点击反馈 —— 原生保持金黄，玻璃风格改半透明白。
            GlassForeground.applyRippleFeedback(root, whiteFeedback)
            // 2.22.24-beta：滚动到边缘的过度滚动发光 —— 同样按风格：原生金黄、玻璃白色。
            GlassForeground.applyEdgeGlowFeedback(root, whiteFeedback)
            // 2.22.25-beta：下拉刷新圈 / 各处转圈加载圈 —— 原生金黄、玻璃白色。
            GlassForeground.applyProgressFeedback(root, whiteFeedback)
        }
        // 2.22.10-beta：原先只靠「已布局则立即跑 / 否则等 OnGlobalLayout」+ 一次 post，
        // 实测页面 onContentChanged 阶段常两者都不触发（root 未 layout 且监听被后续
        // 布局挤掉），导致金黄标题/图标始终没被白化。现在**同步先跑一次**，不依赖任何时机。
        applyNow.run()
        if (!root.isLaidOut || root.isLayoutRequested) {
            root.viewTreeObserver.addOnGlobalLayoutListener(
                object : ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                        applyNow.run()
                    }
                },
            )
        }
        // 兜底：异步绑定的内容（列表数据到位、ViewStub 展开）再补一次。
        // 同树只保留一个排期；若正赶上整页转场（230ms 位移），先避让到转场结束再跑，
        // 否则六趟整树遍历会把大屏转场的帧吃掉一半，看起来只剩几帧就跳到终点。
        pendingForeground.remove(root)?.let { mainHandler.removeCallbacks(it) }
        val deferred = object : Runnable {
            private var tries = 0
            override fun run() {
                if (PageAnim.isAnimating() && tries < 60) {
                    tries++
                    mainHandler.postDelayed(this, 60L)
                    return
                }
                pendingForeground.remove(root)
                applyNow.run()
            }
        }
        pendingForeground[root] = deferred
        mainHandler.postDelayed(deferred, 240L)
    }

    /** 照片 + 深色渐变的背景 Drawable（整块预渲染，逐帧只贴图）。 */
    private class PhotoBackdropDrawable(val source: Bitmap, private val density: Float) : Drawable() {
        /** 创建时所属的视觉风格，供 [install] 判断是否需要重建（风格切换必须重绘）。 */
        val styleAtCreate: Int = PersonalGlassMode.style
        /** 绘制时记录的模糊强度，供 [install] 检测滑块变化并触发重绘。 */
        var blurAtCreate: Float = PersonalGlassMode.blurStrength.coerceIn(0f, 1f)
        private val bitmapW = source.width
        private val bitmapH = source.height
        private var prerendered: Bitmap? = null
        private var prerenderKey: Int = 0
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private var alphaValue = 255

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty || bitmapW <= 0 || bitmapH <= 0) return
            val w = b.width()
            val h = b.height()
            if (w <= 0 || h <= 0) return
            val key = backdropKeyOf(
                w, h, PersonalGlassMode.style,
                (PersonalGlassMode.blurStrength.coerceIn(0f, 1f) * 100f).roundToInt(),
            )
            var layer = prerendered
            if (layer == null || layer.isRecycled || prerenderKey != key) {
                layer = prerender(b, w, h)
                prerendered = layer
                prerenderKey = key
            }
            paint.alpha = alphaValue
            canvas.drawBitmap(layer, b.left.toFloat(), b.top.toFloat(), paint)
        }

        /**
         * 照片 centerCrop + scrim 一次性合成，尺寸/模糊强度不变就复用。
         * 模糊强度 > 0 时先走 [BackdropBlur] 预模糊再叠 scrim；scrim 随强度从通透过渡到雾面。
         */
        private fun prerender(b: Rect, w: Int, h: Int): Bitmap {
            val bgStyle = PersonalGlassMode.style
            val strength = PersonalGlassMode.blurStrength.coerceIn(0f, 1f)
            val key = backdropKeyOf(w, h, bgStyle, (strength * 100f).roundToInt())
            cachedBackdrop?.let { cached ->
                if (!cached.isRecycled && cachedBackdropKey == key && cachedBackdropSource === source) {
                    return cached
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            if (PersonalGlassMode.hasBlurFor(bgStyle, strength)) {
                // 缩小 → 三遍盒式模糊 → 放大铺满：整张背景只算这一次，随后缓存。
                // 通透与雾面共用这一个强度；雾面只是默认更糊且卡片为磨砂材质。
                val blurred = BackdropBlur.blurPhoto(source, w, h, density, strength)
                canvas.drawBitmap(
                    blurred,
                    null,
                    RectF(0f, 0f, w.toFloat(), h.toFloat()),
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
            } else {
                val crop = centerCrop(bitmapW, bitmapH, w, h)
                val matrix = android.graphics.Matrix()
                matrix.setScale(crop[0], crop[0])
                matrix.postTranslate(crop[1], crop[2])
                val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = android.graphics.BitmapShader(
                        source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP,
                    ).also { it.setLocalMatrix(matrix) }
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), photoPaint)
            }

            // scrim：顶部更暗（状态栏/标题），底部略暗（底栏），中间最亮。
            // 玻璃风格下减轻遮罩，让照片更清晰、卡片更通透；雾面风格背景已柔化，
            // 中间再略轻一点让雾色透出，文字靠玻璃描边与卡片底保证可读。
            val (topA, midA, botA) = if (!PersonalGlassMode.glassEnabledFor(bgStyle)) {
                Triple(0x9A, 0x4D, 0x8F)
            } else {
                // 通透 scrim (0x78/0x2E/0x70) → 雾面 scrim (0x76/0x28/0x74) 随滑块线性过渡。
                fun mix(clear: Int, frost: Int): Int =
                    (clear + (frost - clear) * strength).roundToInt()
                Triple(mix(0x78, 0x76), mix(0x2E, 0x28), mix(0x70, 0x74))
            }
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(
                        Color.argb(topA, 0x00, 0x00, 0x00),
                        Color.argb(midA, 0x00, 0x00, 0x00),
                        Color.argb(botA, 0x00, 0x00, 0x00),
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
            cachedBackdrop = out
            cachedBackdropKey = key
            cachedBackdropSource = source
            return out
        }

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            prerendered = null
        }

        override fun setAlpha(alpha: Int) {
            alphaValue = alpha.coerceIn(0, 255)
            invalidateSelf()
        }
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    /**
     * 背景预渲染缓存 key：尺寸或视觉风格（原生/通透/雾面）任一变化都要重新合成。
     * 纯函数便于单测。
     */
    internal fun backdropKeyOf(w: Int, h: Int, style: Int, blurPercent: Int = 0): Int =
        ((w * 31 + h) * 3 + style.coerceIn(0, 2)) * 101 + blurPercent.coerceIn(0, 100)

    /**
     * 计算把 src 按 centerCrop 铺满 dst 的缩放与偏移，纯函数便于单测。
     * 返回 [scale, dx, dy]（dx/dy 是相对 dst 左上角的偏移）。
     */
    fun centerCrop(srcW: Int, srcH: Int, dstW: Int, dstH: Int): FloatArray {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return floatArrayOf(1f, 0f, 0f)
        val scale = maxOf(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
        val dx = (dstW - srcW * scale) / 2f
        val dy = (dstH - srcH * scale) / 2f
        return floatArrayOf(scale, dx, dy)
    }
}
