// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.watch.data

/**
 * 本地口味档案：题材权重 + 已看过的剧 + 收藏过的剧。
 *
 * 不依赖账号，全部存在本机；冷启动为空时排序保持原样，
 * 刷得越多，「看全剧 / 追剧 / 看完一集」越会把同类题材往上顶。
 */
data class SwipeTasteProfile(
    val tagScores: Map<String, Float> = emptyMap(),
    val seen: Set<String> = emptySet(),
    val liked: Set<String> = emptySet(),
)

/**
 * 刷剧排序的口味模型（纯函数，便于单测）。
 *
 * 信号权重刻意做成「正反馈强、负反馈弱」：
 * 刷剧时快速划走是常态，不能当成不喜欢，所以只有「看完一集」才算弱正分，
 * 不做划走扣分，避免把口味带偏。
 */
object SwipeTaste {

    /** 「看全剧」是最强信号：说明这部真对胃口。 */
    const val WEIGHT_WATCH_FULL = 3f

    /** 追剧（收藏）。 */
    const val WEIGHT_FAVORITE = 2f

    /** 刷剧里完整看完一集。 */
    const val WEIGHT_FINISH = 1f

    /** 单次权重上限，防止连点把某一题材刷爆。 */
    private const val TAG_SCORE_CAP = 12f

    /** 已看过但没收藏：整部剧在流里往后放，但不剔除（想重看还能滑到）。 */
    private const val SEEN_PENALTY = 1.6f

    /** 收藏过的剧在流里优先。 */
    private const val LIKED_BONUS = 2.4f

    fun affinity(tags: List<String>, profile: SwipeTasteProfile): Float {
        if (tags.isEmpty() || profile.tagScores.isEmpty()) return 0f
        var sum = 0f
        var hit = 0
        tags.forEach { tag ->
            val score = profile.tagScores[tag] ?: return@forEach
            sum += score
            hit++
        }
        if (hit == 0) return 0f
        // 按 sqrt 归一：标签多的卡不该因为「凑巧命中多」而无脑置顶
        return (sum / kotlin.math.sqrt(hit.toFloat())).coerceIn(-6f, 6f)
    }

    fun score(card: SwipeCard, profile: SwipeTasteProfile): Float {
        var score = affinity(card.tags, profile)
        if (card.id in profile.liked) score += LIKED_BONUS
        if (card.id in profile.seen && card.id !in profile.liked) score -= SEEN_PENALTY
        // 热度只做轻微加权，避免整个流变成榜单
        val heat = (card.collectCount / 100_000f).coerceAtMost(4f) * 0.25f
        return score + heat
    }

    /**
     * 按口味重排；[exploreEvery] 个位置插一张低分卡做探索，
     * 防止越刷越窄。条数、去重都不变。
     */
    fun rank(
        cards: List<SwipeCard>,
        profile: SwipeTasteProfile,
        exploreEvery: Int = 6,
    ): List<SwipeCard> {
        if (cards.size <= 1 || profile.tagScores.isEmpty()) {
            // 冷启动：没有口味数据时保留服务端顺序，不瞎排
            return cards
        }
        val sorted = cards.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<SwipeCard>> { score(it.value, profile) }
                    .thenBy { it.index },
            )
            .map { it.value }

        if (exploreEvery < 2 || sorted.size < exploreEvery * 2) return sorted
        // 尾部这一段是低分/没见过的，只在其中挑没看过的做探索
        val explorePool = sorted
            .drop(sorted.size - sorted.size / exploreEvery)
            .filter { it.id !in profile.seen }
        if (explorePool.isEmpty()) return sorted
        val headCount = sorted.size - explorePool.size
        val head = sorted.take(headCount)
        val out = ArrayList<SwipeCard>(sorted.size)
        var poolIndex = 0
        head.forEachIndexed { index, card ->
            out += card
            if ((index + 1) % exploreEvery == 0 && poolIndex < explorePool.size) {
                out += explorePool[poolIndex++]
            }
        }
        out += explorePool.drop(poolIndex)
        return out
    }

    /**
     * 学会一次反馈：把 [tags] 的权重各加 [weight]，并记录看过的剧。
     * [liked] 非空时同步收藏集合（收藏 +，取消收藏 -）。
     */
    fun learned(
        profile: SwipeTasteProfile,
        seriesId: String,
        tags: List<String>,
        weight: Float,
        liked: Boolean? = null,
    ): SwipeTasteProfile {
        if (weight == 0f && liked == null && seriesId.isBlank()) return profile
        val scores = profile.tagScores.toMutableMap()
        if (weight != 0f) {
            tags.filter { it.isNotBlank() }.forEach { tag ->
                val next = (scores[tag] ?: 0f) + weight
                scores[tag] = next.coerceIn(-TAG_SCORE_CAP, TAG_SCORE_CAP)
            }
        }
        val seen = if (seriesId.isBlank()) profile.seen else profile.seen + seriesId
        val likedSet = when (liked) {
            true -> profile.liked + seriesId
            false -> profile.liked - seriesId
            null -> profile.liked
        }
        return profile.copy(tagScores = scores, seen = seen, liked = likedSet)
    }
}
