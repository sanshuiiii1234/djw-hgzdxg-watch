// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * 开屏标识：与桌面图标同一套语言 —— 炭黑圆角方底 + 金色镂空播放三角。
 * 全部矢量绘制，冷启动不再解码大图，也不会沿用上游图。
 */
class SplashMarkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val bodyRect = RectF(28f, 28f, 228f, 228f)

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            28f, 28f, 228f, 228f,
            0xFF2B2B31.toInt(), 0xFF0A0A0C.toInt(),
            Shader.TileMode.CLAMP,
        )
    }

    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        color = 0x66FFC93C
    }

    private val triangle = Path().apply {
        moveTo(86f, 74f)
        lineTo(178f, 128f)
        lineTo(86f, 182f)
        close()
    }

    private val trianglePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 11f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = 0xFFFFC93C.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height)
        if (size == 0) return

        val scale = size / 256f
        val saveCount = canvas.save()
        canvas.translate((width - size) / 2f, (height - size) / 2f)
        canvas.scale(scale, scale)

        canvas.drawRoundRect(bodyRect, 56f, 56f, bodyPaint)
        canvas.drawRoundRect(bodyRect, 56f, 56f, edgePaint)
        canvas.drawPath(triangle, trianglePaint)

        canvas.restoreToCount(saveCount)
    }
}
