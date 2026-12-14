// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import android.media.MediaCodecList

/**
 * bytevc2（字节 VVC / H.266 变体）能力探测。
 *
 * 现实约束，决定了这里只能做「能力探测 + 开关」，而不是「假装能解」：
 * - 内置 ijkplayer 的 FFmpeg 仅含 h264 / hevc，没有 vvc 解码器，软解这条路不存在；
 * - 唯一可能的路径是厂商在系统里注册了 bytevc2 / vvc / h266 的 MediaCodec 硬解。
 *
 * 因此：没有解码器时仍然丢弃 bytevc2 档，避免保留一个必然黑屏的档位；
 * 即使有，也强制 ≤720p —— 1080p 的 VVC 在这类 SoC 上必定严重掉帧。
 */
object ByteVc2Support {

    /** 允许保留的最高档；1080 的 bytevc2 不保留。 */
    const val MAX_HEIGHT = 720

    @Volatile
    private var userEnabled = false

    @Volatile
    private var decoderProbed = false

    @Volatile
    private var decoderAvailable = false

    fun setUserEnabled(enabled: Boolean) {
        userEnabled = enabled
    }

    fun isUserEnabled(): Boolean = userEnabled

    /** 系统是否注册了 bytevc2 解码器。只探测一次，结果缓存。 */
    fun hasDecoder(): Boolean {
        if (decoderProbed) return decoderAvailable
        decoderProbed = true
        decoderAvailable = runCatching {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.supportedTypes.any { type ->
                    type.contains("bytevc2", ignoreCase = true) ||
                        type.contains("vvc", ignoreCase = true) ||
                        type.contains("h266", ignoreCase = true)
                }
            }
        }.getOrDefault(false)
        return decoderAvailable
    }

    /**
     * 解析阶梯时是否保留该档。
     * [quality] 为上游声明的高度，<=0 表示未声明，按可保留处理，由播放器侧再兜底。
     */
    fun shouldKeep(quality: Int): Boolean {
        if (!userEnabled) return false
        if (!hasDecoder()) return false
        return quality <= 0 || quality <= MAX_HEIGHT
    }

    /** 设置页展示用：说明本机到底能不能解。 */
    fun statusText(): String = when {
        !hasDecoder() -> "本机没有 bytevc2 解码器"
        !userEnabled -> "已关闭"
        else -> "已开启（≤${MAX_HEIGHT}p）"
    }
}
