// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.upstream

import org.junit.Assert.assertTrue
import org.junit.Test

class Bytevc2ProbeTest {
    /** 标准 ftyp 盒：size + "ftyp" + major + minor_version + compatible_brands，后接其它 box。 */
    private fun mp4(compat: String, major: String = "isom", vararg boxes: String): ByteArray {
        val brands = major + compat
        val ftypSize = 8 + 4 + brands.length
        val ftyp = byteArrayOf(
            (ftypSize ushr 24).toByte(), (ftypSize ushr 16).toByte(),
            (ftypSize ushr 8).toByte(), ftypSize.toByte(),
        ) + "ftyp".toByteArray(Charsets.ISO_8859_1) +
            major.toByteArray(Charsets.ISO_8859_1) +
            "\u0000\u0000\u0002\u0000".toByteArray(Charsets.ISO_8859_1) +
            compat.toByteArray(Charsets.ISO_8859_1)
        return ftyp + boxes.joinToString("").toByteArray(Charsets.ISO_8859_1)
    }

    @Test
    fun detectsBvc2IsoBmff() {
        val out = Bytevc2Probe.analyze(mp4("isommp42bvc2", boxes = arrayOf("moov", "bv2C", "mdat")))
        assertTrue(out, out.startsWith("verdict=ISO-BMFF-BVC2"))
        assertTrue(out, out.contains("ftyp=isom/isom+mp42+bvc2"))
        assertTrue(out, out.contains("bv2C"))
        assertTrue(out, out.contains("head=000000"))
    }

    @Test
    fun detectsBvc2MajorBrandOnly() {
        val header = byteArrayOf(0, 0, 0, 28) + "ftyp".toByteArray(Charsets.ISO_8859_1) +
            "bvc2".toByteArray(Charsets.ISO_8859_1) +
            "\u0000\u0000\u0002\u0000".toByteArray(Charsets.ISO_8859_1) +
            "isom".toByteArray(Charsets.ISO_8859_1)
        val out = Bytevc2Probe.analyze(header)
        assertTrue(out, out.startsWith("verdict=ISO-BMFF-BVC2"))
        assertTrue(out, out.contains("ftyp=bvc2/isom"))
    }

    @Test
    fun detectsStandardVvc() {
        val out = Bytevc2Probe.analyze(mp4("isommp42", boxes = arrayOf("moov", "vvcC", "mdat")))
        assertTrue(out, out.startsWith("verdict=ISO-BMFF-VVC"))
    }

    @Test
    fun detectsMpegTs() {
        val ts = ByteArray(400) { 0x47 }
        val out = Bytevc2Probe.analyze(ts)
        assertTrue(out, out.startsWith("verdict=MPEG-TS"))
    }

    @Test
    fun detectsAnnexB() {
        val nal = byteArrayOf(0, 0, 0, 1, 0x40, 0x01, 0x0c, 0x01)
        val out = Bytevc2Probe.analyze(nal)
        assertTrue(out, out.startsWith("verdict=ANNEX-B-RAW"))
    }

    @Test
    fun emptyIsSafe() {
        assertTrue(Bytevc2Probe.analyze(ByteArray(0)) == "empty")
    }

    @Test
    fun outputNeverContainsUrlOrToken() {
        val noisy = mp4("isom", boxes = arrayOf("bv2C")) +
            "https://vod.example.com/token=abc123".toByteArray(Charsets.ISO_8859_1)
        val out = Bytevc2Probe.analyze(noisy)
        assertTrue(out, !out.contains("https://"))
        assertTrue(out, !out.contains("token="))
    }
}
