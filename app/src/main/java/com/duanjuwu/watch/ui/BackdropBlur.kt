// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 「雾面玻璃」风格的背景预模糊：在缩略图上做三遍分离式盒式模糊（近似高斯），
 * 再放大贴回全屏。纯像素运算，API 24 全版本可用，不依赖 API 31 的 RenderEffect。
 *
 * 只在背景预渲染（换照片 / 改尺寸 / 切风格）时算一次并缓存成 Bitmap，
 * 滚动与播放期间零额外开销；W527 / 8541E 这类手表也能安全使用。
 */
internal object BackdropBlur {
    /** 缩略图长边上限（px）。模糊抹掉细节，160 已足够柔，且计算量极小。 */
    const val MAX_EDGE_PX = 160

    /** 屏幕上的目标等效模糊半径（dp）。 */
    const val RADIUS_DP = 12f

    /** 盒式模糊遍数：3 遍近似高斯分布。 */
    private const val PASSES = 3

    /** 缩略图缩放比（<= 1；小图不放大）。 */
    fun scaleFor(width: Int, height: Int, maxEdge: Int = MAX_EDGE_PX): Float {
        val longEdge = max(width, height)
        if (longEdge <= 0 || maxEdge <= 0) return 1f
        return if (longEdge > maxEdge) maxEdge.toFloat() / longEdge else 1f
    }

    /**
     * 缩略图上的盒式模糊半径（px）：按缩放比与强度折算，满强度时屏幕等效半径约 [RADIUS_DP]。
     * [strength] 0..1，0 表示不模糊（返回 0）；>0 时至少 2px，保证最轻档也平滑。
     */
    fun radiusFor(
        smallWidth: Int,
        smallHeight: Int,
        density: Float,
        scale: Float,
        strength: Float = 1f,
    ): Int {
        val amount = strength.coerceIn(0f, 1f)
        if (amount <= 0f) return 0
        val shortEdge = minOf(smallWidth, smallHeight).coerceAtLeast(1)
        val wanted = (RADIUS_DP * amount * density.coerceAtLeast(1f) * scale).roundToInt()
        return wanted.coerceIn(2, max(2, shortEdge / 3))
    }

    /**
     * 把照片按 [outWidth]x[outHeight] 比例 centerCrop 后缩小并做三遍盒式模糊。
     * 返回的小图长边不超过 [MAX_EDGE_PX]，可直接放大绘制（全屏背景）或作为预览。
     */
    fun blurPhoto(
        source: Bitmap,
        outWidth: Int,
        outHeight: Int,
        density: Float,
        strength: Float = 1f,
    ): Bitmap {
        val w = outWidth.coerceAtLeast(1)
        val h = outHeight.coerceAtLeast(1)
        val scale = scaleFor(w, h)
        val sw = (w * scale).roundToInt().coerceAtLeast(1)
        val sh = (h * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(small)
        val crop = PersonalBackgroundLayer.centerCrop(source.width, source.height, sw, sh)
        val matrix = Matrix()
        matrix.setScale(crop[0], crop[0])
        matrix.postTranslate(crop[1], crop[2])
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.BitmapShader(
                source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP,
            ).also { it.setLocalMatrix(matrix) }
        }
        canvas.drawRect(0f, 0f, sw.toFloat(), sh.toFloat(), paint)

        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val radius = radiusFor(sw, sh, density, scale, strength)
        if (radius > 0) blurArgb(pixels, sw, sh, radius)
        small.setPixels(pixels, 0, sw, 0, 0, sw, sh)
        return small
    }

    /** 原地多遍分离式盒式模糊（边界 clamp 到最近像素）。纯 IntArray 运算，便于 JVM 单测。 */
    fun blurArgb(pixels: IntArray, width: Int, height: Int, radius: Int) {
        if (width <= 0 || height <= 0 || radius <= 0) return
        if (pixels.size < width * height) return
        val tmp = IntArray(width * height)
        repeat(PASSES) {
            blurHorizontal(pixels, tmp, width, height, radius)
            blurVertical(tmp, pixels, width, height, radius)
        }
    }

    private fun blurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val win = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var a = 0
            var rr = 0
            var gg = 0
            var bb = 0
            for (i in -r..r) {
                val c = src[row + i.coerceIn(0, w - 1)]
                a += (c ushr 24) and 0xFF
                rr += (c ushr 16) and 0xFF
                gg += (c ushr 8) and 0xFF
                bb += c and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = ((a / win) shl 24) or
                    ((rr / win) shl 16) or
                    ((gg / win) shl 8) or
                    (bb / win)
                val outC = src[row + (x - r).coerceIn(0, w - 1)]
                val inC = src[row + (x + r + 1).coerceIn(0, w - 1)]
                a += ((inC ushr 24) and 0xFF) - ((outC ushr 24) and 0xFF)
                rr += ((inC ushr 16) and 0xFF) - ((outC ushr 16) and 0xFF)
                gg += ((inC ushr 8) and 0xFF) - ((outC ushr 8) and 0xFF)
                bb += (inC and 0xFF) - (outC and 0xFF)
            }
        }
    }

    private fun blurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val win = 2 * r + 1
        for (x in 0 until w) {
            var a = 0
            var rr = 0
            var gg = 0
            var bb = 0
            for (i in -r..r) {
                val c = src[i.coerceIn(0, h - 1) * w + x]
                a += (c ushr 24) and 0xFF
                rr += (c ushr 16) and 0xFF
                gg += (c ushr 8) and 0xFF
                bb += c and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((a / win) shl 24) or
                    ((rr / win) shl 16) or
                    ((gg / win) shl 8) or
                    (bb / win)
                val outC = src[(y - r).coerceIn(0, h - 1) * w + x]
                val inC = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                a += ((inC ushr 24) and 0xFF) - ((outC ushr 24) and 0xFF)
                rr += ((inC ushr 16) and 0xFF) - ((outC ushr 16) and 0xFF)
                gg += ((inC ushr 8) and 0xFF) - ((outC ushr 8) and 0xFF)
                bb += (inC and 0xFF) - (outC and 0xFF)
            }
        }
    }
}
