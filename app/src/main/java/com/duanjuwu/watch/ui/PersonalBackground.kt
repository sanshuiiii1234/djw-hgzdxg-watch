// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import kotlin.math.max

/**
 * 个性化背景：把用户在相册选的照片复制进应用私有目录并压缩，
 * 避免 content:// URI 在重启后失效，也控制手表上的内存占用。
 */
object PersonalBackground {
    const val FILE_NAME = "personal_bg.jpg"
    /** 解码目标最长边（px）；手表屏幕小，超过纯属浪费内存。 */
    const val MAX_EDGE_PX = 1600
    private const val JPEG_QUALITY = 82

    /** 应用私有目录下的背景文件。 */
    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    /**
     * 按最长边约束计算 inSampleSize（2 的幂），纯函数便于单测。
     * 返回 >=1；src 任一维 <=0 时返回 1。
     */
    fun sampleSize(srcW: Int, srcH: Int, maxEdge: Int = MAX_EDGE_PX): Int {
        if (srcW <= 0 || srcH <= 0 || maxEdge <= 0) return 1
        val longest = max(srcW, srcH)
        if (longest <= maxEdge) return 1
        var sample = 1
        while (longest / (sample * 2) >= maxEdge) sample *= 2
        return sample
    }

    /**
     * 读取 content:// URI 的原始尺寸（不占大内存，只解边界）。
     */
    private fun readDimensions(context: Context, uri: Uri): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        return opts.outWidth to opts.outHeight
    }

    /**
     * 把选中的照片压缩后原子地写入私有目录，成功返回目标文件，失败返回 null。
     * 先写临时文件再 rename，避免写一半被中断留下坏图。
     */
    fun import(context: Context, uri: Uri): File? {
        val (w, h) = readDimensions(context, uri)
        if (w <= 0 || h <= 0) return null
        val sample = sampleSize(w, h)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        val target = file(context)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        return try {
            tmp.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            bitmap.recycle()
            if (tmp.exists() && tmp.length() > 0L && tmp.renameTo(target)) target else null
        } catch (t: Throwable) {
            try { bitmap.recycle() } catch (_: Throwable) {}
            tmp.delete()
            null
        }
    }

    /** 删除背景文件。 */
    fun clear(context: Context): Boolean {
        val f = file(context)
        return if (f.exists()) f.delete() else true
    }

    /** 解码已保存的背景文件；不存在或损坏返回 null。 */
    fun decode(context: Context): Bitmap? {
        val f = file(context)
        if (!f.exists()) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (_: Throwable) {
            null
        }
    }
}
