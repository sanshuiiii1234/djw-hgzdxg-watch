// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.player

import androidx.media3.common.C
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp4DurationReaderTest {
    @Test
    fun derivesDurationFromSttsWhenMvhdAndMdhdAreZero() {
        val info = Mp4DurationReader.inspect(plainMp4(mvhdDuration = 0, mdhdDuration = 0))
        assertEquals(33_333L, info.durationUs)
        assertEquals("stts", info.source)
        assertEquals(30000L, info.mvhdTimescale)
        assertEquals(1000L, info.sttsTicks)
    }

    @Test
    fun ignoresUnknownFfffffffMvhdDurationAndFallsBackToSampleTable() {
        val info = Mp4DurationReader.inspect(plainMp4(mvhdDuration = -1, mdhdDuration = 0))
        assertEquals(33_333L, info.durationUs)
        assertEquals("stts", info.source)
    }

    @Test
    fun prefersMvhdWhenPresent() {
        val info = Mp4DurationReader.inspect(plainMp4(mvhdDuration = 1000, mdhdDuration = 0))
        assertEquals(33_333L, info.durationUs)
        assertEquals("mvhd", info.source)
    }

    @Test
    fun derivesDurationFromMehdForFragmentedMovie() {
        val mvhd = atom("mvhd", ByteArray(100).also {
            int32(1000).copyInto(it, 12)
            int32(0).copyInto(it, 16)
        })
        val mehd = atom("mehd", ByteArray(20).also { int32(90_000).copyInto(it, 16) })
        val moov = atom("moov", mvhd + mehd)
        val info = Mp4DurationReader.inspect(atom("ftyp", "isom".toByteArray() + ByteArray(4)) + moov)
        assertEquals(90_000_000L, info.durationUs)
        assertEquals("mehd", info.source)
    }

    @Test
    fun derivesDurationFromSidxWhenMovieHeaderHasNoDuration() {
        // sidx v0: version/flags(4) ref_ID(4) timescale(4) earliest(4) first_offset(4)
        // reserved(2) reference_count(1) + 12-byte reference entry with segment_duration=600
        val sidxPayload = ByteArray(4 + 4 + 4 + 4 + 4 + 2 + 2 + 12).also {
            int32(1000).copyInto(it, 8)
            it[23] = 1 // reference_count high byte (0x0001)
            int32(600).copyInto(it, 28)
        }
        val moov = atom("moov", atom("mvhd", ByteArray(100).also {
            int32(1000).copyInto(it, 12)
            int32(0).copyInto(it, 16)
        }))
        val ftyp = atom("ftyp", "isom".toByteArray() + ByteArray(4))
        val info = Mp4DurationReader.inspect(ftyp + moov + atom("sidx", sidxPayload))
        assertEquals(600_000L, info.durationUs)
        assertEquals("sidx", info.source)
    }

    @Test
    fun probeFileRecoversDurationFromZeroMvhdPrefix() {
        val tmp = Files.createTempFile("hg-duration-probe", ".mp4").toFile()
        try {
            tmp.writeBytes(plainMp4(mvhdDuration = 0, mdhdDuration = 0))
            val info = Mp4DurationProbe.probeFile(tmp)
            assertEquals(33_333L, info.durationUs)
            assertEquals("stts", info.source)
        } finally {
            assertTrue(tmp.delete())
        }
    }

    @Test
    fun returnsUnsetForHeaderlessBytes() {
        assertEquals(C.TIME_UNSET, Mp4DurationReader.durationUs(byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun toleratesTrailingTruncatedMdatInRangePrefix() {
        // Real HTTP Range probes stop at 1 MB, mid-`mdat`. The truncated final box must not
        // hide the `moov` that appeared earlier in the same buffer.
        val full = plainMp4(mvhdDuration = 1000, mdhdDuration = 0)
        val mdatStart = String(full, Charsets.ISO_8859_1).indexOf("mdat")
        assertTrue(mdatStart > 0)
        val truncatedPrefix = full.copyOf(mdatStart + 32)
        val info = Mp4DurationReader.inspect(truncatedPrefix)
        assertEquals(33_333L, info.durationUs)
        assertEquals("mvhd", info.source)
    }

    @Test
    fun recoversMoovFromTailRangeStartingMidBox() {
        val moov = atom("moov", atom("mvhd", ByteArray(100).also {
            int32(1000).copyInto(it, 12)
            int32(90_000).copyInto(it, 16)
        }))
        val tail = ByteArray(4096) + moov // starts with mdat payload, not a box header
        val info = Mp4DurationReader.inspect(tail)
        assertEquals(90_000_000L, info.durationUs)
        assertEquals("mvhd", info.source)
    }

    private fun plainMp4(mvhdDuration: Int, mdhdDuration: Int): ByteArray {
        val stsd = atom("stsd", ByteArray(4) + int32(1) + atom("bvc2", ByteArray(78)))
        val stts = atom("stts", ByteArray(4) + int32(1) + int32(1) + int32(1000))
        val stbl = atom("stbl", stsd + stts)
        val minf = atom("minf", stbl)
        val mdhd = atom("mdhd", ByteArray(24).also {
            int32(30000).copyInto(it, 12)
            int32(mdhdDuration).copyInto(it, 16)
        })
        val hdlr = atom("hdlr", ByteArray(8) + "vide".toByteArray(Charsets.US_ASCII) + ByteArray(13))
        val mdia = atom("mdia", mdhd + hdlr + minf)
        val tkhd = atom("tkhd", ByteArray(84).also { int32(1).copyInto(it, 12) })
        val trak = atom("trak", tkhd + mdia)
        val mvhd = atom("mvhd", ByteArray(100).also {
            int32(30000).copyInto(it, 12)
            int32(mvhdDuration).copyInto(it, 16)
        })
        val ftyp = atom("ftyp", "isom".toByteArray() + ByteArray(4))
        return ftyp + atom("moov", mvhd + trak) + atom("mdat", ByteArray(16))
    }

    private fun atom(type: String, payload: ByteArray): ByteArray =
        int32(payload.size + 8) + type.toByteArray(Charsets.US_ASCII) + payload

    private fun int32(value: Int): ByteArray =
        byteArrayOf(
            (value ushr 24).toByte(),
            (value ushr 16).toByte(),
            (value ushr 8).toByte(),
            value.toByte(),
        )
}
