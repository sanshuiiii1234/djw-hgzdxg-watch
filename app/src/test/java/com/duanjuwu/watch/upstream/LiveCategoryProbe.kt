package com.duanjuwu.watch.upstream

import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/**
 * Live category landpage probe.
 * `HONGGUO_LIVE_PROBE=1 ./gradlew :app:testDebugUnitTest --tests '*.LiveCategoryProbe' --info`
 */
class LiveCategoryProbe {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()
    private val signer = Signer()

    @Test
    fun probeCategory() {
        val enabled =
            System.getenv("HONGGUO_LIVE_PROBE") == "1" ||
                System.getProperty("hongguo.liveProbe") == "1"
        Assume.assumeTrue("Set HONGGUO_LIVE_PROBE=1", enabled)

        val seed = VendorConstants.device + mapOf("cdid" to UUID.randomUUID().toString())
        val registerBody = DeviceRegister.payload(seed)
        val registerReq = Request.Builder().url(DeviceRegister.url())
        DeviceRegister.headers(registerBody, seed).forEach { (k, v) -> registerReq.header(k, v) }
        registerReq.post(registerBody.toRequestBody("application/octet-stream".toMediaType()))

        val registered = http.newCall(registerReq.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            DeviceRegister.parse(text, response.headers("Set-Cookie"))
        }
        requireNotNull(registered) { "device_register failed" }
        val identity = VendorConstants.device.toMutableMap()
        identity["device_id"] = registered.deviceId
        identity["iid"] = registered.installId
        identity["cdid"] = seed.getValue("cdid")
        val values = identity.toMutableMap()
        for (k in listOf("version_code", "manifest_version_code", "update_version_code", "pv_player")) {
            values[k] = "73532"
        }
        values["version_name"] = "7.3.5.32"

        // 全量主题：哪些题材有数据
        val themeIds = listOf(
            "cate_9165" to "动作", "cate_9163" to "冒险", "cate_9164" to "魔幻",
            "cate_5000" to "爱情", "cate_5001" to "家庭", "cate_5002" to "家族",
            "cate_5003" to "萌宝", "cate_5004" to "悬疑", "cate_5006" to "志怪",
            "cate_5007" to "古装", "cate_5008" to "玄幻", "cate_5009" to "奇幻",
            "cate_5010" to "成长", "cate_5011" to "传奇", "cate_5021" to "年代",
            "cate_5022" to "都市", "cate_5023" to "青春", "cate_5024" to "喜剧",
            "cate_5025" to "科幻", "cate_5026" to "灾难", "cate_5028" to "战争",
            "cate_5029" to "综艺", "cate_5030" to "剧情", "cate_5031" to "反转",
            "cate_5132" to "惊悚", "cate_5133" to "恐怖",
        )
        for ((sid, label) in themeIds) {
            val res = query(values, JSONObject().put("category_dim_theme", JSONArray().put(sid)), "default")
            val count = res?.first?.optJSONArray("video_data")?.length() ?: -1
            println("PROBE theme $label($sid) count=$count")
        }

        // 魔幻：多种参数变体
        val variants = listOf(
            "no_req_scene" to JSONObject(),
            "client_req_type=1" to JSONObject().put("client_req_type", 1),
            "client_req_type=2" to JSONObject().put("client_req_type", 2),
            "client_req_type=4" to JSONObject().put("client_req_type", 4),
            "need_selector=true" to JSONObject().put("need_selector_panel", true),
            "req_type=only_content" to JSONObject().put("req_type", "only_content"),
            "filter_ids" to JSONObject().put("filter_ids", "cate_9164"),
            "limit=50" to JSONObject().put("limit", 50),
            "offset=24" to JSONObject().put("offset", 24),
        )
        for ((name, patch) in variants) {
            val res = query(
                values,
                JSONObject().put("category_dim_theme", JSONArray().put("cate_9164")),
                "default",
                patch,
            )
            val d = res?.first
            println(
                "PROBE variant $name videos=${d?.optJSONArray("video_data")?.length()} " +
                    "has_more=${d?.optBoolean("has_more")} code=${res?.second}",
            )
        }

        // 推荐流前几条是否是推荐页那种 banner 内容
        val rec = queryVals(values, JSONObject().put("tab_type", "16").put("bottom_tab_type", "7")
            .put("landing_bottom_tab_type", "7").put("offset", 0).put("client_req_type", 1), null)
        println("PROBE recommend raw_len=${rec?.take(200)}")
    }

    private fun query(
        values: Map<String, String>,
        select: JSONObject,
        reqScene: String,
        patch: JSONObject = JSONObject(),
    ): Pair<JSONObject, Int>? {
        val selected = JSONObject()
        for (key in listOf(
            "genre", "category_dim_theme", "category_dim_role", "category_dim_epoch",
            "sort", "gender", "online_time", "creation_status",
        )) {
            selected.put(key, select.optJSONArray(key) ?: JSONArray())
        }
        val bodyObj = JSONObject()
            .put("offset", 0)
            .put("limit", 24)
            .put("need_selector_panel", false)
            .put("select_items", selected)
            .put("session_id", "")
            .put("req_type", "default")
            .put("client_req_type", 3)
            .put("filter_ids", "")
            .put("req_scene", reqScene)
        patch.keys().forEach { k -> bodyObj.put(k, patch.get(k)) }
        val body = bodyObj.toString().toByteArray(Charsets.UTF_8)
        for (host in listOf("api5-normal-sinfonlinea.fqnovel.com", "api5-normal-hl.fqnovel.com")) {
            try {
                val signed = signer.sign(
                    "https://$host/reading/distribution/category/landpage/v/",
                    values,
                    body = body,
                )
                val builder = Request.Builder().url(signed.url)
                    .header("User-Agent", VendorConstants.VIDEO_UA)
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                signed.headers.forEach { (k, v) -> builder.header(k, v) }
                val req = builder.post(body.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
                val text = http.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                    response.body?.string().orEmpty()
                }
                val root = JSONObject(text)
                val code = root.optInt("code", -1)
                if (code != 0) return null
                val data = root.optJSONObject("data") ?: return null
                return data to code
            } catch (e: Exception) {
                println("PROBE err=$host ${e.message}")
            }
        }
        return null
    }

    private fun queryVals(values: Map<String, String>, params: JSONObject, body: ByteArray?): String? {
        val v = values.toMutableMap()
        params.keys().forEach { k -> v[k] = params.optString(k) }
        return try {
            val signed = signer.sign(
                "https://api5-normal-sinfonlinea.fqnovel.com/reading/bookapi/bookmall/tab/v1/",
                v,
            )
            val builder = Request.Builder().url(signed.url)
                .header("User-Agent", VendorConstants.VIDEO_UA)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
            signed.headers.forEach { (k, val2) -> builder.header(k, val2) }
            http.newCall(builder.build()).execute().use { r -> r.body?.string().orEmpty() }
        } catch (e: Exception) {
            "ERR ${e.message}"
        }
    }
}
