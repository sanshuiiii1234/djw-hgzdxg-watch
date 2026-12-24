// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import android.content.Context
import com.duanjuwu.watch.data.safeSharedPreferences
import org.json.JSONObject

/** 内置通道固定公网地址：由应用统一提供的免费中转，Key 由服务端持有，客户端零配置。 */
const val DEFAULT_RELAY_URL = "https://ae9168a7e0cbbf982.app.workbuddy.host/chat/completions?sharecode=77MX36BKJC"

/** Agent 推荐的用户配置（Key 只存本机，不上传、不转发）。 */
data class AgentTasteSettings(
    val enabled: Boolean = false,
    val presetId: String = "agnes_relay",
    val baseUrl: String = "https://api.agnes-ai.cn/v1",
    val apiKey: String = "",
    val model: String = "agnes-3.0-flash",
    val useVisionModel: Boolean = false,
    /** 内置通道的中转服务地址（完整 /chat/completions 端点），Key 由服务端统一提供。 */
    val relayUrl: String = DEFAULT_RELAY_URL,
) {

    /** 是否使用「内置通道」：Key 由用户自己的中转服务注入，客户端不显示、不发送 Key。 */
    val isBuiltInChannel: Boolean
        get() = AgentTastePresets.byId(presetId)?.builtInChannel == true

    /** 实际请求端点：内置通道直连中转地址；其余按 OpenAI 兼容规则拼接。 */
    val effectiveEndpoint: String
        get() = if (isBuiltInChannel) AgentTasteClient.normalizeEndpointUrl(relayUrl)
        else AgentTasteClient.chatUrl(baseUrl)

    /** 截图找剧时用的模型：勾选了视觉模型且预设提供了才替换。 */
    val visionModel: String
        get() = if (useVisionModel) AgentTastePresets.byId(presetId)?.visionModel.orEmpty() else ""
}

/** 一个 Agent 方案各自绑定的地址 / Key / 模型（切换方案时自动恢复）。 */
data class PresetBinding(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
) {
    val hasKey: Boolean get() = apiKey.isNotBlank()
}

/** 一次排序可用的语义增强结果；任何字段为空都代表「退回经典本地」。 */
data class SemanticResult(
    val boost: Map<String, Float> = emptyMap(),
    val reasons: Map<String, String> = emptyMap(),
    val profileSummary: String = "",
) {
    val isEmpty: Boolean get() = boost.isEmpty()
}

/** Agent 运行诊断：让用户能核对「AI 到底跑没跑、成功没、什么时候更新的」。 */
data class AgentRunStatus(
    val profileAt: Long = 0L,
    val scoreAt: Long = 0L,
    val scoredCount: Int = 0,
    val runCount: Int = 0,
    val lastError: String = "",
) {
    val everSucceeded: Boolean get() = profileAt > 0L || scoreAt > 0L
}

/**
 * Agent 画像与语义分的本机缓存。
 *
 * 画像只在行为指纹变化时重算；语义分按候选集缓存，首屏直接读缓存零网络，
 * 后台再异步刷新，保证刷剧秒开不被 LLM 拖慢。
 */
class AgentTasteStore(context: Context) {

    private val prefs = context.safeSharedPreferences(PREFS_NAME)

    @Volatile
    private var cachedSettings: AgentTasteSettings? = null

    fun settings(): AgentTasteSettings = cachedSettings ?: loadSettings().also { cachedSettings = it }

    fun save(settings: AgentTasteSettings) {
        val clean = settings.copy(
            baseUrl = AgentTasteClient.normalizeBaseUrl(settings.baseUrl),
            apiKey = settings.apiKey.trim(),
            model = settings.model.trim(),
            relayUrl = AgentTasteClient.normalizeEndpointUrl(settings.relayUrl).ifBlank { DEFAULT_RELAY_URL },
        )
        cachedSettings = clean
        prefs.edit()
            .putBoolean(KEY_ENABLED, clean.enabled)
            .putString(KEY_PRESET, clean.presetId)
            .putString(KEY_BASE, clean.baseUrl)
            .putString(KEY_KEY, clean.apiKey)
            .putString(KEY_MODEL, clean.model)
            .putBoolean(KEY_VISION, clean.useVisionModel)
            .putString(KEY_RELAY, clean.relayUrl)
            .apply()
    }

