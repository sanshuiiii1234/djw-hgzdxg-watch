package com.duanjuwu.watch.data

import com.duanjuwu.watch.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 应用内公告 / 更新通知。
 *
 * 公告内容放在仓库的 `notice.json`，App 冷启动时拉取一次：
 * - 每条公告有唯一 [id]，用户看过一次后写入本地已读集合，不再重复弹；
 * - [minAppVersion] 表示「仅当当前版本 **低于** 此版本时才显示」，用来提示升级；
 *   留空表示对所有版本显示（如活动公告）；
 * - [action] 决定主按钮行为：`update` 跳检查更新页，`link` 打开 [actionUrl]，其余只关闭。
 *
 * 内容由运营侧改 `notice.json` 即可下发，**无需发新 APK**；老版本若没有本模块
 * （如 v2.10.5）则收不到，这是客户端能力限制，不是服务端能绕过的。
 *
 * 网络遵循「镜像优先 + 直连兜底」，与 [RemoteUpdate] 国内可达策略一致。
 */
object AppNotice {
    private const val REPO = "sanshuiiii1234/djw-hgzdxg-watch"
    /** 公告 JSON 原始地址；镜像前缀 + 该地址。 */
    private const val RAW_URL =
        "https://raw.githubusercontent.com/$REPO/main/notice.json"
    private val MIRRORS = listOf("https://gh-proxy.com/", "https://ghfast.top/")

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    data class Notice(
        val id: String,
        val title: String,
        val body: String,
        /** 仅当当前版本低于该版本时显示；空 = 所有版本显示。 */
        val minAppVersion: String = "",
        /** none / update / link。 */
        val action: String = ACTION_NONE,
        val actionUrl: String = "",
    ) {
        companion object {
            const val ACTION_NONE = "none"
            const val ACTION_UPDATE = "update"
            const val ACTION_LINK = "link"
        }
    }

    /** 镜像优先、直连兜底。抽成 internal 纯函数便于单测。 */
    internal fun candidateUrls(url: String): List<String> =
        buildList {
            MIRRORS.forEach { add(it + url) }
            add(url)
        }

    /**
     * 从公告列表中挑出「当前应当弹出」的一条：
     * 未读、且通过版本门控（当前版本 < [Notice.minAppVersion]）；按 JSON 顺序取第一条。
     * 纯函数，不依赖 Android/Context，便于单测。
     */
    fun pickCurrent(
        notices: List<Notice>,
        currentVersion: String,
        seenIds: Set<String>,
    ): Notice? = notices.firstOrNull { notice ->
        val unseen = notice.id.isNotBlank() && notice.id !in seenIds
        val versionGate = notice.minAppVersion.isBlank() ||
            RemoteUpdate.isNewer(notice.minAppVersion, currentVersion)
        unseen && versionGate
    }

    /** 阻塞拉取并解析公告列表；调用方放 IO 线程。任一环节失败返回空列表，绝不打断启动。 */
    fun fetch(): List<Notice> {
        for (candidate in candidateUrls(RAW_URL)) {
            val text = runCatching {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", "HongguoWatch/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) response.body?.string() else null
                }
            }.getOrNull() ?: continue
            val parsed = runCatching { parseNotices(text) }.getOrNull()
            if (parsed != null) return parsed
        }
        return emptyList()
    }

    /** 解析 `{"notices":[...]}`；容忍顶层直接是数组。非法字段跳过而不是整体失败。 */
    internal fun parseNotices(json: String): List<Notice> {
        val trimmed = json.trim()
        val array = if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
        } else {
            JSONObject(trimmed).optJSONArray("notices") ?: return emptyList()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                if (id.isEmpty()) continue
                add(
                    Notice(
                        id = id,
                        title = item.optString("title").trim(),
                        body = item.optString("body").trim(),
                        minAppVersion = item.optString("min_app_version").trim(),
                        action = item.optString("action").trim()
                            .ifEmpty { Notice.ACTION_NONE },
                        actionUrl = item.optString("action_url").trim(),
                    ),
                )
            }
        }
    }
}
