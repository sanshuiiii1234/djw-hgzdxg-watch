// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import com.duanjuwu.watch.data.SwipeCard
import com.duanjuwu.watch.data.SwipeTaste
import com.duanjuwu.watch.data.SwipeTasteProfile
import com.duanjuwu.watch.data.SwipeTags
import com.duanjuwu.watch.data.db.WatchHistoryEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Agent 个性化推荐的纯数据模型与纯函数层（无 Android 依赖，便于 JVM 单测）。
 *
 * 设计原则：
 * - 只做「语义画像 + 剧情打分」，不替代 [SwipeRecommender] 的质量分、曝光去重、
 *   探索位和题材打散；Agent 的输出只是一个可叠加、可降级的加分量。
 * - 喂给 LLM 的是本机行为摘要（剧名/题材/行为强度），不含账号信息或请求原文。
 * - 任何解析失败都返回空值，由上层自动退回「经典本地」排序。
 */

/** 一部剧的行为样本，作为语义画像的输入。 */
data class BehaviorSample(
    val title: String,
    val tags: List<String>,
    /** 行为强度：正数=喜欢（收藏/点赞/高完播），负数=排斥（不感兴趣/快速弃剧）。 */
    val strength: Float,
    val action: String,
)

/** 汇总后的行为摘要；fingerprint 用于判断行为是否变化，决定是否重算画像。 */
data class BehaviorDigest(
    val positives: List<BehaviorSample> = emptyList(),
    val negatives: List<BehaviorSample> = emptyList(),
    val fingerprint: String = "",
) {
    val isEmpty: Boolean get() = positives.isEmpty() && negatives.isEmpty()
}

/** Agent 生成的语义偏好画像（题材标签之外的「设定 / 人物关系 / 剧情套路 / 雷区」）。 */
data class AgentTasteProfile(
    val likes: List<String> = emptyList(),
    val dislikes: List<String> = emptyList(),
    val summary: String = "",
    /** 生成这份画像时的行为指纹；与当前指纹不一致说明该重算了。 */
    val fingerprint: String = "",
    val generatedAt: Long = 0L,
    /** 是否已经过用户审核提交；未确认的画像只是草稿，不自动用于推荐。 */
    val confirmed: Boolean = false,
    /** 用户审核/修改后的画像文本（Agent 依据这段文本做分析推荐）。 */
    val draftText: String = "",
    /** 上一次 AI 原始生成的草稿文本（不含用户增删改），用于下次生成时识别并保留用户修改。 */
    val aiDraftText: String = "",
    /** 用户亲自输入的偏好原文（推荐只依据这份偏好，不再依赖观看行为数据）。 */
    val preferenceText: String = "",
    /** 深度分析得出的推荐决策规则（可选）。 */
    val rules: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = likes.isEmpty() && dislikes.isEmpty() && summary.isBlank()
}

/** Agent 对单部候选剧的语义打分：boost 叠加进排序分，reason 用于「为什么推给你」。 */
data class AgentCardScore(
    val boost: Float = 0f,
    val reason: String = "",
)

/** 一条可被用户核验的 Agent 推荐记录（设置页展示最近 10 部）。 */
data class AgentRecommendItem(
    val id: String = "",
    val title: String = "",
    val boost: Float = 0f,
    val reason: String = "",
    val at: Long = 0L,
)

object AgentTaste {

