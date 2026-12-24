// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import com.duanjuwu.watch.data.SwipeCard
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 只此类消息允许上屏，防止接口回显的请求体 / system prompt / Key 泄漏。 */
class AgentTasteException(message: String) : Exception(message)

/**
 * Agent 语义画像的 HTTP 客户端：OpenAI 兼容 /chat/completions。
 * 全部为同步阻塞方法，调用方必须在 Dispatchers.IO 中执行。
 * 任何失败抛 [AgentTasteException]（安全文案）或返回空值，由编排层降级。
 */
class AgentTasteClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build(),
) {
    /** 最近一次 AI 请求失败的安全文案（供设置页展示「为什么没生效」，成功时清空）。 */
    @Volatile
    var lastError: String = ""
        private set

    private fun fail(message: String): Nothing {
        lastError = message
        throw AgentTasteException(message)
    }

    /**
     * 生成语义偏好画像；失败返回 null（调用方用旧画像或退回经典本地）。
     * [revisionUserText] 非空时表示用户已审核/修改过上一版画像文本，新分析必须以其为基础，
     * 保留用户增删改（尤其是删除的条目不能复活）。
     */
    fun refreshProfile(
        digest: BehaviorDigest,
        settings: AgentTasteSettings,
        revisionUserText: String = "",
    ): AgentTasteProfile? {
        if (digest.isEmpty) return null
        val baseMessage = AgentTaste.profileUserMessage(digest)
        val userMessage = if (revisionUserText.isBlank()) baseMessage else buildString {
            append(baseMessage)
            append("\n\n用户已人工审核修改的画像文本（必须作为基础：保留用户新增和改写的条目；用户删掉的条目绝不能再加入，即使行为样本支持也不行）：\n")
            append(revisionUserText.trim().take(1500))
        }
        val body = chatBody(
            settings = settings,
            system = AgentTaste.profilePrompt(),
            user = userMessage,
            maxTokens = 900,
            jsonMode = true,
        )
        val raw = runCatching { postChat(body, settings) }.getOrNull() ?: return null
        val profile = AgentTaste.parseProfileJson(raw)
        if (profile == null) lastError = "AI 返回内容无法解析成画像，已退回经典本地推荐"
        else lastError = ""
        return profile
    }

    /** 依据用户审核/修改后的画像文本，让 Agent 深度分析成结构化画像；失败返回 null（本地降级）。 */
    fun confirmProfile(
        draftText: String,
        settings: AgentTasteSettings,
    ): AgentTasteProfile? {
        if (draftText.isBlank()) return null
        val body = chatBody(
            settings = settings,
            system = AgentTaste.confirmProfilePrompt(),
            user = "用户审核后的画像文本：\n$draftText",
            maxTokens = 700,
            jsonMode = true,
        )
        val raw = runCatching { postChat(body, settings) }.getOrNull() ?: return null
        val profile = AgentTaste.parseProfileJson(raw)
        if (profile == null) {
            lastError = "AI 未能解析审核文本，已按文本本地生效"
            return null
        }
        lastError = ""
        return profile.copy(confirmed = true, draftText = draftText.trim())
    }

    /** 给候选剧打语义分；失败返回空 Map（调用方退回经典本地）。 */
    fun scoreCards(
        profile: AgentTasteProfile,
        cards: List<SwipeCard>,
        settings: AgentTasteSettings,
    ): Map<String, AgentCardScore> {
        if (cards.isEmpty() || profile.isEmpty) return emptyMap()
        val body = chatBody(
            settings = settings,
            system = AgentTaste.scorePrompt(),
            user = AgentTaste.scoreUserMessage(profile, cards),
            maxTokens = 1200,
            jsonMode = true,
        )
        val raw = runCatching { postChat(body, settings) }.getOrNull() ?: return emptyMap()
        val scores = AgentTaste.parseScoreJson(raw, cards)
        if (scores.isEmpty()) lastError = "AI 返回内容无法解析成打分，已退回经典本地推荐"
        else lastError = ""
        return scores
    }

    /**
     * 测试连接：优先 GET /models；对免费模型不在 /models 列表的平台（如智谱）
     * 或返回 404 时，改用一次最小 chat 请求，避免误报「接口地址有误」。
     * 返回「结论文案」给设置页展示，不回显任何响应原文。
     */
    fun testConnection(settings: AgentTasteSettings): String {
        if (settings.isBuiltInChannel) {
            val url = settings.effectiveEndpoint
            if (url.toHttpUrlOrNull() == null) {
                return "✗ 请先填写中转服务地址（部署脚本生成的 /chat/completions 地址）"
            }
            val body = chatBody(settings, "只回复 OK", "OK", maxTokens = 16, jsonMode = false)
            val req = requestBuilder(url, "", body, settings.isBuiltInChannel).build()
            return try {
                http.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        200 -> {
                            val text = resp.body?.string().orEmpty()
                            if (text.isBlank()) "✓ 内置通道连通，但返回为空，请检查中转服务"
                            else "✓ 内置通道连接成功，开箱即用，可以回去用 Agent 推荐了"
                        }
                        400 -> "✗ 中转服务参数有误(400)，请核对部署脚本"
                        401, 403 -> "✗ 中转服务拒绝访问(${resp.code})，请检查服务端密钥配置"
                        404 -> "✗ 找不到中转地址(404)，请填完整的 /chat/completions 地址"
                        429 -> "✗ 调用太频繁(429)，请稍后再试"
                        in 500..599 -> "✗ 中转服务或 AI 暂不可用(${resp.code})"
                        else -> "✗ 接口返回异常(HTTP ${resp.code})"
                    }
                }
            } catch (e: IOException) {
                "✗ 网络连接失败：检查设备是否联网，或中转地址是否可达"
            }
        }
        if (settings.apiKey.isBlank()) return "✗ 请先粘贴 API Key"
        val base = normalizeBaseUrl(settings.baseUrl)
        val url = chatUrl(base)
        if (url.toHttpUrlOrNull() == null) return "✗ 接口地址格式不对，点上方免费预设一键填入"

        val preset = AgentTastePresets.byId(settings.presetId)
        val skipModels = preset?.modelsHidden == true
        if (!skipModels) {
            val modelsResult = tryGet(chatUrl(base, isModels = true), settings.apiKey)
            when (modelsResult) {
                200 -> return "✓ 连接成功：Key 有效，可以回去用 Agent 推荐了"
                401, 403 -> return "✗ Key 无效或已过期(${modelsResult})，请到平台重新复制"
                402 -> return "✗ 账户余额不足(402)，请充值或换免费预设"
                429 -> return "✗ 调用太频繁(429)，请稍后再试"
                in 500..599 -> return "✗ AI 服务暂不可用(${modelsResult})"
                // 404 常见于 /models 不存在但 /chat/completions 可用，继续做最小 chat 探测
                else -> Unit
            }
        }
        // 最小 chat 探测：免费模型通常不在 /models 列表里，只有真发一次才知道能不能用
        val body = chatBody(settings, "只回复 OK", "OK", maxTokens = 16, jsonMode = false)
        val req = requestBuilder(url, settings.apiKey, body).build()
        return try {
            http.newCall(req).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val text = resp.body?.string().orEmpty()
                        if (text.isBlank()) "✓ 接口连通，但返回为空，请检查模型名"
                        else "✓ 连接成功：Key 与模型可用，可以回去用 Agent 推荐了"
                    }
                    400 -> "✗ 模型名或参数有误(400)：请点选上方免费预设"
                    401, 403 -> "✗ Key 无效或已过期(${resp.code})"
                    402 -> "✗ 账户余额不足(402)"
                    404 -> "✗ 接口地址或模型名有误(404)，点上方免费预设一键填入"
                    429 -> "✗ 调用太频繁(429)，请稍后再试"
                    in 500..599 -> "✗ AI 服务暂不可用(${resp.code})"
                    else -> "✗ 接口返回异常(HTTP ${resp.code})"
                }
            }
        } catch (e: IOException) {
            "✗ 网络连接失败：检查手表是否联网，或地址是否可达"
        }
    }

    private fun tryGet(url: String, apiKey: String): Int = try {
        val req = requestBuilder(url, apiKey, null).get().build()
        http.newCall(req).execute().use { it.code }
    } catch (e: IOException) {
        -1
    }

    private fun postChat(body: String, settings: AgentTasteSettings): String {
        val url = settings.effectiveEndpoint
        if (url.toHttpUrlOrNull() == null) fail("接口地址格式不对，点免费预设一键填入")
        val builtIn = settings.isBuiltInChannel
        val apiKey = settings.apiKey.trim()
        if (!builtIn && apiKey.isEmpty()) fail("API Key 为空")
        val req = requestBuilder(url, apiKey, body, builtIn).build()
        val text = try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) fail(httpHint(resp.code))
                resp.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            fail("网络连接失败，已退回经典本地推荐")
        }
        if (text.isBlank()) fail("AI 返回空内容，已退回经典本地推荐")
        return runCatching {
            JSONObject(text).optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content", "").orEmpty()
        }.getOrElse { fail("AI 返回格式异常，已退回经典本地推荐") }
    }

    /**
     * 内置通道不向请求里放任何 Authorization / Key，由中转服务自己注入；
     * 也支持中转服务用查询参数 token 做访问控制（App 只透传地址，不解析）。
     */
    private fun requestBuilder(
        url: String,
        apiKey: String,
        body: String?,
        builtInChannel: Boolean = false,
    ): Request.Builder {
        val b = Request.Builder().url(url)
        if (!builtInChannel) b.header("Authorization", "Bearer $apiKey")
        if (body == null) return b.get()
        return b.post(body.toRequestBody(JSON_MEDIA_TYPE))
    }

    private fun httpHint(code: Int): String = when (code) {
        400 -> "模型名或参数有误(400)，点免费预设一键填入"
        401, 403 -> "API Key 无效或已过期($code)"
        402 -> "账户余额不足(402)，请充值或换免费预设"
        404 -> "接口地址或模型名有误(404)"
        429 -> "调用太频繁(429)，稍后再试"
        in 500..599 -> "AI 服务暂不可用($code)"
        else -> "AI 接口返回错误(HTTP $code)"
    }

    private fun chatBody(
        settings: AgentTasteSettings,
        system: String,
        user: String,
        maxTokens: Int,
        jsonMode: Boolean,
    ): String = JSONObject().apply {
        put("model", settings.model)
        put("messages", JSONArray().apply {
            put(JSONObject().apply { put("role", "system"); put("content", system) })
            put(JSONObject().apply { put("role", "user"); put("content", user) })
        })
        // 部分厂商默认开启深度思考，会耗尽 max_tokens 导致正文为空
        if (AgentTastePresets.needsThinkingOff(settings.model)) {
            put("thinking", JSONObject().apply { put("type", "disabled") })
        }
        put("max_tokens", maxTokens)
        if (jsonMode) put("response_format", JSONObject().apply { put("type", "json_object") })
    }.toString()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** 规范化地址：补 https://、去空白/全角/引号、折叠重复的 /chat/completions。 */
        fun normalizeBaseUrl(raw: String): String {
            var s = raw.trim().replace('\uFF08', '(').replace('\uFF09', ')')
                .trim('"', '\'', ' ', '\n', '\r', '\t')
            if (s.isEmpty()) return ""
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "https://$s"
            s = s.trimEnd('/')
            s = s.replace(Regex("/chat/completions$", RegexOption.IGNORE_CASE), "")
            return s
        }

        /** 规范化完整端点（内置通道中转地址）：补 https://、去空白/引号，保留 /chat/completions 与查询参数。 */
        fun normalizeEndpointUrl(raw: String): String {
            var s = raw.trim().replace('\uFF08', '(').replace('\uFF09', ')')
                .trim('"', '\'', ' ', '\n', '\r', '\t')
            if (s.isEmpty()) return ""
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "https://$s"
            return s.trimEnd('/')
        }

        fun chatUrl(baseUrl: String, isModels: Boolean = false): String {
            val base = normalizeBaseUrl(baseUrl).trimEnd('/')
            return if (base.endsWith("/v1", true) ||
                base.endsWith("/api/paas/v4", true)
            ) {
                if (isModels) "$base/models" else "$base/chat/completions"
            } else {
                if (isModels) "$base/v1/models" else "$base/chat/completions"
            }
        }
    }
}
