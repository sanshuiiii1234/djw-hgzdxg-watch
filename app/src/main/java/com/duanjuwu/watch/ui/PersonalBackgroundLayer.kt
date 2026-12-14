// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver

/**
 * 把个性化照片背景铺到 Activity 的 window，并在布局完成后给前景文字施加玻璃描边。
 *
 * 背景用「照片 centerCrop + 从上到下的深色 scrim」：scrim 保证白字/金色图标在任意照片上都可读，
 * 也让液态玻璃控件（半透明深色）叠上去仍成立。纯 Canvas 绘制，不用系统模糊（minSdk 24）。
 */
object PersonalBackgroundLayer {
    /** 惰性创建，避免 JVM 单测（无 Looper）加载本 object 时初始化失败。 */
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 把照片设为 window 背景。传 null 恢复默认（由主题 windowBackground 提供）。
     */
    fun install(activity: Activity, bitmap: Bitmap?) {
        if (bitmap == null) {
            activity.window.setBackgroundDrawable(null)
            return
        }
        @Suppress("DEPRECATION")
        activity.window.setBackgroundDrawable(PhotoBackdropDrawable(bitmap))
    }

    /**
     * 在视图树布局完成后对前景施加/还原玻璃描边。
     * 用 pre-draw 监听而非立即遍历——onCreate 时子 View 未必已 measure，
     * 但 textSize/shadow 与 measure 无关，post 一次即可覆盖绝大多数情况；
     * 再挂一次性 OnGlobalLayoutListener 兜底布局后才 attach 的视图。
     */
    fun applyForegroundWhenReady(
        activity: Activity,
        enabled: Boolean,
        strength: Float,
    ) {
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        val density = activity.resources.displayMetrics.density
        val apply = Runnable {
            GlassForeground.apply(root, enabled, strength, density)
        }
        if (root.isLaidOut && !root.isLayoutRequested) {
            apply.run()
        } else {
            root.viewTreeObserver.addOnGlobalLayoutListener(
                object : ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                        apply.run()
                    }
                },
            )
        }
        // 下一帧再补一次，覆盖 RecyclerView 等延迟绑定的子项。
        mainHandler.post(apply)
    }

    /** 照片 + 深色渐变的背景 Drawable。 */
    private class PhotoBackdropDrawable(bitmap: Bitmap) : Drawable() {
        private val bitmapW = bitmap.width
        private val bitmapH = bitmap.height
        private val bitmapShader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = bitmapShader }
        private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private var scrimShader: android.graphics.LinearGradient? = null
        private var lastW = -1
        private var lastH = -1
        private val matrix = android.graphics.Matrix()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty || bitmapW <= 0 || bitmapH <= 0) return
            val w = b.width()
            val h = b.height()

            // centerCrop：按覆盖屏幕所需的缩放把照片画居中。
            val crop = centerCrop(bitmapW, bitmapH, w, h)
            matrix.setScale(crop[0], crop[0])
            matrix.postTranslate(b.left + crop[1], b.top + crop[2])
            bitmapShader.setLocalMatrix(matrix)
            canvas.save()
            canvas.clipRect(b)
            canvas.drawRect(b, bitmapPaint)

            // scrim：顶部更暗（状态栏/标题），底部略暗（底栏），中间最亮。
            if (lastW != w.toInt() || lastH != h.toInt()) {
                lastW = w.toInt()
                lastH = h.toInt()
                scrimShader = android.graphics.LinearGradient(
                    0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
                    intArrayOf(
                        Color.argb(0x9A, 0x00, 0x00, 0x00),
                        Color.argb(0x4D, 0x00, 0x00, 0x00),
                        Color.argb(0x8F, 0x00, 0x00, 0x00),
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            scrimPaint.shader = scrimShader
            canvas.drawRect(b, scrimPaint)
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) { bitmapPaint.alpha = alpha; scrimPaint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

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
