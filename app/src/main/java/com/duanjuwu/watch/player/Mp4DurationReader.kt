// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.player

import androidx.media3.common.C

/**
 * Authoritative MP4 duration inspection shared by the ByteVC2 extractor and the standalone
 * timeline probe. Upstream short-drama MP4s sometimes ship `mvhd.duration = 0` (or a 0xFFFFFFFF
 * placeholder) while the real timeline is still present in `mehd`, `sidx`, `mdhd`, or `stts`.
 * Media3's Mp4Extractor and IJK's `avformat` both rely on `mvhd.duration`, so a zero value makes
 * `player.duration = 0`, the seek bar shows `--:--`, and every seek is clamped away.
 */
internal data class Mp4DurationInfo(
    val durationUs: Long,
    val source: String,
    val mvhdTimescale: Long = 0L,
    val mvhdDuration: Long = 0L,
    val mdhdDuration: Long = 0L,
    val sttsTicks: Long = 0L,
    val mehdDuration: Long = 0L,
    val sidxDuration: Long = 0L,
    val boxes: String = "",
)

internal object Mp4DurationReader {
    private const val MAX_CHILD_BOXES = 8192
    private const val MAX_STTS_ENTRIES = 65536L
    private const val UNKNOWN_U32 = 0xFFFFFFFFL

    fun durationUs(data: ByteArray): Long = inspect(data).durationUs

    fun inspect(data: ByteArray): Mp4DurationInfo {
        // Bounded Range reads usually end in the middle of an `mdat` box, so the last top-level
        // box is intentionally truncated. `children` tolerates that trailing box; a full scan
        // failure here means the buffer really isn't ISO-BMFF.
        val root = children(data, 0, data.size)
        val moov = root?.firstOrNull { it.type == "moov" }
            ?: findBox(data, "moov")
            ?: return Mp4DurationInfo(
                C.TIME_UNSET,
                "no-moov",
                boxes = root?.joinToString(",") { it.type }.orEmpty(),
            )
        val moovEnd = minOf(moov.end, data.size)
        val moovChildren = children(data, moov.body, moovEnd)
            ?: return Mp4DurationInfo(C.TIME_UNSET, "broken-moov")
        val boxNames = moovChildren.joinToString(",") { it.type }
        val mvhd = moovChildren.firstOrNull { it.type == "mvhd" }
        val mvhdTimescale = mvhd?.let { timescale(data, it) } ?: 0L
        val mvhdDuration = mvhd?.let { rawDuration(data, it) } ?: 0L
        if (mvhdTimescale > 0L && mvhdDuration > 0L && mvhdDuration != UNKNOWN_U32) {
            return Mp4DurationInfo(
                durationUs = (mvhdDuration * 1_000_000L) / mvhdTimescale,
                source = "mvhd",
                mvhdTimescale = mvhdTimescale,
                mvhdDuration = mvhdDuration,
                boxes = boxNames,
            )
        }

        // Fragmented MP4: mehd carries the full movie duration in moov timescale.
        val mehdDuration = moovChildren.firstOrNull { it.type == "mehd" }
            ?.let { rawDuration(data, it) }
            ?.takeIf { it > 0L && it != UNKNOWN_U32 }
            ?: 0L
        if (mehdDuration > 0L && mvhdTimescale > 0L) {
            return Mp4DurationInfo(
                durationUs = (mehdDuration * 1_000_000L) / mvhdTimescale,
                source = "mehd",
                mvhdTimescale = mvhdTimescale,
                mvhdDuration = mvhdDuration,
                mehdDuration = mehdDuration,
                boxes = boxNames,
            )
        }

        // Segment index: sum of segment durations in sidx timescale.
        val sidx = root?.firstOrNull { it.type == "sidx" } ?: findBox(data, "sidx")
        val sidxDuration = sidx?.let { sidxDurationTicks(data, it) }
        if (sidxDuration != null && sidxDuration.second > 0L) {
            return Mp4DurationInfo(
                durationUs = (sidxDuration.second * 1_000_000L) / sidxDuration.first,
                source = "sidx",
                mvhdTimescale = mvhdTimescale,
                mvhdDuration = mvhdDuration,
                mehdDuration = mehdDuration,
                sidxDuration = sidxDuration.second,
                boxes = boxNames,
            )
        }

        // Plain MP4 with an omitted mvhd/mdhd duration: sum sample deltas from stts.
        var longestUs = 0L
        var bestMdhdDuration = 0L
        var bestSttsTicks = 0L
        for (trak in moovChildren.filter { it.type == "trak" }) {
            val mdia = child(data, trak, "mdia") ?: continue
            val mdhd = child(data, mdia, "mdhd") ?: continue
            val timescale = timescale(data, mdhd) ?: mvhdTimescale
            if (timescale == null || timescale <= 0L) continue
            val duration = rawDuration(data, mdhd)?.takeIf { it > 0L && it != UNKNOWN_U32 }
            val ticks = duration ?: sttsDurationTicks(data, mdia)
            if (ticks == null || ticks <= 0L) continue
            val us = (ticks * 1_000_000L) / timescale
            if (us > longestUs) {
                longestUs = us
                bestMdhdDuration = duration ?: 0L
                bestSttsTicks = if (duration == null) ticks else 0L
            }
        }
        if (longestUs > 0L) {
            return Mp4DurationInfo(
                durationUs = longestUs,
                source = if (bestSttsTicks > 0L) "stts" else "mdhd",
                mvhdTimescale = mvhdTimescale,
                mvhdDuration = mvhdDuration,
                mdhdDuration = bestMdhdDuration,
                sttsTicks = bestSttsTicks,
                mehdDuration = mehdDuration,
                boxes = boxNames,
            )
        }
        return Mp4DurationInfo(
            durationUs = C.TIME_UNSET,
            source = "unknown",
            mvhdTimescale = mvhdTimescale,
            mvhdDuration = mvhdDuration,
            mehdDuration = mehdDuration,
            boxes = boxNames,
        )
    }

