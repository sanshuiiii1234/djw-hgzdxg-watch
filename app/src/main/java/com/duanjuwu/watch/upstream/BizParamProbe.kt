// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import com.duanjuwu.watch.player.PlayerDiagLog
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient

/**
 * 方案 B 参数实验：对「低清档全被 bytevc2 占用」的同一集，用若干组官方真实出现过的
 * device_level / video_platform / use_os_player 参数重新请求一次 ladder，记录每组返回的
 * 低清档编码，判定能否让上游改发 AVC/HEVC 低清档，从而免于硬扛 1080。
 *
 * 只写诊断日志（脱敏：不含 URL、token、vid），每进程只跑一次，后台低优先级执行，
 * 不参与正常选流，也不改变播放行为。
 */
object BizParamProbe {
    data class Variant(
        val tag: String,
        val deviceLevel: Int,
        val videoPlatform: Int,
        val useOsPlayer: Boolean,
        val preload: Boolean = true,
    )

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hg-bizprobe").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val fired = AtomicBoolean(false)

    /** 候选参数组合，均取自项目内官方请求模板里真实出现过的取值。 */
    fun variants(): List<Variant> = listOf(
        Variant("dl2_vp1024_os0", 2, 1024, false), // 基线：preload
        Variant("dl1_vp1024_os0", 1, 1024, false), // spare v1 / video-tab
        Variant("dl3_vp1024_os0", 3, 1024, false), // detail 接口等级
        Variant("dl0_vp1024_os0", 0, 1024, false),
        Variant("dl1_vp3_os0", 1, 3, false), // video-model 线路
        Variant("dl2_vp1024_os1", 2, 1024, true), // 声明系统播放器
        Variant("dl1_vp1024_os1", 1, 1024, true),
        Variant("dl3_vp3_os1", 3, 3, true),
    )

    /** 纯函数：把一组 ladder 诊断压成可写日志的一行摘要，突出低清档是否仍为 bytevc2。 */
    fun summarize(diag: List<LadderEntryDiag>): String {
        if (diag.isEmpty()) return "rungs=0 lowClear=0"
        val rungs = diag.joinToString(",") { d ->
            val codec = d.videoMetaCodec.ifBlank { d.normalizedCodec.ifBlank { "-" } }
            val status = if (d.accepted) "KEEP" else "DROP"
            "${d.quality}:$codec:$status"
        }
        // 低清档（≤480p）里有多少非 bytevc2 的档，是能否摆脱硬扛的关键指标。
        val low = diag.filter { it.quality in 1..480 }
        val lowClear = low.count { entry ->
            val blob = "${entry.videoMetaCodec} ${entry.gearDesKey} ${entry.codecType}".lowercase()
            !blob.contains("bytevc2") && !Regex("(^|[^a-z0-9])bvc2([^a-z0-9]|$)").containsMatchIn(blob)
        }
        return "rungs=${diag.size} low=${low.size} lowNonBvc2=$lowClear [$rungs]"
    }

    internal fun probeOnce(
        id: String,
        device: Map<String, String>,
        http: OkHttpClient,
        signer: MobilePlaybackSigner,
        now: Long,
        registerCookies: Map<String, String>,
    ) {
        if (id.isBlank() || !fired.compareAndSet(false, true)) return
        executor.execute {
            val list = variants()
            PlayerDiagLog.i("bvc2_bizprobe start variants=${list.size}")
            for ((index, v) in list.withIndex()) {
                if (index > 0) {
                    runCatching { Thread.sleep(120) }
                }
                val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500)
                runCatching {
                    val diag = MobilePlayback.probeBizParams(
                        variant = v,
                        id = id,
                        device = device,
                        http = http,
                        signer = signer,
                        now = now + index,
                        routeDeadline = deadline,
                        registerCookies = registerCookies,
                    )
                    PlayerDiagLog.i("bvc2_bizprobe ${v.tag} ${summarize(diag)}")
                }.onFailure { err ->
                    PlayerDiagLog.i(
                        "bvc2_bizprobe ${v.tag} error=${err.javaClass.simpleName}" +
                            (err.message?.let { ":${it.take(60)}" }.orEmpty()),
                    )
                }
            }
            PlayerDiagLog.i("bvc2_bizprobe done")
        }
    }
}