    /** 观看时长信号：完播率 = 已看位置 / 总时长，夹到 [0,1]。 */
    fun completionRatio(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L || positionMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * 从观看时长推一个口味权重：
     * - 看完 ≥85%：强正反馈（相当看完一集）；
     * - 看了一半以上 40%~85%：弱正反馈；
     * - <40% 划走：不扣分（快速划走是常态，见 SwipeTaste 的说明）。
     */
    fun watchWeight(positionMs: Long, durationMs: Long): Float = when {
        completionRatio(positionMs, durationMs) >= 0.85f -> SwipeTaste.WEIGHT_FINISH
        completionRatio(positionMs, durationMs) >= 0.40f -> SwipeTaste.WEIGHT_FINISH * 0.5f
        else -> 0f
    }

    /**
     * 汇总本机行为成摘要。输入全部来自本机已有数据：
     * - 观看历史（positionMs/durationMs → 完播率）
     * - 口味档案（收藏 / 点赞 / 不感兴趣）
     * - 剧 → 题材小抄
     *
     * 只保留有明确信号的样本，最多 [limit] 条，避免 prompt 过长。
     */
    fun buildDigest(
        history: List<WatchHistoryEntity>,
        profile: SwipeTasteProfile,
        tagsById: Map<String, List<String>>,
        titlesById: Map<String, String> = emptyMap(),
        limit: Int = 30,
    ): BehaviorDigest {
        data class Raw(val id: String, val title: String, val tags: List<String>,
            val strength: Float, val action: String, val ratio: Float)

        val allTitles = titlesById + history.associate { it.seriesId to it.seriesTitle }
        val picked = LinkedHashMap<String, Raw>()
        fun put(
            id: String,
            title: String,
            tags: List<String>,
            strength: Float,
            action: String,
            ratio: Float = 0f,
        ) {
            if (id.isBlank() || strength == 0f) return
            val prev = picked[id]
            // 同一部剧多个信号取绝对值更大的那个，避免收藏+完播重复灌水
            if (prev == null || kotlin.math.abs(strength) > kotlin.math.abs(prev.strength)) {
                picked[id] = Raw(id, title, tags, strength, action, ratio)
            }
        }

        // 明确指令优先：不感兴趣 = 最强负样本
        profile.hidden.forEach { id ->
            put(id, allTitles[id].orEmpty(), tagsById[id].orEmpty(), -3f, "不感兴趣")
        }
        // 收藏 / 点赞 = 明确正样本
        profile.liked.forEach { id ->
            put(id, allTitles[id].orEmpty(), tagsById[id].orEmpty(), 2.5f, "收藏")
        }
        profile.digged.forEach { id ->
            put(id, allTitles[id].orEmpty(), tagsById[id].orEmpty(), 1.8f, "点赞")
        }
        // 观看时长：高完播记正，明显弃剧（看了 10%~35% 又没收藏）记弱负
        history.forEach { h ->
            val ratio = completionRatio(h.positionMs, h.durationMs)
            val strength = when {
                ratio >= 0.85f -> 1.5f
                ratio in 0.10f..0.35f && h.seriesId !in profile.liked &&
                    h.seriesId !in profile.digged && h.seriesId !in profile.hidden -> -0.6f
                else -> 0f
            }
            if (strength != 0f) {
                val pct = (ratio * 100).toInt()
                put(h.seriesId, h.seriesTitle, tagsById[h.seriesId].orEmpty(), strength,
                    if (strength > 0) "看完${pct}%" else "看到${pct}%弃剧", ratio)
            }
        }

        val sorted = picked.values.sortedByDescending { kotlin.math.abs(it.strength) }.take(limit)
        // 观看样本的 action 已带完播百分比，帮 LLM 区分「看完整集」和「看一半划走」
        fun label(r: Raw): String = r.action
        val positives = sorted.filter { it.strength > 0 }.map {
            BehaviorSample(it.title, SwipeTags.genres(it.tags), it.strength, label(it))
        }
        val negatives = sorted.filter { it.strength < 0 }.map {
            BehaviorSample(it.title, SwipeTags.genres(it.tags), it.strength, label(it))
        }
        val fingerprint = buildString {
            append("p=").append(positives.joinToString(",") { "${it.title}:${it.action}" })
            append("|n=").append(negatives.joinToString(",") { "${it.title}:${it.action}" })
        }
        return BehaviorDigest(positives, negatives, fingerprint)
    }

    /** 让 LLM 从行为摘要里深度分析真实偏好的 system prompt。 */
    fun profilePrompt(): String = """
你是资深短剧推荐算法专家兼「口味分析师」。用户在本机的观看时长、收藏、点赞、不感兴趣记录如下，请深度分析他真正喜欢什么、为什么喜欢、以及绝对避开什么。
分析方法（务必逐条落实）：
1. 从剧名与标签反推更细的「设定/人物关系/剧情套路/爽点/节奏/时代背景」，不要停留在粗题材（如别只写"都市"，要写"现代都市+女主复仇爽感"）；
2. 区分信号强度：收藏/点赞/看完≥85% 是强正，"看到20%弃剧"是弱负，"不感兴趣"是明确雷区，综合判断权重，别被单条样本带偏；
3. 归纳可执行的推荐规则（rules）：哪些元素命中就该优先推、哪些元素出现就该降权；
4. 只依据给出的样本推理，禁止编造样本里没出现的剧名、设定或爽点；样本少时如实保守，宁缺毋滥；
5. 若输入附有「用户已人工审核修改的画像文本」，必须以它为最高优先级基础：完整保留用户新增、改写的内容，用户删掉的条目绝不能再出现（即使行为样本支持也不行），只可补充新的行为发现。
严格只输出一个 JSON 对象，不要任何额外文字：
{"likes":["偏爱女主复仇+爽感","喜欢现代都市逆袭"],"dislikes":["避开虐恋/悲剧结局"],"rules":["命中女主复仇+高爽感优先","出现虐男主/悲剧结局降权"],"summary":"一句话概括核心口味与雷区"}
""".trimIndent()

    /** 让 LLM 把用户审核/修改后的画像文本重新分析成结构化画像的 system prompt。 */
    fun confirmProfilePrompt(): String = """
你是资深短剧推荐分析师。用户亲自写下了自己的观剧偏好，请深度分析这段文本，提炼结构化画像并给出可执行的推荐规则。
深度分析要求：
1. 不仅照抄字面题材，还要推断背后的剧情爽点、人物关系、节奏偏好、时代背景（如「女主复仇+打脸」可细化出「重生复仇、扮猪吃老虎、当众打脸、强节奏爽剧」）；
2. 区分「明确想看」（写进 likes）与「明确不看/雷区」（写进 dislikes，绝不能写进 likes）；
3. 把偏好转成可执行的推荐规则 rules（命中什么优先推、出现什么必须降权）；
4. 严格以用户文本为依据，不得编造用户没提到的偏好，也不得删改用户写明的喜恶。
只输出 JSON：
{"likes":[...],"dislikes":[...],"rules":[...],"summary":"一句话概括用户偏好"}
""".trimIndent()

    /** 让 LLM 对照用户确认的画像给候选剧打剧情匹配分的 system prompt。 */
    fun scorePrompt(): String = """
你是短剧推荐系统的「剧情匹配员」，负责把最契合用户口味的剧排到最前。用户的口味画像已经过本人审核确认，是你唯一的判断依据。
逐部对照画像的 likes / dislikes / rules，结合候选剧的标题、简介、标签判断剧情契合度。
只输出 JSON：{"matches":[{"i":0,"score":2.0,"reason":"女主复仇+都市，正合口味"}]}
- score 范围 -2.0 ~ +2.0，要拉开差距、敢于给高分和负分，不要都挤在 0 附近：
  +2 核心爽点全中 / +1.5 命中主要设定 / +1 有相似元素 / 0 一般或信息不足 / -1 触碰轻度雷区 / -2 明确踩雷区；
- 凡候选的标题/标签/简介出现画像中的雷区元素，即使同时命中部分偏爱，也必须给负分（-1.5 ~ -2），绝不给 0 或正值；
- 命中多条 likes/rules 的候选要敢于给 +2，体现 Agent 推荐优先级最高；
- reason 一句不超过 20 字，指出具体命中或踩雷的剧情点（如"重生复仇+爽感正中偏爱"）；score=0 时可留空；
- 只依据候选的标题/简介/标签判断，绝不编造剧情；必须给每个下标都打分。
""".trimIndent()

    /** 组装画像请求的用户消息。 */
    fun profileUserMessage(digest: BehaviorDigest): String = buildString {
        append("喜欢的样本（按行为强度排列）：\n")
        digest.positives.take(20).forEach { s ->
            append("- [${s.action}] 《${s.title.ifBlank { "未知剧名" }}》 标签：${s.tags.joinToString("、")}\n")
        }
        if (digest.negatives.isNotEmpty()) {
            append("\n排斥的样本：\n")
            digest.negatives.take(12).forEach { s ->
                append("- [${s.action}] 《${s.title.ifBlank { "未知剧名" }}》 标签：${s.tags.joinToString("、")}\n")
            }
        }
    }.trim()

    /** 把画像渲染成一段用户可读、可直接编辑的审核文本。 */
    fun profileToDraftText(profile: AgentTasteProfile): String = buildString {
        if (profile.summary.isNotBlank()) append("口味总结：${profile.summary}\n")
        if (profile.likes.isNotEmpty()) {
            append("偏爱：\n")
            profile.likes.forEach { append("- $it\n") }
        }
        if (profile.dislikes.isNotEmpty()) {
            append("雷区：\n")
            profile.dislikes.forEach { append("- $it\n") }
        }
        if (profile.rules.isNotEmpty()) {
            append("推荐规则：\n")
            profile.rules.forEach { append("- $it\n") }
        }
        append("（可直接增删修改以上内容，提交后 Agent 将严格依据这份文本分析并推荐）")
    }.trim()

    /**
     * 无网络时从用户审核文本里本地提取结构化画像（AI 不可用时的安全降级）。
     * 按「口味总结 / 偏爱 / 雷区 / 推荐规则」分段，拎出每行条目。
     */
    fun parseDraftLocally(text: String): AgentTasteProfile {
        var section = ""
        val likes = mutableListOf<String>()
        val dislikes = mutableListOf<String>()
        val rules = mutableListOf<String>()
        var summary = ""
        text.lines().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() || line.startsWith("（") -> Unit
                line.startsWith("口味总结") || line.startsWith("一句话") ->
                    summary = line.substringAfter("：").substringAfter(":").trim().take(120)
                line.startsWith("偏爱") || line.startsWith("喜欢") -> section = "like"
                line.startsWith("雷区") || line.startsWith("避开") || line.startsWith("排斥") -> section = "dislike"
                line.startsWith("推荐规则") || line.startsWith("规则") -> section = "rule"
                line.startsWith("-") || line.startsWith("·") || line.startsWith("*") -> {
                    val item = line.drop(1).trim().take(60)
                    if (item.isBlank()) return@forEach
                    when (section) {
                        "like" -> likes += item
                        "dislike" -> dislikes += item
                        "rule" -> rules += item
                        else -> likes += item
                    }
                }
                else -> if (summary.isBlank()) summary = line.take(120)
            }
        }
        return AgentTasteProfile(
            likes = likes.take(8), dislikes = dislikes.take(8),
            rules = rules.take(6), summary = summary, confirmed = true, draftText = text.trim(),
        )
    }

    /** 审核文本里以「- / · / *」开头的条目行（去掉前缀），用于对比用户增删了哪些条目。 */
    fun draftItemsWithSection(text: String): List<Pair<String, String>> {
        var section = "like"
        val out = mutableListOf<Pair<String, String>>()
        text.lines().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() || line.startsWith("（") -> Unit
                line.startsWith("口味总结") || line.startsWith("一句话") -> Unit
                line.startsWith("偏爱") || line.startsWith("喜欢") -> section = "like"
                line.startsWith("雷区") || line.startsWith("避开") || line.startsWith("排斥") -> section = "dislike"
                line.startsWith("推荐规则") || line.startsWith("规则") -> section = "rule"
                line.startsWith("-") || line.startsWith("·") || line.startsWith("*") -> {
                    val item = line.drop(1).trim()
                    if (item.isNotBlank()) out += item to section
                }
                else -> Unit
            }
        }
        return out
    }

    private fun normalizeDraftItem(value: String): String =
        value.trim().lowercase().filter { it.isLetterOrDigit() }

    /** 两条画像条目是否指同一件事（完全相同，或一条包含另一条的核心描述）。 */
    private fun sameDraftItem(a: String, b: String): Boolean {
        val x = normalizeDraftItem(a)
        val y = normalizeDraftItem(b)
        if (x.isBlank() || y.isBlank()) return false
        if (x == y) return true
        if (y.length >= 2 && x.contains(y)) return true
        return x.length >= 2 && y.contains(x)
    }

    /**
     * 把用户对上一版画像文本的增删改合并进新生成的画像：
     * - 用户删掉的条目不会因为重新生成而复活；
     * - 用户新增/改写的条目按原分段保留；
     * - 用户改过的总结以用户文本为准，未改动时采用新分析结果。
     * [baselineText] 是上一版 AI 原始草稿，[userText] 是用户当前（审核/修改后）的文本。
     */
    fun mergeUserEdits(
        fresh: AgentTasteProfile,
        baselineText: String,
        userText: String,
    ): AgentTasteProfile {
        val user = userText.trim()
        if (user.isBlank()) return fresh
        val base = baselineText.trim()
        val userParsed = parseDraftLocally(user)
        val baseParsed = if (base.isNotBlank()) parseDraftLocally(base) else AgentTasteProfile()
        val userItems = draftItemsWithSection(user)
        val baseItems = if (base.isNotBlank()) draftItemsWithSection(base) else emptyList()

        val summary = when {
            userParsed.summary != baseParsed.summary -> userParsed.summary
            baseParsed.summary.isNotBlank() && userParsed.summary.isBlank() -> ""
            else -> fresh.summary.ifBlank { userParsed.summary }
        }
        val deleted = baseItems
            .filter { (item, _) -> userItems.none { (u, _) -> sameDraftItem(item, u) } }
            .map { it.first }
        fun kept(list: List<String>): MutableList<String> =
            list.filter { item -> deleted.none { d -> sameDraftItem(item, d) } }.toMutableList()
        val likes = kept(fresh.likes)
        val dislikes = kept(fresh.dislikes)
        val rules = kept(fresh.rules)
        fun appendIfMissing(list: MutableList<String>, item: String, cap: Int) {
            if (item.isBlank() || list.any { sameDraftItem(it, item) }) return
            list.add(item)
            while (list.size > cap) list.removeAt(list.size - 1)
        }
        userItems.forEach { (item, section) ->
            when (section) {
                "dislike" -> appendIfMissing(dislikes, item, 10)
                "rule" -> appendIfMissing(rules, item, 8)
                else -> appendIfMissing(likes, item, 10)
            }
        }
        return fresh.copy(
            likes = likes,
            dislikes = dislikes,
            rules = rules,
            summary = summary,
        )
    }

    /** 组装打分请求的用户消息：把已确认画像的每条偏好与规则都喂给模型。 */
    fun scoreUserMessage(profile: AgentTasteProfile, cards: List<SwipeCard>): String {
        val list = JSONArray()
        cards.forEachIndexed { i, c ->
            list.put(JSONObject().apply {
                put("i", i)
                put("title", c.title.take(50))
                put("tags", c.tags.take(8).joinToString("、").take(50))
                put("intro", c.description.replace("\n", " ").take(140))
            })
        }
        return buildString {
            append("用户已审核确认的口味画像（最高优先级）：${profile.summary}\n")
            if (profile.likes.isNotEmpty()) append("偏爱：${profile.likes.joinToString("；")}\n")
            if (profile.dislikes.isNotEmpty()) append("雷区：${profile.dislikes.joinToString("；")}\n")
            if (profile.rules.isNotEmpty()) append("推荐规则：${profile.rules.joinToString("；")}\n")
            if (profile.draftText.isNotBlank()) {
                append("用户原话（与上方冲突时以原话为准）：\n${profile.draftText.take(600)}\n")
            }
            append("\n候选剧：\n").append(list.toString())
        }.trim()
    }

    /** 宽松解析画像 JSON；失败返回 null（上层降级）。 */
    fun parseProfileJson(raw: String): AgentTasteProfile? {
        val text = extractJsonObject(raw) ?: return null
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        fun arr(key: String): List<String> = json.optJSONArray(key)?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optString(i).trim().takeIf { it.isNotBlank() } }
        }.orEmpty().take(8)
        val likes = arr("likes")
        val dislikes = arr("dislikes")
        val rules = arr("rules")
        val summary = json.optString("summary", "").trim().take(120)
        if (likes.isEmpty() && dislikes.isEmpty() && summary.isBlank()) return null
        return AgentTasteProfile(likes = likes, dislikes = dislikes, rules = rules, summary = summary)
    }

    /**
     * 宽松解析打分 JSON；把 boost 限幅到 [-2,2]，并只接受本次候选的下标。
     * 返回空 Map 表示解析失败（上层降级，不影响原排序）。
     */
    fun parseScoreJson(raw: String, cards: List<SwipeCard>): Map<String, AgentCardScore> {
        val text = extractJsonObject(raw) ?: return emptyMap()
        val matches = runCatching { JSONObject(text).optJSONArray("matches") }.getOrNull()
            ?: return emptyMap()
        val out = LinkedHashMap<String, AgentCardScore>()
        for (m in matches.objects()) {
            val i = m.optInt("i", -1)
            val card = cards.getOrNull(i) ?: continue
            val score = m.optDouble("score", 0.0).toFloat().coerceIn(-2f, 2f)
            val reason = m.optString("reason", "").trim().take(24)
            out[card.id] = AgentCardScore(score, if (score == 0f) "" else reason)
        }
        return out
    }

    /** 从可能带代码围栏/前后废话的文本里截出第一个完整 JSON 对象。 */
    private fun extractJsonObject(raw: String): String? {
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        return raw.substring(s, e + 1)
    }
}

/** 供纯函数层使用的 JSONArray 遍历扩展（与搜索模块的一致）。 */
private fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }
