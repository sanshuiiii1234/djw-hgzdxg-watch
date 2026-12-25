// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import android.media.MediaCodecList
import android.os.Build
import android.os.Process
import com.hongguo.watch.player.ByteVc2Native

/** ByteVC2 选流和软解能力。独立库仅有 arm64，进程位宽与设备 ABI 分开判断。 */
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

    /** arm64 包仍含旧 IJK 软解，独立库装载失败时保留旧路径。 */
    fun hasBuiltinSoftDecoder(): Boolean = runCatching {
        Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")
    }.getOrDefault(false)

    fun hasLibrempeg(): Boolean = hasBuiltinSoftDecoder() && ByteVc2Native.isSupported()

    // 预取的阶梯可能早于用户开关变更或会话停用，选流时也要复核。
    fun allowsRung(quality: Int): Boolean = isSelectable() && quality <= MAX_HEIGHT

    /** 横竖屏统一按短边限档，同时保留上游对长边的安全限制。 */
    fun supportsSize(width: Int, height: Int): Boolean =
        minOf(width, height) in 1..MAX_HEIGHT && maxOf(width, height) <= 1440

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
        return allowsRung(quality) && hasDecoder()
    }

    /** 设置页展示用：说明本机到底能不能解。 */
    fun statusText(): String = when {
        !userEnabled -> "已关闭"
        hasLibrempeg() -> "已开启（Librempeg 软解，≤${MAX_HEIGHT}p）"
        hasBuiltinSoftDecoder() -> "已开启（内置 bvc2 软解，≤${MAX_HEIGHT}p）"
        hasSystemDecoder() -> if (userEnabled) "已开启（系统硬解，≤${MAX_HEIGHT}p）" else "已关闭"
        else -> "本机没有 bytevc2 解码器"
    }
}
