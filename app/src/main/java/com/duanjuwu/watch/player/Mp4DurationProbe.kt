// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.player

import androidx.media3.common.C
import java.io.File
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Reads just enough of an MP4's `moov` box to recover the authoritative timeline duration.
 *
 * This is deliberately independent of the playback engine: IJK with `find_stream_info=0` and
 * Media3's Mp4Extractor both trust `mvhd.duration`, which some upstream ByteVC2/bytevc1 short
 * dramas leave as zero. A bounded HTTP Range probe (prefix, then suffix if needed) gives the UI
 * and the seek path a real duration without downloading the video.
 */
internal object Mp4DurationProbe {
    private const val MAX_BYTES = 1024 * 1024

    fun probeBytes(data: ByteArray): Mp4DurationInfo = Mp4DurationReader.inspect(data)

    /** Reads a local cached file prefix (and suffix when `moov` is at the end). */
    fun probeFile(file: File): Mp4DurationInfo {
        val size = file.length()
        if (size <= 0L) return Mp4DurationInfo(C.TIME_UNSET, "empty-file")
        val prefixLen = minOf(size, MAX_BYTES.toLong()).toInt()
        val prefix = ByteArray(prefixLen)
        file.inputStream().use { input ->
            var read = 0
            while (read < prefixLen) {
                val n = input.read(prefix, read, prefixLen - read)
                if (n < 0) break
                read += n
            }
            if (read < prefixLen) return Mp4DurationInfo(C.TIME_UNSET, "short-file")
        }
        val info = Mp4DurationReader.inspect(prefix)
        if (info.durationUs > 0L || size <= MAX_BYTES) return info
        val tailStart = maxOf(0L, size - MAX_BYTES)
        val tailLen = (size - tailStart).toInt()
        val tail = ByteArray(tailLen)
        file.inputStream().use { input ->
            if (input.skip(tailStart) != tailStart) return Mp4DurationInfo(C.TIME_UNSET, "short-tail")
            var read = 0
            while (read < tailLen) {
                val n = input.read(tail, read, tailLen - read)
                if (n < 0) break
                read += n
            }
            if (read < tailLen) return Mp4DurationInfo(C.TIME_UNSET, "short-tail")
        }
        return Mp4DurationReader.inspect(tail).takeIf { it.durationUs > 0L } ?: info
    }

    /** Bounded network probe; never throws. Call from an IO thread. */
    fun probe(
        url: String,
        headers: Map<String, String>,
        http: OkHttpClient,
    ): Mp4DurationInfo {
        if (url.isBlank()) return Mp4DurationInfo(C.TIME_UNSET, "empty-url")
        if (url.startsWith("file:", ignoreCase = true)) {
            return runCatching { probeFile(File(java.net.URI(url))) }
                .getOrDefault(Mp4DurationInfo(C.TIME_UNSET, "file-error"))
        }
        return runCatching {
            val prefix = readRange(url, headers, http, 0L, MAX_BYTES - 1L)
            val first = Mp4DurationReader.inspect(prefix.bytes)
            val total = prefix.totalLength
            if (first.durationUs > 0L || (total != null && total <= MAX_BYTES)) {
                return@runCatching first
            }
            if (total != null && total > MAX_BYTES) {
                val tail = readRange(url, headers, http, total - MAX_BYTES, total - 1L)
                val fromTail = Mp4DurationReader.inspect(tail.bytes)
                if (fromTail.durationUs > 0L) return@runCatching fromTail
            }
            first
        }.getOrElse { error ->
            Mp4DurationInfo(
                durationUs = C.TIME_UNSET,
                source = "probe-error:${error.javaClass.simpleName}",
            )
        }
    }

    private class RangeResult(val bytes: ByteArray, val totalLength: Long?)

    private fun readRange(
        url: String,
        headers: Map<String, String>,
        http: OkHttpClient,
        from: Long,
        to: Long,
    ): RangeResult {
        val builder = Request.Builder().url(url)
            .header("Range", "bytes=$from-$to")
        headers.forEach { (name, value) ->
            if (value.isNotBlank() && name.equals("Range", ignoreCase = true).not()) {
                builder.header(name, value)
            }
        }
        http.newCall(builder.build()).execute().use { response ->
            if (response.code !in 200..299) {
                throw IOException("HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("empty body")
            val total = contentRangeTotal(response.header("Content-Range"))
                ?: response.header("Content-Length")?.toLongOrNull()
            val bytes = body.byteStream().use { stream ->
                val out = ByteArray(Math.min(MAX_BYTES, (to - from + 1).toInt()))
                var read = 0
                while (read < out.size) {
                    val n = stream.read(out, read, out.size - read)
                    if (n < 0) break
                    read += n
                }
                if (read == 0) throw IOException("no bytes")
                if (read == out.size) out else out.copyOf(read)
            }
            return RangeResult(bytes, total)
        }
    }

    /** Parses `bytes 0-1048575/12345678` → 12345678. */
    private fun contentRangeTotal(header: String?): Long? {
        if (header == null) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash + 1 >= header.length) return null
        return header.substring(slash + 1).toLongOrNull()?.takeIf { it > 0L }
    }
}
