// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import kotlin.math.log10

/**
 * 刷剧推荐「重排 + 精排质量分」引擎。
 *
 * 复刻红果（字节系）推荐漏斗里本地能落地的两层：
 *  - 精排：对每部剧估一个内容质量分。红果公开的质量权重是
 *    完播 35% / 收藏 25% / 铁粉互动 20% / 评论 15% / 转发 5%；
 *    本地只拿得到「收藏数 / 点赞数 / 热度文案」，完播、评论、转发没有数据，
 *    因此把可观测信号重新归一到 收藏 40% / 点赞 35% / 播放热度 25%，
 *    是对红果质量分思路的近似，不是它真实的模型权重。
 *  - 重排：曝光去重 + 题材打散。最近已经推到用户面前的剧强降权沉底
 *    （红果的「频控 / 去重」），题材最多连排 [MAX_SAME_GENRE_RUN] 部就换。
 *
 * 为什么需要它：此前每次进刷剧都读同一份首页缓存、服务端第一页又固定返回那十几部，
 * 且「看过」只降 1.6 分不沉底，于是永远是同一批老面孔。曝光历史 [exposure]
 * 记录「上次推过谁」，本引擎据此把老面孔压到底部、让没曝光过的新剧顶上来——
 * 这是基础频控，与是否登录、是否个性化无关，必须无条件生效。
 *
 * 纯函数，无 Android 依赖，便于 JVM 单测锁定排序语义。
 */
object SwipeRecommender {

    /** 同一题材最多连排几部，超了就换题材——避免刷成「同一部剧的十种拍法」。 */
    const val MAX_SAME_GENRE_RUN = 2

    /** 一屏里至少要有几部近期没曝光过的剧；低于它入口/换一批就继续翻页凑新。 */
    const val MIN_FRESH = 4

    /** 探索位：约每 6 个位置插 1 部没看过的新鲜剧 —— 对齐红果 80% 精准 / 20% 探索。 */
    const val DEFAULT_EXPLORE_EVERY = 6

    /** 刚曝光过的剧降多少分：足够大，确保沉到队尾而不是混在前面。 */
    const val DEFAULT_EXPOSURE_PENALTY = 6f

    /** 看过但没曝光的剧降多少分（比曝光轻）。 */
    const val DEFAULT_SEEN_PENALTY = 1.6f

    /** 曝光惩罚的衰减窗口：超过这个时长的旧曝光不再算数。 */
    const val DEFAULT_EXPOSURE_TTL_MS = 24L * 60 * 60 * 1000

    /** 归一化的量级上界：1 亿，超过按 1 亿算，避免头部剧一家独大。 */
    private const val NORM_SCALE = 100_000_000L

    data class Config(
        /** 是否用本地题材画像打分；账号服务端已个性化时为 false，只保留质量分 + 曝光去重。 */
        val personalizeLocal: Boolean = true,
        val exposurePenalty: Float = DEFAULT_EXPOSURE_PENALTY,
        val seenPenalty: Float = DEFAULT_SEEN_PENALTY,
        val exposureTtlMs: Long = DEFAULT_EXPOSURE_TTL_MS,
        val maxSameGenreRun: Int = MAX_SAME_GENRE_RUN,
        /** 每隔几个位置插一个探索位；<=1 或队列太短则不做。 */
        val exploreEvery: Int = DEFAULT_EXPLORE_EVERY,
        /** Agent 语义画像给出的剧情加分量（剧 id → [-2,2]），叠加在排序分上；默认空，不改变经典排序。 */
        val semanticBoost: Map<String, Float> = emptyMap(),
        /** Agent 语义分权重：Agent 生效时调高（如 5f），使 AI 推荐优先级最高；默认 1f 不改变经典排序。 */
        val semanticWeight: Float = 1f,
        /**
         * Agent 感兴趣内容 : 默认推荐内容 的混合比例（如 3 表示每 3 部 Agent 推荐后插 1 部默认推荐）。
         * 0 表示不混排，保持纯分数排序；仅在存在正向 Agent 语义分时生效。
         */
        val agentMixRatio: Int = 0,
    )

    private val HEAT_NUM = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([万亿])?")

