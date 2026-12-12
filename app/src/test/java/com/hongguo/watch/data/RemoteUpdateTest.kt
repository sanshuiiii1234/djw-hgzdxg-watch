package com.hongguo.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteUpdateTest {
    @Test
    fun parsesVersionFromTags() {
        assertEquals(listOf(2, 10, 6), RemoteUpdate.parseVersion("v2.10.6"))
        assertEquals(listOf(2, 10, 6), RemoteUpdate.parseVersion("2.10.6"))
        assertEquals(listOf(1, 0), RemoteUpdate.parseVersion("release-1.0"))
        assertNull(RemoteUpdate.parseVersion("nightly"))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(RemoteUpdate.isNewer("2.10.6", "2.10.5"))
        assertTrue(RemoteUpdate.isNewer("2.10.10", "2.10.9"))
        assertTrue(RemoteUpdate.isNewer("2.11", "2.10.9"))
        assertFalse(RemoteUpdate.isNewer("2.10.5", "2.10.5"))
        assertFalse(RemoteUpdate.isNewer("2.9.9", "2.10.0"))
    }

    @Test
    fun readsTagFromRedirectLocation() {
        assertEquals(
            "v2.10.6",
            RemoteUpdate.parseTagFromLocation(
                "https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/tag/v2.10.6",
            ),
        )
        assertEquals(
            "v2.10.6",
            RemoteUpdate.parseTagFromLocation(
                "https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/tag/v2.10.6?x=1",
            ),
        )
        assertNull(RemoteUpdate.parseTagFromLocation("https://github.com/x/y/releases"))
        assertNull(RemoteUpdate.parseTagFromLocation(null))
    }

    @Test
    fun buildsMirrorsFirstThenDirect() {
        val urls = RemoteUpdate.buildDownloadUrls(
            "v2.10.6",
            "hongguo-watch-2.10.6-universal.apk",
        )
        val direct =
            "https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/download/v2.10.6/hongguo-watch-2.10.6-universal.apk"
        // 国内手表直连 github.com 常卡在连接超时，镜像必须排在直连前面。
        assertTrue(urls.first().startsWith("https://gh"))
        assertEquals(direct, urls.last())
        assertTrue(urls.dropLast(1).all { it.endsWith(direct) })
    }
}
