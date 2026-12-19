package com.duanjuwu.watch.data

import android.content.Context
import com.duanjuwu.watch.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 在线更新：从 GitHub Releases 读取最新版本，拼出 APK 下载地址。
 *
 * 检查优先走 API（能拿到资产大小与摘要）；API 被限流或不可达时，
 * 退到 `releases/latest` 的 302 跳转，只解析 tag 并按约定拼资产名。
 * 下载本身交给 [UpdateApkInstaller]，它已支持多源回退、进度与校验。
 */
object RemoteUpdate {
    const val REPO = "sanshuiiii1234/djw-hgzdxg-watch"
    const val PAGE_LATEST = "https://github.com/$REPO/releases/latest"

    private const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val API_RELEASES = "https://api.github.com/repos/$REPO/releases?per_page=30"
    private const val PREFS = "remote_update"
    private const val KEY_LAST_CHECK = "last_check_at"
    private const val KEY_PENDING_VERSION = "pending_version"
    private const val KEY_PENDING_TAG = "pending_tag"
    private const val KEY_CHANNEL = "update_channel"

    /**
     * 更新通道：用户可在更新页切换。
     * [STABLE] 只检测/推送正式版；[BETA] 只检测/推送预发布版（beta / rc）。
     */
    enum class Channel(val storageValue: String) {
        STABLE("stable"),
        BETA("beta"),
    }

    /**
     * 默认通道：beta / rc 安装包默认走测试通道，正式包默认走正式通道。
     * 这样给测试用户装的 beta 包打开更新页就能直接检查到后续 beta。
     */
    fun defaultChannel(versionName: String): Channel {
        val lower = versionName.lowercase()
        return if (lower.contains("beta") || lower.contains("rc")) Channel.BETA else Channel.STABLE
    }

    /**
     * 解析持久化的通道值；缺省或非法时回落到与当前安装包匹配的默认通道。
     * 抽成纯函数便于单测。
     */
    internal fun parseChannel(raw: String?, versionName: String): Channel =
        when (raw?.trim()?.lowercase()) {
            "stable", "release" -> Channel.STABLE
            "beta", "prerelease" -> Channel.BETA
            else -> defaultChannel(versionName)
        }

    /** 当前选中的更新通道（本机持久化，默认按安装包类型）。 */
    fun channel(context: Context): Channel = parseChannel(
        prefs(context).getString(KEY_CHANNEL, null),
        BuildConfig.VERSION_NAME,
    )

    /** 切换更新通道；切到另一通道时清掉旧的待更新提示，避免首页卡片残留旧通道版本。 */
    fun setChannel(context: Context, channel: Channel) {
        val prefs = prefs(context)
        if (prefs.getString(KEY_CHANNEL, null) == channel.storageValue) return
        prefs.edit()
            .putString(KEY_CHANNEL, channel.storageValue)
            .remove(KEY_PENDING_VERSION)
            .remove(KEY_PENDING_TAG)
            .apply()
    }

    /** 版本名是否带预发布后缀（beta / rc / alpha），兼容 GitHub prerelease 标记漏标的情况。 */
    fun isPrereleaseVersion(versionName: String): Boolean {
        val marker = versionName.substringAfter('-', "").lowercase()
        return marker.startsWith("beta") || marker.startsWith("rc") || marker.startsWith("alpha")
    }