    private fun loadSettings(): AgentTasteSettings = AgentTasteSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        presetId = prefs.getString(KEY_PRESET, "agnes_relay").orEmpty(),
        baseUrl = prefs.getString(KEY_BASE, "https://api.agnes-ai.cn/v1").orEmpty(),
        apiKey = prefs.getString(KEY_KEY, "").orEmpty(),
        model = prefs.getString(KEY_MODEL, "agnes-3.0-flash").orEmpty(),
        useVisionModel = prefs.getBoolean(KEY_VISION, false),
        relayUrl = prefs.getString(KEY_RELAY, DEFAULT_RELAY_URL).orEmpty().ifBlank { DEFAULT_RELAY_URL },
    )

    /** 已保存的各方案 Key/地址/模型（presetId → 绑定）。 */
    fun bindings(): Map<String, PresetBinding> = runCatching {
        val json = JSONObject(prefs.getString(KEY_BINDINGS, "").orEmpty())
        val out = LinkedHashMap<String, PresetBinding>()
        json.keys().forEach { id ->
            val row = json.optJSONObject(id) ?: return@forEach
            out[id] = PresetBinding(
                baseUrl = row.optString("baseUrl", ""),
                apiKey = row.optString("apiKey", ""),
                model = row.optString("model", ""),
            )
        }
        out
    }.getOrDefault(emptyMap())

    fun bindingFor(presetId: String): PresetBinding? = bindings()[presetId]

    /** 保存某个方案的配置；空 Key 不清掉已有保存（避免误把已绑定 Key 擦掉）。 */
    fun saveBinding(presetId: String, binding: PresetBinding) {
        if (presetId.isBlank()) return
        val all = bindings().toMutableMap()
        val merged = binding.copy(
            apiKey = binding.apiKey.trim().ifBlank { all[presetId]?.apiKey.orEmpty() },
        )
        all[presetId] = merged
        val json = JSONObject()
        all.forEach { (id, b) ->
            json.put(id, JSONObject().apply {
                put("baseUrl", b.baseUrl)
                put("apiKey", b.apiKey)
                put("model", b.model)
            })
        }
        prefs.edit().putString(KEY_BINDINGS, json.toString()).apply()
    }

    fun profile(): AgentTasteProfile = runCatching {
        val json = JSONObject(prefs.getString(KEY_PROFILE, "").orEmpty())
        AgentTasteProfile(
            likes = json.optJSONArray("likes")?.strings().orEmpty(),
            dislikes = json.optJSONArray("dislikes")?.strings().orEmpty(),
            summary = json.optString("summary", ""),
            fingerprint = json.optString("fingerprint", ""),
            generatedAt = json.optLong("generatedAt", 0L),
            confirmed = json.optBoolean("confirmed", false),
            draftText = json.optString("draftText", ""),
            aiDraftText = json.optString("aiDraftText", ""),
            preferenceText = json.optString("preferenceText", ""),
            rules = json.optJSONArray("rules")?.strings().orEmpty(),
        )
    }.getOrDefault(AgentTasteProfile())

    fun saveProfile(profile: AgentTasteProfile) {
        val json = JSONObject().apply {
            put("likes", org.json.JSONArray(profile.likes))
            put("dislikes", org.json.JSONArray(profile.dislikes))
            put("summary", profile.summary)
            put("fingerprint", profile.fingerprint)
            put("generatedAt", profile.generatedAt)
            put("confirmed", profile.confirmed)
            put("draftText", profile.draftText)
            put("aiDraftText", profile.aiDraftText)
            put("preferenceText", profile.preferenceText)
            put("rules", org.json.JSONArray(profile.rules))
        }
        prefs.edit().putString(KEY_PROFILE, json.toString()).apply()
    }

    /** Agent 最近推荐过的剧（最多 10 条，按时间倒序、id 去重），供用户核验推荐是否运行。 */
    fun recentRecommendations(): List<AgentRecommendItem> = runCatching {
        val arr = org.json.JSONArray(prefs.getString(KEY_RECENT_RECS, "").orEmpty())
        (0 until arr.length()).mapNotNull { i ->
            val row = arr.optJSONObject(i) ?: return@mapNotNull null
            AgentRecommendItem(
                id = row.optString("id", ""),
                title = row.optString("title", ""),
                boost = row.optDouble("boost", 0.0).toFloat().coerceIn(-2f, 2f),
                reason = row.optString("reason", ""),
                at = row.optLong("at", 0L),
            )
        }.take(10)
    }.getOrDefault(emptyList())

    /** 把本次打分里得分最高的正分剧并入最近推荐列表（保留最新 10 条）。 */
    fun recordRecommendations(items: List<AgentRecommendItem>) {
        val merged = LinkedHashMap<String, AgentRecommendItem>()
        (items + recentRecommendations()).forEach { item ->
            if (item.id.isNotBlank() && !merged.containsKey(item.id)) merged[item.id] = item
        }
        val arr = org.json.JSONArray()
        merged.values.sortedByDescending { it.at }.take(10).forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("boost", item.boost.toDouble())
                put("reason", item.reason)
                put("at", item.at)
            })
        }
        prefs.edit().putString(KEY_RECENT_RECS, arr.toString()).apply()
    }

    /** 上次算出的语义分（按剧 id 索引），供首屏零网络apply。 */
    fun cachedBoost(): Map<String, AgentCardScore> = runCatching {
        val json = JSONObject(prefs.getString(KEY_BOOST, "").orEmpty())
        val out = LinkedHashMap<String, AgentCardScore>()
        json.keys().forEach { id ->
            val row = json.optJSONObject(id) ?: return@forEach
            out[id] = AgentCardScore(
                boost = row.optDouble("score", 0.0).toFloat().coerceIn(-2f, 2f),
                reason = row.optString("reason", ""),
            )
        }
        out
    }.getOrDefault(emptyMap())

    fun saveBoost(scores: Map<String, AgentCardScore>) {
        val json = JSONObject()
        scores.forEach { (id, s) ->
            json.put(id, JSONObject().apply { put("score", s.boost.toDouble()); put("reason", s.reason) })
        }
        prefs.edit().putString(KEY_BOOST, json.toString()).apply()
    }

    /** 合并写入语义分：保留已有（含召回基础分），同 id 以新分为准。 */
    fun mergeBoost(scores: Map<String, AgentCardScore>) {
        if (scores.isEmpty()) return
        val merged = HashMap(cachedBoost())
        merged.putAll(scores)
        saveBoost(merged)
    }

    fun runStatus(): AgentRunStatus = AgentRunStatus(
        profileAt = profile().generatedAt.coerceAtLeast(prefs.getLong(KEY_PROFILE_AT, 0L)),
        scoreAt = prefs.getLong(KEY_SCORE_AT, 0L),
        scoredCount = prefs.getInt(KEY_SCORE_COUNT, 0),
        runCount = prefs.getInt(KEY_RUN_COUNT, 0),
        lastError = prefs.getString(KEY_LAST_ERROR, "").orEmpty(),
    )

    /** 记录一次后台刷新结果（成功时清空 lastError，失败时写入安全文案）。 */
    fun recordRun(profileUpdated: Boolean, scored: Int, error: String = "") {
        val now = System.currentTimeMillis()
        prefs.edit()
            .putInt(KEY_RUN_COUNT, prefs.getInt(KEY_RUN_COUNT, 0) + 1)
            .apply {
                if (profileUpdated) putLong(KEY_PROFILE_AT, now)
                if (scored > 0) {
                    putLong(KEY_SCORE_AT, now)
                    putInt(KEY_SCORE_COUNT, scored)
                }
                if (error.isBlank()) remove(KEY_LAST_ERROR) else putString(KEY_LAST_ERROR, error.take(120))
            }
            .apply()
    }

    fun clearCache() {
        prefs.edit().remove(KEY_PROFILE).remove(KEY_BOOST).remove(KEY_RECENT_RECS)
            .remove(KEY_SCORE_AT).remove(KEY_SCORE_COUNT).remove(KEY_RUN_COUNT).remove(KEY_LAST_ERROR)
            .apply()
    }

    private fun org.json.JSONArray.strings(): List<String> =
        (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }

    private companion object {
        const val PREFS_NAME = "agent_taste"
        const val KEY_ENABLED = "enabled"
        const val KEY_PRESET = "preset_id"
        const val KEY_BASE = "base_url"
        const val KEY_KEY = "api_key"
        const val KEY_MODEL = "model"
        const val KEY_VISION = "use_vision"
        const val KEY_PROFILE = "profile"
        const val KEY_BOOST = "boost"
        const val KEY_RELAY = "relay_url"
        const val KEY_PROFILE_AT = "profile_at"
        const val KEY_SCORE_AT = "score_at"
        const val KEY_SCORE_COUNT = "score_count"
        const val KEY_RUN_COUNT = "run_count"
        const val KEY_LAST_ERROR = "last_error"
        const val KEY_BINDINGS = "preset_bindings"
        const val KEY_RECENT_RECS = "recent_recs"
    }
}
