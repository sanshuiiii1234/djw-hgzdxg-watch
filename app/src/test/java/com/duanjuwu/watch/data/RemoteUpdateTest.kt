package com.duanjuwu.watch.data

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

    @Test
    fun rollbackDerivesTagAssetAndPageFromVersion() {
        assertEquals("v2.26.0", RemoteUpdate.rollbackTag("2.26.0"))
        assertEquals("v2.25.7-beta", RemoteUpdate.rollbackTag("2.25.7-beta"))
        assertEquals("hongguo-watch-2.26.0-universal.apk", RemoteUpdate.rollbackAsset("2.26.0"))
        assertEquals(
            "hongguo-watch-2.26.3-beta-universal.apk",
            RemoteUpdate.rollbackAsset("2.26.3-beta"),
        )
        assertEquals(
            "https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/tag/v2.26.0",
            RemoteUpdate.rollbackPageUrl("2.26.0"),
        )
        // 带空格的版本名应被 trim，避免拼出坏 URL。
        assertEquals("v2.26.0", RemoteUpdate.rollbackTag("  2.26.0  "))
    }

    // ---- beta 通道：主动检查可见，静默检查不可见 ----

    private fun releaseJson(
        tag: String,
        prerelease: Boolean = false,
        draft: Boolean = false,
        asset: String? = "hongguo-watch-${tag.removePrefix("v")}-universal.apk",
        body: String = "",
    ): String {
        val assets = if (asset == null) {
            "[]"
        } else {
            """[{"name":"$asset","size":12345678,"digest":"sha256:abc123"}]"""
        }
        return """
            {
              "tag_name": "$tag",
              "prerelease": $prerelease,
              "draft": $draft,
              "body": "$body",
              "assets": $assets
            }
        """.trimIndent()
    }

    private fun listJson(vararg items: String): String = items.joinToString(",", "[", "]")

    @Test
    fun versionLabelKeepsBetaSuffix() {
        assertEquals("2.11.5-beta", RemoteUpdate.versionLabelFrom("v2.11.5-beta"))
        assertEquals("2.11.3", RemoteUpdate.versionLabelFrom("v2.11.3"))
        assertEquals("2.11.3", RemoteUpdate.versionLabelFrom("2.11.3"))
        assertNull(RemoteUpdate.versionLabelFrom("nightly"))
    }

    @Test
    fun sameBaseVersionIsNotNewerForBetaUsers() {
        // 装着 2.11.4-beta 的用户不该被提示「2.11.4 正式版」为新版本
        assertFalse(RemoteUpdate.isNewer("2.11.4", "2.11.4-beta"))
        assertTrue(RemoteUpdate.isNewer("2.11.5", "2.11.4-beta"))
        assertFalse(RemoteUpdate.isNewer("2.11.3", "2.11.5-beta"))
    }

    @Test
    fun activeCheckSeesBeta() {
        val json = listJson(
            releaseJson("v2.11.3"),
            releaseJson("v2.11.5-beta", prerelease = true),
        )
        val picked = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.BETA)
        assertEquals("2.11.5-beta", picked?.versionName)
        assertTrue(picked!!.prerelease)
    }

    @Test
    fun silentCheckSkipsBeta() {
        val json = listJson(
            releaseJson("v2.11.3"),
            releaseJson("v2.11.5-beta", prerelease = true),
        )
        val picked = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.STABLE)
        assertEquals("2.11.3", picked?.versionName)
        assertFalse(picked!!.prerelease)
    }

    @Test
    fun silentCheckIgnoresBetaEvenWhenItIsNewest() {
        val json = listJson(
            releaseJson("v2.11.2"),
            releaseJson("v2.12.0-beta", prerelease = true),
        )
        assertEquals("2.11.2", RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.STABLE)?.versionName)
    }

    @Test
    fun draftIsAlwaysSkipped() {
        val json = listJson(
            releaseJson("v2.11.3"),
            releaseJson("v2.12.0", draft = true),
        )
        assertEquals("2.11.3", RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.STABLE)?.versionName)
    }

    @Test
    fun sameVersionStableAndBetaAreSeparatedByChannel() {
        val json = listJson(
            releaseJson("v2.12.0-beta", prerelease = true),
            releaseJson("v2.12.0"),
        )
        val beta = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.BETA)
        assertEquals("2.12.0-beta", beta?.versionName)
        assertTrue(beta!!.prerelease)
        val stable = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.STABLE)
        assertEquals("2.12.0", stable?.versionName)
        assertFalse(stable!!.prerelease)
    }

    @Test
    fun picksUniversalAssetAndParsesBody() {
        val json = listJson(
            releaseJson(
                "v2.11.5-beta",
                prerelease = true,
                body = "## 更新内容\\n- 支持 beta 通道\\n- 修复图标",
            ),
        )
        val picked = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.BETA)!!
        assertEquals("hongguo-watch-2.11.5-beta-universal.apk", picked.assetName)
        assertEquals(12345678L, picked.assetSize)
        assertEquals("abc123", picked.assetDigest)
        assertTrue(picked.notes.contains("支持 beta 通道"))
    }

    @Test
    fun brokenJsonReturnsNull() {
        assertNull(RemoteUpdate.pickBestRelease("not json", RemoteUpdate.Channel.BETA))
        assertNull(RemoteUpdate.pickBestRelease("[]", RemoteUpdate.Channel.BETA))
    }

    @Test
    fun apiCandidatesPutMirrorFirstThenDirect() {        // 检查更新也必须镜像优先：国内手表直连 api.github.com 必然超时。
        val api = "https://api.github.com/repos/sanshuiiii1234/djw-hgzdxg-watch/releases/latest"
        val urls = RemoteUpdate.apiCandidateUrls(api)
        // 首个是镜像（以 gh-proxy 之类的 https://gh 开头），最后一个是直连
        assertTrue(urls.first().contains("gh-proxy.com"))
        assertTrue(urls.first().endsWith(api))
        assertEquals(api, urls.last())
        // 镜像候选都必须是「前缀 + 原始 API 地址」，保证代理路径正确
        assertTrue(urls.dropLast(1).all { it.endsWith(api) })
    }

    // ---- 更新通道：正式版 / 测试版 ----

    @Test
    fun defaultChannelFollowsInstalledBuildType() {
        assertEquals(RemoteUpdate.Channel.STABLE, RemoteUpdate.defaultChannel("2.24.1"))
        assertEquals(RemoteUpdate.Channel.BETA, RemoteUpdate.defaultChannel("2.24.8-beta"))
        assertEquals(RemoteUpdate.Channel.BETA, RemoteUpdate.defaultChannel("2.25.0-rc1"))
    }

    @Test
    fun parseChannelReadsPersistedValueAndFallsBackToDefault() {
        // 用户显式选过就按用户选择（beta 包也能切回正式通道，反之亦然）
        assertEquals(RemoteUpdate.Channel.STABLE, RemoteUpdate.parseChannel("stable", "2.24.8-beta"))
        assertEquals(RemoteUpdate.Channel.BETA, RemoteUpdate.parseChannel("beta", "2.24.1"))
        assertEquals(RemoteUpdate.Channel.BETA, RemoteUpdate.parseChannel(" BETA ", "2.24.1"))
        // 没有存过或值非法 → 按当前安装包类型给默认通道
        assertEquals(RemoteUpdate.Channel.STABLE, RemoteUpdate.parseChannel(null, "2.24.1"))
        assertEquals(RemoteUpdate.Channel.BETA, RemoteUpdate.parseChannel(null, "2.24.8-beta"))
        assertEquals(RemoteUpdate.Channel.BETA, RemoteUpdate.parseChannel("junk", "2.24.8-beta"))
    }

    @Test
    fun stableChannelPicksLatestStableEvenWhenBetaIsNewer() {
        val json = listJson(
            releaseJson("v2.25.0"),
            releaseJson("v2.25.1-beta", prerelease = true),
        )
        val picked = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.STABLE)
        assertEquals("2.25.0", picked?.versionName)
        assertFalse(picked!!.prerelease)
    }

    @Test
    fun betaChannelPicksOnlyPrereleaseAndNeverStable() {
        // 测试通道里同时有更新的正式版与更旧的测试版时，只能选出测试版
        val json = listJson(
            releaseJson("v2.25.0"),
            releaseJson("v2.25.1-beta", prerelease = true),
            releaseJson("v2.24.9-beta", prerelease = true),
        )
        val picked = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.BETA)
        assertEquals("2.25.1-beta", picked?.versionName)
        assertTrue(picked!!.prerelease)
    }

    @Test
    fun betaChannelReturnsNullWhenNoPrereleaseExists() {
        val json = listJson(
            releaseJson("v2.25.0"),
            releaseJson("v2.24.1"),
        )
        assertNull(RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.BETA))
    }

    @Test
    fun betaSuffixCountsAsPrereleaseEvenIfFlagMissed() {
        val json = listJson(
            releaseJson("v2.25.0"),
            releaseJson("v2.25.1-beta", prerelease = false),
        )
        val picked = RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.BETA)
        assertEquals("2.25.1-beta", picked?.versionName)
        assertTrue(picked!!.prerelease)
        // 正式通道里带 beta 后缀的包即使漏标也不能混入
        assertEquals("2.25.0", RemoteUpdate.pickBestRelease(json, RemoteUpdate.Channel.STABLE)?.versionName)
    }
}