    /** 静默检查间隔：一天一次。 */
    private const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    /** 国内直连 GitHub 常失败，按序尝试这些前缀（用于 release 下载路径）。 */
    private val MIRRORS = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/",
        "https://gh-proxy.org/",
    )

    /**
     * 能代理 GitHub **API**（api.github.com）的镜像。
     *
     * 实测：gh-proxy.com、gh-proxy.org 均可代理 API（含 /releases 列表与查询参数）并支持 Range 206；
     * ghfast.top、ghproxy.net 对 api.github.com 返回 403，只支持下载路径，故不列入。
     * 检查更新本身走 API，所以必须用这份专用列表，否则国内手表直连 api 必然超时。
     */
    private val API_MIRRORS = listOf(
        "https://gh-proxy.com/",
        "https://gh-proxy.org/",
    )

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    data class Release(
        val versionName: String,
        val tag: String,
        val assetName: String?,
        val assetSize: Long,
        val assetDigest: String?,
        val notes: List<String>,
        val pageUrl: String,
        /** 预发布版（beta / rc）。只在用户主动「检查更新」时才会被推送，不参与静默提示。 */
        val prerelease: Boolean = false,
    ) {
        /** 国内镜像优先，直连兜底；同一下载路径加上镜像前缀。 */
        val downloadUrls: List<String>
            get() {
                val name = assetName ?: "hongguo-watch-$versionName-universal.apk"
                return buildDownloadUrls(tag, name)
            }
    }

    sealed class CheckResult {
        data class Newer(val release: Release) : CheckResult()
        data class UpToDate(val release: Release?) : CheckResult()
        data class Failed(val message: String) : CheckResult()
    }

    /** `v2.10.5` / `2.10.5` / `version 2.10.5` → [2, 10, 5]；解析不了返回 null。 */
    fun parseVersion(text: String): List<Int>? {
        val match = Regex("(\\d+(?:\\.\\d+)+)").find(text.trim()) ?: return null
        val parts = match.groupValues[1].split('.').mapNotNull { it.toIntOrNull() }
        return parts.ifEmpty { null }
    }

    /** 语义版本比较；缺位按 0 处理，`2.10.10` 大于 `2.10.9`。 */
    fun compareVersion(candidate: String, current: String): Int {
        val a = parseVersion(candidate) ?: return 0
        val b = parseVersion(current) ?: return 0
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean =
        compareVersion(candidate, current) > 0

    /**
     * `v2.11.4-beta` → `2.11.4-beta`（保留 beta / rc 后缀用于展示）。
     * 解析不出数字版本时返回 null。
     */
    fun versionLabelFrom(tag: String): String? {
        val trimmed = tag.trim()
        val noPrefix = if (trimmed.length > 1 && (trimmed[0] == 'v' || trimmed[0] == 'V') &&
            trimmed[1].isDigit()
        ) {
            trimmed.substring(1)
        } else {
            trimmed
        }
        return noPrefix.takeIf { parseVersion(it) != null }
    }

    /** 从 `.../releases/tag/v2.10.5` 取 `v2.10.5`。 */
    fun parseTagFromLocation(location: String?): String? {
        val path = location?.substringBefore('?')?.trimEnd('/') ?: return null
        val marker = "/tag/"
        val idx = path.indexOf(marker)
        if (idx < 0) return null
        val tag = path.substring(idx + marker.length).trim('/')
        return tag.ifBlank { null }
    }

    /**
     * 国内手表直连 github.com 常卡在连接超时（进度停在 0%），所以镜像优先、直连兜底。
     * 镜像若返回短包会被大小/摘要校验挡下并自动换下一个，不会装到错包。
     */
    fun buildDownloadUrls(tag: String, assetName: String): List<String> {
        val direct = "https://github.com/$REPO/releases/download/$tag/$assetName"
        return buildList {
            MIRRORS.forEach { add(it + direct) }
            add(direct)
        }
    }

    /** 历史版本回退：由版本名推出 Release tag（如 `2.26.0` → `v2.26.0`）。 */
    internal fun rollbackTag(versionName: String): String = "v${versionName.trim()}"

    /** 历史版本回退：由版本名推出资产名（与打包脚本命名一致）。 */
    internal fun rollbackAsset(versionName: String): String =
        "hongguo-watch-${versionName.trim()}-universal.apk"

    /** 历史版本回退：该 tag 的发布页地址。 */
    internal fun rollbackPageUrl(versionName: String): String =
        "https://github.com/$REPO/releases/tag/${rollbackTag(versionName)}"

    /**
     * 检查更新时 API 候选地址：镜像优先、直连兜底。
     * 抽成 internal 纯函数便于单测确认「镜像排在直连前面」。
     */
    internal fun apiCandidateUrls(url: String): List<String> =
        buildList {
            API_MIRRORS.forEach { add(it + url) }
            add(url)
        }

    /**
     * 依次尝试镜像前缀 + 直连，返回第一个 2xx 响应体；全部失败返回 null。
     * 网络异常、超时都吞掉继续下一个候选，不影响主流程。
     */
    private fun fetchBody(url: String, accept: String? = null): String? {
        for (candidate in apiCandidateUrls(url)) {
            val request = Request.Builder()
                .url(candidate)
                .apply { if (accept != null) header("Accept", accept) }
                .header("User-Agent", "HongguoWatch/${BuildConfig.VERSION_NAME}")
                .get()
                .build()
            val body = runCatching {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) response.body?.string() else null
                }
            }.getOrNull()
            if (body != null) return body
        }
        return null
    }

    /**
     * 阻塞检查，调用方放在 IO 线程。
     *
     * 按所选通道严格隔离：正式通道只认正式版（`releases/latest`）；
     * 测试通道只认预发布版（beta / rc），不会把正式版当成测试通道的更新，
     * 也绝不回落到正式版。
     */
    fun checkLatest(channel: Channel = Channel.STABLE): CheckResult =
        when (channel) {
            Channel.STABLE -> checkStable()
            Channel.BETA -> checkBeta()
        }

    private fun checkStable(): CheckResult {
        val viaApi = runCatching { fetchViaApi() }.getOrNull()
            ?.takeUnless { it.prerelease || isPrereleaseVersion(it.versionName) }
        if (viaApi != null) return toResult(viaApi)
        val tag = runCatching { fetchLatestTag() }.getOrNull()
            ?: return CheckResult.Failed("无法连接更新服务")
        val version = versionLabelFrom(tag)
            ?: return CheckResult.Failed("版本号解析失败")
        if (isPrereleaseVersion(version)) return CheckResult.Failed("更新服务返回了非正式版")
        val release = Release(
            versionName = version,
            tag = tag,
            assetName = "hongguo-watch-$version-universal.apk",
            assetSize = 0L,
            assetDigest = null,
            notes = builtInNotes(version),
            pageUrl = "https://github.com/$REPO/releases/tag/$tag",
        )
        return toResult(release)
    }

    /** 测试通道：只从 `/releases` 列表里挑预发布版，没有或拉不到都不回落正式版。 */
    private fun checkBeta(): CheckResult {
        val text = fetchBody(API_RELEASES, accept = "application/vnd.github+json")
            ?: return CheckResult.Failed("无法连接更新服务")
        if (runCatching { JSONArray(text) }.isFailure) {
            return CheckResult.Failed("更新服务返回异常")
        }
        val release = pickBestRelease(text, Channel.BETA)
            ?: return CheckResult.UpToDate(null)
        return toResult(release)
    }

    private fun toResult(release: Release): CheckResult =
        if (isNewer(release.versionName, BuildConfig.VERSION_NAME)) {
            CheckResult.Newer(release)
        } else {
            CheckResult.UpToDate(release)
        }

    private fun fetchViaApi(): Release? {
        val text = fetchBody(API_LATEST, accept = "application/vnd.github+json") ?: return null
        return runCatching { buildRelease(JSONObject(text)) }.getOrNull()
    }

    /**
     * 从 `/releases` 的 JSON 数组里按通道挑出版本号最高的一个：
     * 正式通道只看正式版，测试通道只看预发布版（beta / rc / alpha）。
     * 两个通道互不混入；没有匹配项返回 null。抽成纯函数便于单测覆盖过滤规则。
     */
    internal fun pickBestRelease(listJson: String, channel: Channel): Release? {
        val array = runCatching { JSONArray(listJson) }.getOrNull() ?: return null
        var best: Release? = null
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optBoolean("draft")) continue
            val release = buildRelease(item) ?: continue
            val prerelease = release.prerelease || isPrereleaseVersion(release.versionName)
            val matches = when (channel) {
                Channel.STABLE -> !prerelease
                Channel.BETA -> prerelease
            }
            if (!matches) continue
            val current = best
            best = when {
                current == null -> release
                compareVersion(release.versionName, current.versionName) > 0 -> release
                else -> current
            }
        }
        return best
    }

    private fun buildRelease(json: JSONObject): Release? {
        val tag = json.optString("tag_name").ifBlank { return null }
        val versionName = versionLabelFrom(tag) ?: return null
        val prerelease = json.optBoolean("prerelease") || isPrereleaseVersion(versionName)
        var assetName: String? = null
        var assetSize = 0L
        var digest: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            var fallback: JSONObject? = null
            for (i in 0 until assets.length()) {
                val item = assets.optJSONObject(i) ?: continue
                val name = item.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                if (name.contains("universal", ignoreCase = true)) {
                    assetName = name
                    assetSize = item.optLong("size", 0L)
                    digest = item.optString("digest")
                        .takeIf { it.startsWith("sha256:") }
                        ?.removePrefix("sha256:")
                    break
                }
                if (fallback == null) fallback = item
            }
            if (assetName == null && fallback != null) {
                assetName = fallback.optString("name")
                assetSize = fallback.optLong("size", 0L)
                digest = fallback.optString("digest")
                    .takeIf { it.startsWith("sha256:") }
                    ?.removePrefix("sha256:")
            }
        }
        val notes = parseNotes(json.optString("body")).ifEmpty { builtInNotes(versionName) }
        return Release(
            versionName = versionName,
            tag = tag,
            assetName = assetName,
            assetSize = assetSize,
            assetDigest = digest,
            notes = notes,
            pageUrl = "https://github.com/$REPO/releases/tag/$tag",
            prerelease = prerelease,
        )
    }

    /** Release 正文常是 markdown 列表，粗抽成纯文本行，最多 8 条。 */
    private fun parseNotes(body: String?): List<String> =
        body.orEmpty().lineSequence()
            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("#").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("<!--") && !it.startsWith("```") }
            .take(8)
            .toList()

    private fun fetchLatestTag(): String? {
        // 镜像优先、直连兜底。镜像可能直接跟随跳转返回 200，所以两种方式都试：
        // 不跟随跳转时读 Location 头；跟随跳转时读最终 URL。
        val noRedirect = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
        for (candidate in apiCandidateUrls(PAGE_LATEST)) {
            val request = Request.Builder()
                .url(candidate)
                .header("User-Agent", "HongguoWatch/${BuildConfig.VERSION_NAME}")
                .get()
                .build()
            val fromLocation = runCatching {
                noRedirect.newCall(request).execute().use { response ->
                    parseTagFromLocation(response.header("Location"))
                }
            }.getOrNull()
            if (fromLocation != null) return fromLocation

            val fromFinalUrl = runCatching {
                client.newCall(request).execute().use { response ->
                    parseTagFromLocation(response.request.url.toString())
                }
            }.getOrNull()
            if (fromFinalUrl != null) return fromFinalUrl
        }
        return null
    }

    private fun builtInNotes(version: String): List<String> =
        AppReleases.ALL.firstOrNull { it.versionName == version }?.notes.orEmpty()

    // ---- 静默检查状态 ----

    fun shouldAutoCheck(context: Context): Boolean {
        val last = prefs(context).getLong(KEY_LAST_CHECK, 0L)
        return System.currentTimeMillis() - last >= CHECK_INTERVAL_MS
    }

    fun markChecked(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    fun savePending(context: Context, release: Release) {
        prefs(context).edit()
            .putString(KEY_PENDING_VERSION, release.versionName)
            .putString(KEY_PENDING_TAG, release.tag)
            .apply()
    }

    fun pendingVersion(context: Context): String? =
        prefs(context).getString(KEY_PENDING_VERSION, null)
            ?.takeIf { isNewer(it, BuildConfig.VERSION_NAME) }

    fun clearPending(context: Context) {
        prefs(context).edit()
            .remove(KEY_PENDING_VERSION)
            .remove(KEY_PENDING_TAG)
            .apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