    private fun timescale(data: ByteArray, box: Mp4Box): Long? {
        val version = data[box.body].toInt() and 0xff
        return readU32(data, box.body + if (version == 1) 20 else 12, box.end)
    }

    private fun rawDuration(data: ByteArray, box: Mp4Box): Long? {
        if (box.end - box.body < 20) return null
        val version = data[box.body].toInt() and 0xff
        val at = box.body + if (version == 1) 24 else 16
        return if (version == 1) readI64(data, at, box.end) else readU32(data, at, box.end)
    }

    private fun sttsDurationTicks(data: ByteArray, mdia: Mp4Box): Long? {
        val minf = child(data, mdia, "minf") ?: return null
        val stbl = child(data, minf, "stbl") ?: return null
        val stts = child(data, stbl, "stts") ?: return null
        if (stts.body + 4 > stts.end) return null
        val entries = readU32(data, stts.body + 4, stts.end) ?: return null
        var cursor = stts.body + 8L
        var ticks = 0L
        for (i in 0 until minOf(entries, MAX_STTS_ENTRIES)) {
            if (cursor + 8 > stts.end) return null
            val count = readU32(data, cursor.toInt(), stts.end) ?: return null
            val delta = readU32(data, cursor.toInt() + 4, stts.end) ?: return null
            ticks += count * delta
            cursor += 8
        }
        return ticks.takeIf { it > 0L }
    }

    /** sidx fullbox: reference_ID(4) timescale(4) ... reference_count(2) then 12-byte entries. */
    private fun sidxDurationTicks(data: ByteArray, box: Mp4Box): Pair<Long, Long>? {
        if (box.end - box.body < 24) return null
        val version = data[box.body].toInt() and 0xff
        val timescale = readU32(data, box.body + 8, box.end) ?: return null
        val refCountOffset = box.body + if (version == 0) 22 else 30
        val references = readU16(data, refCountOffset, box.end) ?: return null
        var cursor = refCountOffset + 2L
        var ticks = 0L
        for (i in 0 until minOf(references, 4096)) {
            if (cursor + 12 > box.end) return null
            ticks += readU32(data, cursor.toInt() + 4, box.end) ?: return null
            cursor += 12
        }
        return if (timescale > 0L && ticks > 0L) timescale to ticks else null
    }

