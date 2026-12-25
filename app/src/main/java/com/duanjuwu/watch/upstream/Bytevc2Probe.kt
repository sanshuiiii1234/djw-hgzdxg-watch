// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import com.duanjuwu.watch.player.PlayerDiagLog
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 一次性抓包探针：确认上游 bytevc2 低清档的容器封装，用于判断能否用开源 VVC 解码器替代。
 *
 * 只取首包（Range 0-65535），解析 ISO BMFF 的 ftyp / bvc2 / bv2C / vvcC 等四字码，
 * 以及 MPEG-TS / Annex-B 裸流特征。结果写入 [PlayerDiagLog]（脱敏：不含 URL、token、cid）。
 * 每进程只探一次，失败仅记录状态，不影响正常取流与播放。
 */
object Bytevc2Probe {
    private const val MAX_BYTES = 64 * 1024
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hg-bvc2-probe").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val fired = AtomicBoolean(false)

    /** 异步探测一次；可在任意线程调用，重复调用无副作用。 */
    fun probeOnce(url: String, http: OkHttpClient) {
        if (url.isBlank() || !fired.compareAndSet(false, true)) return
        executor.execute {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=0-${MAX_BYTES - 1}")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val body = resp.body
                    if (code !in 200..299 || body == null) {
                        PlayerDiagLog.i("bvc2_probe http=$code bytes=0")
                        return@execute
                    }
                    val source = body.source()
                    val bytes = ByteArray(MAX_BYTES)
                    var total = 0
                    while (total < MAX_BYTES) {
                        val read = source.read(bytes, total, MAX_BYTES - total)
                        if (read < 0) break
                        total += read
                    }
                    PlayerDiagLog.i("bvc2_probe ${analyze(bytes.copyOfRange(0, total))}")
                }
            }.onFailure { err ->
                PlayerDiagLog.i(
                    "bvc2_probe error=${err.javaClass.simpleName}" +
                        (err.message?.let { ":${it.take(80)}" }.orEmpty()),
                )
            }
        }
    }

    /** 纯函数：解析首包容器特征，返回可安全写入诊断日志的摘要。 */
    fun analyze(bytes: ByteArray): String {
        if (bytes.isEmpty()) return "empty"
        val hexHead = bytes.copyOfRange(0, minOf(16, bytes.size)).joinToString("") { "%02x".format(it) }
        val ascii = bytes.toString(Charsets.ISO_8859_1)

        val isTs = bytes.size >= 376 &&
            bytes[0] == 0x47.toByte() && bytes[188] == 0x47.toByte() && bytes[376] == 0x47.toByte()
        val annexB = when {
            bytes.size >= 4 && bytes[0] == 0.toByte() && bytes[1] == 0.toByte() &&
                bytes[2] == 0.toByte() && bytes[3] == 1.toByte() -> true
            bytes.size >= 3 && bytes[0] == 0.toByte() && bytes[1] == 0.toByte() &&
                bytes[2] == 1.toByte() -> true
            else -> false
        }

        // ISO BMFF: 常见 box 四字码（含 bvc2 / bv2C / vvcC 等 VVC 专属）
        val boxes = linkedSetOf<String>()
        for (tag in BOX_TAGS) {
            if (ascii.contains(tag)) boxes += tag
        }
        val ftyp = ftypBrands(bytes)
        val verdict = when {
            isTs -> "MPEG-TS"
            annexB && boxes.isEmpty() -> "ANNEX-B-RAW"
            "bvc2" in boxes || "bv2C" in boxes || (ftyp != null && "bvc2" in ftyp) -> "ISO-BMFF-BVC2"
            "vvcC" in boxes || "vvc1" in boxes -> "ISO-BMFF-VVC"
            ftyp != null -> "ISO-BMFF-OTHER"
            boxes.isNotEmpty() -> "ISO-BMFF-FRAGMENT"
            else -> "UNKNOWN"
        }
        return buildString {
            append("verdict=$verdict")
            append(" ftyp=$ftyp")
            append(" boxes=[${boxes.joinToString(",")}]")
            append(" ts=$isTs annexb=$annexB")
            append(" head=$hexHead")
            append(" scanned=${bytes.size}")
        }
    }

    /** 从 ftyp box 取 major_brand 与 compatible_brands。 */
    private fun ftypBrands(bytes: ByteArray): String? {
        if (bytes.size < 16) return null
        val boxSize = ((bytes[0].toInt() and 0xff) shl 24) or
            ((bytes[1].toInt() and 0xff) shl 16) or
            ((bytes[2].toInt() and 0xff) shl 8) or
            (bytes[3].toInt() and 0xff)
        val tag = String(bytes, 4, 4, Charsets.ISO_8859_1)
        if (tag != "ftyp" || boxSize < 16) return null
        // ftyp 布局：size(4) + "ftyp"(4) + major_brand(4) + minor_version(4) + compatible_brands...
        // minor_version 不是 brand，必须跳过；同时只收可打印 ASCII 四字码，避免二进制字节污染诊断日志。
        val major = String(bytes, 8, 4, Charsets.ISO_8859_1)
        val compat = ArrayList<String>()
        var off = 16
        val limit = minOf(if (boxSize <= bytes.size) boxSize else bytes.size, bytes.size)
        while (off + 4 <= limit) {
            val tag = String(bytes, off, 4, Charsets.ISO_8859_1)
            if (!tag.all { it.code in 0x20..0x7e }) break
            compat += tag
            off += 4
        }
        return buildString {
            append(major)
            if (compat.isNotEmpty()) append("/${compat.joinToString("+")}")
        }.lowercase(Locale.US)
    }

    private val BOX_TAGS = listOf(
        "ftyp", "moov", "moof", "mdat", "styp", "sidx", "free", "skip",
        "bvc2", "bv2C", "vvcC", "vvc1", "vvc2", "hvcC", "hev1", "hvc1",
        "avcC", "avc1", "encv", "encv", "sinf", "schm", "tenc",
    )
}