    /**
     * 从热度文案里估一个播放量：`1.2亿播放` → 1.2e8，`3.6万收藏` → 3.6e4。
     * 拿不到就返回 0，绝不让文案把排序带偏。
     */
    fun heatValue(text: String): Long {
        if (text.isBlank()) return 0L
        val match = HEAT_NUM.find(text) ?: return 0L
        val num = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val factor = when (match.groupValues[2]) {
            "亿" -> 1e8
            "万" -> 1e4
            else -> 1.0
        }
        val value = num * factor
        if (!value.isFinite() || value <= 0.0) return 0L
        return value.toLong()
    }

    /** 对数归一到 [0,1]：0 或负数记 0，1 亿及以上记 1。 */
    fun logNorm(value: Long): Float {
        if (value <= 0L) return 0f
        val max = log10(NORM_SCALE.toDouble() + 1.0)
        return (log10(value.toDouble() + 1.0) / max).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * 内容质量分（对齐红果质量分思路的本地近似）：
     * 收藏 40% + 点赞 35% + 播放热度 25%，各项先做对数归一。
     * 与用户口味无关，登录 / 游客都参与。
     */
    fun qualityScore(card: SwipeCard): Float =
        logNorm(card.collectCount) * 0.40f +
            logNorm(card.diggCount) * 0.35f +
            logNorm(heatValue(card.heatText)) * 0.25f

    /**
     * 距上次曝光越近，惩罚越强：刚推过 -penalty，[exposureTtlMs] 之前推过的线性衰减到 0。
     * 没曝光过记 0。
     */
    fun exposurePenalty(
        id: String,
        exposure: Map<String, Long>,
        now: Long,
        config: Config,
    ): Float {
        val lastAt = exposure[id] ?: return 0f
        if (config.exposureTtlMs <= 0L) return 0f
        val age = now - lastAt
        if (age >= config.exposureTtlMs) return 0f
        if (age <= 0L) return config.exposurePenalty
        val remain = 1f - age.toFloat() / config.exposureTtlMs
        return config.exposurePenalty * remain
    }

    /** 单卡排序分：质量分 +（可选）本地题材亲和 + Agent 语义加分 - 曝光惩罚 - 看过惩罚。 */
    fun score(
        card: SwipeCard,
        profile: SwipeTasteProfile,
        exposure: Map<String, Long>,
        now: Long,
        config: Config,
    ): Float {
        var score = qualityScore(card)
        if (config.personalizeLocal) score += SwipeTaste.affinity(card.tags, profile)
        // Agent 语义画像只在「非账号服务端个性化」时叠加；账号已由服务端按画像排过
        // Agent 生效时 semanticWeight 放大，AI 匹配分压过质量分与曝光惩罚，优先级最高
        if (config.personalizeLocal) {
            score += (config.semanticBoost[card.id] ?: 0f) * config.semanticWeight
        }
        score -= exposurePenalty(card.id, exposure, now, config)
        if (card.id in profile.seen) score -= config.seenPenalty
        return score
    }

    /** 这部剧是否仍在曝光去重窗口内（最近推过、还没过期）。 */
    fun isActivelyExposed(
        id: String,
        exposure: Map<String, Long>,
        now: Long,
        config: Config,
    ): Boolean {
        val lastAt = exposure[id] ?: return false
        if (config.exposureTtlMs <= 0L) return false
        return now - lastAt < config.exposureTtlMs
    }

    /** 这一批里还有几部「没在近期曝光过」的剧：用来判断要不要继续补新召回。 */
    fun freshCount(
        cards: List<SwipeCard>,
        exposure: Map<String, Long>,
        now: Long,
        config: Config,
    ): Int = cards.count { it.id.isNotBlank() && !isActivelyExposed(it.id, exposure, now, config) }

    /**
     * 完整重排（漏斗的重排层）：
     *  1) 硬过滤「不感兴趣」+ 去重保序；
     *  2) 按 [score] 稳定排序（分数相同保持服务端原序，不引入抖动）；
     *  3) 探索位：每隔 [Config.exploreEvery] 个位置，从低分尾部插一部没看过、近期没曝光的新鲜剧（≈红果 20% 探索）；
     *  4) 题材打散，最多连排 [Config.maxSameGenreRun] 部。
     *
     * [exposure] 的 key 是剧 id、value 是上次曝光时间戳（毫秒）；缺失即视为从未曝光。
     * 返回的条数、id 集合与输入一致（只过滤 hidden 和重复 id），不会凭空增减剧。
     */
    fun rank(
        cards: List<SwipeCard>,
        profile: SwipeTasteProfile,
        exposure: Map<String, Long> = emptyMap(),
        now: Long = System.currentTimeMillis(),
        config: Config = Config(),
    ): List<SwipeCard> {
        val pool = if (profile.hidden.isEmpty()) {
            cards
        } else {
            cards.filter { it.id !in profile.hidden }
        }.distinctBy { it.id }.filter { it.id.isNotBlank() }
        if (pool.size <= 1) return pool
        if (config.agentMixRatio > 0 && config.semanticBoost.any { it.value > 0f }) {
            return rankWithAgentMix(pool, profile, exposure, now, config)
        }
        val sorted = pool.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<SwipeCard>> { score(it.value, profile, exposure, now, config) }
                    .thenBy { it.index },
            )
            .map { it.value }
        val explored = insertExploration(sorted, profile, exposure, now, config)
        return SwipeTaste.diversify(explored, config.maxSameGenreRun)
    }

