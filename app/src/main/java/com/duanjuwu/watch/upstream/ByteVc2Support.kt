// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import android.media.MediaCodecList
import android.os.Build

/**
 * bytevc2（字节 VVC / H.266 变体）能力探测。
 *
 * v3.1.5-beta 起内置了带 bvc2 解码器的 FFmpeg 7.1（libijkffmpeg.so，含 ff_bvc2_decoder），
 * 因此 arm64-v8a 上具备 bytevc2 软解能力；不依赖系统 MediaCodec 是否注册 VVC。
 *
 * 约束：
 * - 仅内置 IJK 软解路径能解 bvc2，Media3 / MediaCodec 无 VVC 解码器，选到 bvc2 必须走 IJK 软解；
 * - 只放行 ≤720p（VVC 解码开销高，1080p 的 VVC 在这类 SoC 上必定严重掉帧）；
 * - 默认放行（[DEFAULT_USER_ENABLED] = true），失败时由选流层回退到其它可播档（如 1080 bytevc1 硬扛），
 *   用户也可在设置里关闭以回到旧行为。
 */
object ByteVc2Support {

    /** 允许保留的最高档；1080 的 bytevc2 不保留。 */
    const val MAX_HEIGHT = 720

    /** C2 内置 bvc2 软解后默认放行低清档。 */
    const val DEFAULT_USER_ENABLED = true

    @Volatile
    private var userEnabled = DEFAULT_USER_ENABLED

    @Volatile
    private var decoderProbed = false

    @Volatile
    private var decoderAvailable = false

    /**
     * 本次进程内 bvc2 解码已失败：不再选 bvc2 档，直接落到其它可播档（如 1080 bytevc1 硬扛）。
     * 不写入设置、不动用户开关；重启应用或重新打开设置开关即恢复尝试。
     */
    @Volatile
    private var blockedForSession = false

    fun setUserEnabled(enabled: Boolean) {
        userEnabled = enabled
        if (enabled) blockedForSession = false
    }

    fun isUserEnabled(): Boolean = userEnabled

    fun blockForSession() {
        blockedForSession = true
    }

    fun isBlockedForSession(): Boolean = blockedForSession

    /** 选流是否还允许使用 bvc2 档。 */
    fun isSelectable(): Boolean = userEnabled && !blockedForSession

    @androidx.annotation.VisibleForTesting
    fun resetSessionBlockForTest() {
        blockedForSession = false
    }

    /**
     * 内置 FFmpeg 是否带 bvc2 解码器：仅 arm64-v8a 的 ijkffmpeg.so 重编含 ff_bvc2_decoder，
     * armeabi-v7a 仍为旧版 FFmpeg 4.1（无 bvc2），故须按首选 ABI 精确判断。
     */
    fun hasBuiltinSoftDecoder(): Boolean = runCatching {
        Build.SUPPORTED_ABIS?.firstOrNull()?.equals("arm64-v8a", ignoreCase = true) == true
    }.getOrDefault(false)

    /**
     * 系统是否注册了 bytevc2 解码器（MediaCodec 硬解，通常没有）。只探测一次，结果缓存。
     * 现在仅作补充信息，软解能力由 [hasBuiltinSoftDecoder] 提供。
     */
    fun hasSystemDecoder(): Boolean {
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

    /** 兼容旧调用：内置软解或系统硬解任一具备即视为有解码器。 */
    fun hasDecoder(): Boolean = hasBuiltinSoftDecoder() || hasSystemDecoder()

    /**
     * 解析阶梯时是否保留该档。
     * [quality] 为上游声明的高度，<=0 表示未声明，按可保留处理，由播放器侧再兜底。
     */
    fun shouldKeep(quality: Int): Boolean {
        if (!userEnabled) return false
        if (!hasDecoder()) return false
        return quality <= 0 || quality <= MAX_HEIGHT
    }

    /** 选到 bvc2 流时是否必须强制走 IJK 软解。 */
    fun needsIjkSoftDecode(): Boolean = hasBuiltinSoftDecoder()

    /** 设置页展示用：说明本机到底能不能解。 */
    fun statusText(): String = when {
        hasBuiltinSoftDecoder() -> "已开启（内置 bvc2 软解，≤${MAX_HEIGHT}p）"
        hasSystemDecoder() -> if (userEnabled) "已开启（系统硬解，≤${MAX_HEIGHT}p）" else "已关闭"
        else -> "本机没有 bytevc2 解码器"
    }
}
