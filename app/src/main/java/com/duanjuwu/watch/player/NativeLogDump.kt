// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.player

import java.util.concurrent.TimeUnit

/**
 * 诊断用：把本进程 logcat 里 IJK/FFmpeg 的原生错误行转存进 [PlayerDiagLog]。
 *
 * Android 4.1+ 起普通应用 logcat 只能读到自己 UID 的日志，足够拿到
 * libijkffmpeg 的 av_log（tag=IJKMEDIA，含 `av_read_frame error`、解码器初始化失败等）。
 * 仅用于播放失败时定位问题；任何异常都静默忽略，不影响播放与错误处理。
 */
object NativeLogDump {
    private const val MAX_LINES = 70
    private const val MAX_LINE_CHARS = 220
    private const val MIN_INTERVAL_MS = 3_000L

    /** IJK 消息/选项流水账：每条都很短且每秒成百上千条，会把真正的解码错误挤出导出窗口。 */
    private val NOISE = listOf(
        "FFP_MSG_", "ijkmp_get_msg", "SDL_RunThread", "message_loop",
        "IjkMediaPlayer_setOption", "IjkMediaPlayer_prepare", "IjkMediaPlayer_start",
        "IjkMediaPlayer_release", "IjkMediaPlayer_native", "IjkMediaPlayer_setVolume",
        "IjkMediaPlayer_setVideoSurface", "IjkMediaPlayer_setDataSource",
        "ijkmp_set_", "ijkmp_prepare_async", "ijkmp_android_set_", "ffpipeline_",
        "setDataSourceCallback", "SDL_Android_AudioTrack", "audio_session_id",
    )

    /** 诊断优先级：解码/格式/错误相关的行先保留。 */
    private val KEYWORDS = listOf(
        "error", "fail", "invalid", "not found", "unknown", "unsupported",
        "decode", "decoder", "vvc", "bvc2", "hevc", "h264", "avcodec", "avformat",
        "sps", "pps", "profile", "corrupt", "overflow", "drop", "eof", "abort",
        "warn", "skip", "no frame", "timeout",
    )

    private fun isNoise(line: String): Boolean = NOISE.any { line.contains(it) }
    private fun isKeyLine(line: String): Boolean {
        val lower = line.lowercase()
        return KEYWORDS.any { lower.contains(it) }
    }

    @Volatile
    private var lastDumpAtMs = 0L

    fun dumpIjk(reason: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastDumpAtMs != 0L && now - lastDumpAtMs in 0 until MIN_INTERVAL_MS) {
            PlayerDiagLog.i("nativelog[$reason] skipped (recent)")
            return
        }
        lastDumpAtMs = now
        val lines = runCatching { readLogcat() }.getOrDefault(emptyList())
        if (lines.isEmpty()) {
            PlayerDiagLog.w("nativelog[$reason] empty")
            return
        }
        PlayerDiagLog.w("nativelog[$reason] lines=${lines.size} kept=${lines.take(MAX_LINES).size}")
        lines.take(MAX_LINES).forEach { line ->
            PlayerDiagLog.i("ijk| " + line.take(MAX_LINE_CHARS))
        }
    }

    private fun readLogcat(): List<String> {
        val process = ProcessBuilder(
            "logcat",
            "-d",
            "-v",
            "brief",
            "-t",
            "4000",
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroy()
        val filtered = output.lineSequence()
            .filter { line ->
                line.contains("IJKMEDIA") ||
                    line.contains("ffmpeg", ignoreCase = true) ||
                    line.contains("AndroidRuntime") ||
                    line.contains("ijk", ignoreCase = true)
            }
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains("nativelog[") }
            .filterNot { isNoise(it) }
            // 相邻重复只留一条，避免同一条错误/状态刷屏占满窗口
            .fold(mutableListOf<String>()) { acc, line ->
                if (acc.lastOrNull() != line) acc.add(line)
                acc
            }
        // 错误/解码相关的关键行优先，其余状态行补足
        val (key, rest) = filtered.partition { isKeyLine(it) }
        return (key + rest).take(MAX_LINES)
    }
}