    /**
     * Agent 生效时的混排：Agent 感兴趣内容（正向语义分）与默认推荐内容按 [Config.agentMixRatio] 比例交替，
     * 默认推荐仍走经典质量分 + 曝光去重 + 探索位 + 题材打散，保证「3:1」既满足偏好多看，也不丢默认推荐。
     */
    private fun rankWithAgentMix(
        pool: List<SwipeCard>,
        profile: SwipeTasteProfile,
        exposure: Map<String, Long>,
        now: Long,
        config: Config,
    ): List<SwipeCard> {
        val order = pool.withIndex().associate { it.value.id to it.index }
        val agentPool = pool
            .filter { (config.semanticBoost[it.id] ?: 0f) > 0f }
            .sortedWith(
                compareByDescending<SwipeCard> { config.semanticBoost[it.id] ?: 0f }
                    .thenBy { order[it.id] ?: Int.MAX_VALUE },
            )
        val defaultPool = pool.filter { (config.semanticBoost[it.id] ?: 0f) <= 0f }
        val defaultConfig = config.copy(semanticBoost = emptyMap())
        val defaultSorted = defaultPool.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<SwipeCard>> {
                    score(it.value, profile, exposure, now, defaultConfig)
                }.thenBy { it.index },
            )
            .map { it.value }
        val explored = insertExploration(defaultSorted, profile, exposure, now, defaultConfig)
        val agentQueue = SwipeTaste.diversify(agentPool, config.maxSameGenreRun)
        val defaultQueue = SwipeTaste.diversify(explored, config.maxSameGenreRun)
        return interleaveAgentAndDefault(agentQueue, defaultQueue, config.agentMixRatio)
    }

    /** 按 [ratio] 部 Agent 推荐 + 1 部默认推荐的节奏交错两个队列，任一队列耗尽后按剩余顺序补齐。 */
    fun interleaveAgentAndDefault(
        agent: List<SwipeCard>,
        default: List<SwipeCard>,
        ratio: Int,
    ): List<SwipeCard> {
        val step = ratio.coerceAtLeast(1)
        val out = ArrayList<SwipeCard>(agent.size + default.size)
        var ai = 0
        var di = 0
        while (ai < agent.size || di < default.size) {
            repeat(step) {
                if (ai < agent.size) out += agent[ai++]
            }
            if (di < default.size) out += default[di++]
        }
        return out
    }

    /**
     * 探索位：把尾部「没看过、近期没曝光」的新鲜剧按每 [Config.exploreEvery] 个位置插一部的节奏提前，
     * 避免口味越刷越窄（红果 80% 精准 / 20% 探索的本地简化）。
     * 队列太短或没有新鲜剧可插时原样返回，不改变条数。
     */
    fun insertExploration(
        sorted: List<SwipeCard>,
        profile: SwipeTasteProfile,
        exposure: Map<String, Long>,
        now: Long,
        config: Config,
    ): List<SwipeCard> {
        val every = config.exploreEvery
        if (every < 2 || sorted.size < every * 2) return sorted
        val tailStart = sorted.size - sorted.size / every
        val explorePool = sorted.drop(tailStart).filter {
            it.id !in profile.seen && !isActivelyExposed(it.id, exposure, now, config)
        }
        if (explorePool.isEmpty()) return sorted
        val headCount = sorted.size - explorePool.size
        val head = sorted.take(headCount)
        val out = ArrayList<SwipeCard>(sorted.size)
        var poolIndex = 0
        head.forEachIndexed { index, card ->
            out += card
            if ((index + 1) % every == 0 && poolIndex < explorePool.size) {
                out += explorePool[poolIndex++]
            }
        }
        out += explorePool.drop(poolIndex)
        return out
    }
}