    private fun child(data: ByteArray, parent: Mp4Box, type: String): Mp4Box? =
        children(data, parent.body, parent.end)?.firstOrNull { it.type == type }

    private fun children(data: ByteArray, start: Int, end: Int): List<Mp4Box>? {
        if (start < 0 || end < start || end > data.size) return null
        val result = mutableListOf<Mp4Box>()
        var cursor = start
        while (cursor < end) {
            if (result.size >= MAX_CHILD_BOXES) return null
            // Stop at a truncated trailing box instead of discarding the whole buffer: Range
            // probes deliberately cut off at 1 MB, usually mid-`mdat`.
            val box = box(data, cursor, end) ?: break
            result += box
            cursor = box.end
        }
        return result.ifEmpty { null }
    }

    /**
     * Locates a top-level box by its fourcc even when the buffer starts mid-file (tail Range
     * read) or an earlier box is truncated. Validates the declared size header before trusting it.
     */
    private fun findBox(data: ByteArray, type: String): Mp4Box? {
        val marker = type.toByteArray(Charsets.US_ASCII)
        val limit = data.size - 8
        var pos = 4
        while (pos <= limit) {
            if (data[pos] == marker[0] && data[pos + 1] == marker[1] &&
                data[pos + 2] == marker[2] && data[pos + 3] == marker[3]
            ) {
                val size32 = readU32(data, pos - 4, data.size) ?: return null
                val headerSize = when (size32) {
                    0L -> 8
                    1L -> 16
                    else -> 8
                }
                if (pos - 4 + headerSize > data.size) return null
                if (size32 in 8..(data.size - pos + 4L)) {
                    val end = (pos - 4 + size32).toInt()
                    if (end > pos + 4) return Mp4Box(pos - 4, pos + 4, end, type, headerSize)
                }
                // size=0 extends to the end of the file; size=1 uses a 64-bit largesize.
                if (size32 == 0L) return Mp4Box(pos - 4, pos + 4, data.size, type, 8)
                if (size32 == 1L) {
                    val large = readI64(data, pos - 4 + 8, data.size) ?: return null
                    if (large in 16..(data.size - pos + 4L)) {
                        return Mp4Box(pos - 4, pos + 12, (pos - 4 + large).toInt(), type, 16)
                    }
                }
            }
            pos++
        }
        return null
    }

    private fun box(data: ByteArray, start: Int, limit: Int): Mp4Box? {
        if (start < 0 || start + 8 > limit || limit > data.size) return null
        var headerSize = 8
        val size32 = readU32(data, start, limit) ?: return null
        val size =
            when (size32) {
                0L -> (limit - start).toLong()
                1L -> {
                    if (start + 16 > limit) return null
                    headerSize = 16
                    readI64(data, start + 8, limit) ?: return null
                }
                else -> size32
            }
        if (size < headerSize || size > limit - start) return null
        return Mp4Box(start, start + headerSize, start + size.toInt(), fourcc(data, start + 4), headerSize)
    }

    private fun fourcc(data: ByteArray, start: Int): String =
        String(data, start, 4, Charsets.US_ASCII)

    private fun readU16(data: ByteArray, start: Int, limit: Int): Int? {
        if (start < 0 || start + 2 > limit) return null
        return ((data[start].toInt() and 0xff) shl 8) or (data[start + 1].toInt() and 0xff)
    }

    private fun readU32(data: ByteArray, start: Int, limit: Int): Long? {
        if (start < 0 || start + 4 > limit) return null
        return ((data[start].toLong() and 0xff) shl 24) or
            ((data[start + 1].toLong() and 0xff) shl 16) or
            ((data[start + 2].toLong() and 0xff) shl 8) or
            (data[start + 3].toLong() and 0xff)
    }

    private fun readI64(data: ByteArray, start: Int, limit: Int): Long? {
        if (start < 0 || start + 8 > limit) return null
        var result = 0L
        repeat(8) { result = (result shl 8) or (data[start + it].toLong() and 0xff) }
        return result
    }

    private data class Mp4Box(
        val start: Int,
        val body: Int,
        val end: Int,
        val type: String,
        val headerSize: Int,
    )
}
