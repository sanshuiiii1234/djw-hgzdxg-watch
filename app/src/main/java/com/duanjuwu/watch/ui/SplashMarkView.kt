// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R

/**
 * 开屏标识：使用新版品牌图标（深紫灰立体圆角方底 + 金色立体播放三角）。
 * 与桌面图标、应用内品牌占位共用同一套视觉，保证全应用一致。
 * 用 drawable-nodpi 的高清位图，避免矢量无法还原的立体高光/阴影。
 */
class SplashMarkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val mark: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_splash_mark)

    override fun onDraw(canvas: Canvas) {
        val d = mark ?: return
        val size = minOf(width, height)
        if (size <= 0) return
        val left = (width - size) / 2
        val top = (height - size) / 2
        d.setBounds(left, top, left + size, top + size)
        d.draw(canvas)
    }
}
