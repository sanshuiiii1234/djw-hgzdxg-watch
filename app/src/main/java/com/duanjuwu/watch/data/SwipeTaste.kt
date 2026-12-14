// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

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
    /** 点过赞的剧：比收藏轻，但仍是明确的「喜欢」。 */
    val digged: Set<String> = emptySet(),
    /** 点过「不感兴趣」的剧：整部从流里剔除，以后不再出现。 */
    val hidden: Set<String> = emptySet(),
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

    /** 点赞：显式喜欢，但比收藏轻一档（收藏代表「要追」，点赞只是「好看」）。 */
    const val WEIGHT_LIKE = 1.2f

    /**
     * 不感兴趣：用户明确点掉的，比点赞重一档，同类题材直接往下压。
     * 只对「点按钮」生效——快速划走仍然不扣分。
     */
    const val WEIGHT_DISLIKE = 2.2f

    /** 单次权重上限，防止连点把某一题材刷爆。 */
    private const val TAG_SCORE_CAP = 12f

    /** 已看过但没收藏：整部剧在流里往后放，但不剔除（想重看还能滑到）。 */
    private const val SEEN_PENALTY = 1.6f

    /** 收藏过的剧在流里优先。 */
    private const val LIKED_BONUS = 2.4f

    /** 点过赞的剧轻微优先，不盖过收藏。 */
    private const val DIGGED_BONUS = 0.8f

    /** 同一个主题材最多连排几部，超了就换一个题材——避免刷成「同一部剧的十种拍法」。 */
    const val MAX_SAME_GENRE_RUN = 2

    fun affinity(tags: List<String>, profile: SwipeTasteProfile): Float {
        if (tags.isEmpty() || profile.tagScores.isEmpty()) return 0f
        // 只拿真题材参与打分：热度文案（12.3万收藏之类）不参与
        val genres = SwipeTags.genres(tags)
        if (genres.isEmpty()) return 0f
        var sum = 0f
        var hit = 0
        genres.forEach { tag ->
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
        if (card.id in profile.digged) score += DIGGED_BONUS
        if (card.id in profile.seen &&
            card.id !in profile.liked &&
            card.id !in profile.digged
        ) {
            score -= SEEN_PENALTY
        }
        // 热度只做轻微加权，避免整个流变成榜单
        val heat = (card.collectCount / 100_000f).coerceAtMost(4f) * 0.25f
        return score + heat
    }

    /**
     * 按口味重排；[exploreEvery] 个位置插一张低分卡做探索，
     * 防止越刷越窄。最后再做一次题材打散，最多连排 [MAX_SAME_GENRE_RUN] 部。
     * 条数、去重都不变。
     *
     * 点过「不感兴趣」的剧先整部剔除——这是用户的明确指令，优先于任何排序口径。
     *
     * [trustServerOrder] 用于已登录账号：红果服务端拿账号画像排过一次了，
     * 本机只做题材打散，不再按本地权重覆盖官方顺序。
     */
    fun rank(
        cards: List<SwipeCard>,
        profile: SwipeTasteProfile,
        exploreEvery: Int = 6,
        trustServerOrder: Boolean = false,
    ): List<SwipeCard> {
        val pool = if (profile.hidden.isEmpty()) cards else cards.filter { it.id !in profile.hidden }
        if (trustServerOrder) return diversify(pool)
        if (pool.size <= 1 ||
            (profile.tagScores.isEmpty() && profile.liked.isEmpty() &&
                profile.seen.isEmpty() && profile.digged.isEmpty())
        ) {
            // 冷启动：一点口味数据都没有时保留服务端顺序，不瞎排
            return pool
        }
        val sorted = pool.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<SwipeCard>> { score(it.value, profile) }
                    .thenBy { it.index },
            )
            .map { it.value }

        if (exploreEvery < 2 || sorted.size < exploreEvery * 2) return diversify(sorted)
        // 尾部这一段是低分/没见过的，只在其中挑没看过的做探索
        val explorePool = sorted
            .drop(sorted.size - sorted.size / exploreEvery)
            .filter { it.id !in profile.seen }
        if (explorePool.isEmpty()) return diversify(sorted)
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
        return diversify(out)
    }

    /**
     * 题材打散：按顺序贪心取卡，某主题材连排超过 [maxRun] 部时，
     * 从后面挑一张别的题材插进来。口味仍然主导顺序，只是不会一条道走到黑。
     */
    fun diversify(sorted: List<SwipeCard>, maxRun: Int = MAX_SAME_GENRE_RUN): List<SwipeCard> {
        if (sorted.size < 3 || maxRun < 1) return sorted
        val remaining = sorted.toMutableList()
        val out = ArrayList<SwipeCard>(sorted.size)
        var runTag: String? = null
        var run = 0
        while (remaining.isNotEmpty()) {
            var pick = 0
            if (runTag != null && run >= maxRun) {
                val other = remaining.indexOfFirst { SwipeTags.primary(it) != runTag }
                if (other > 0) pick = other
            }
            val card = remaining.removeAt(pick)
            val genre = SwipeTags.primary(card)
            if (genre != null && genre == runTag) {
                run++
            } else {
                runTag = genre
                run = 1
            }
            out += card
        }
        return out
    }

    /** 口味最重的几个题材（只取正分），给「找同题材」频道用。 */
    fun topTags(profile: SwipeTasteProfile, limit: Int = 3): List<String> {
        if (limit <= 0 || profile.tagScores.isEmpty()) return emptyList()
        return profile.tagScores.entries
            .asSequence()
            .filter { it.value > 0f && SwipeTags.isGenreTag(it.key) }
            .sortedWith(compareByDescending<Map.Entry<String, Float>> { it.value }.thenBy { it.key })
            .map { it.key }
            .take(limit)
            .toList()
    }

    /**
     * 冷启动补种：把「已经在应用里看过的 / 收藏过的」并入口味档案。
     * 只跑一次（由 [SwipeTasteStore] 落标记），之后仍靠刷剧行为增量学习。
     */
    fun seeded(
        profile: SwipeTasteProfile,
        seenIds: Set<String>,
        likedIds: Set<String>,
        tagsById: Map<String, List<String>>,
    ): SwipeTasteProfile {
        if (seenIds.isEmpty() && likedIds.isEmpty()) return profile
        val scores = profile.tagScores.toMutableMap()
        likedIds.forEach { id ->
            SwipeTags.genres(tagsById[id].orEmpty()).forEach { tag ->
                val next = (scores[tag] ?: 0f) + WEIGHT_FAVORITE
                scores[tag] = next.coerceIn(-TAG_SCORE_CAP, TAG_SCORE_CAP)
            }
        }
        // 看过但没收藏：只算「已看」降权，不强推题材
        seenIds.forEach { id ->
            if (id in likedIds) return@forEach
            SwipeTags.genres(tagsById[id].orEmpty()).forEach { tag ->
                val next = (scores[tag] ?: 0f) + WEIGHT_FINISH * 0.5f
                scores[tag] = next.coerceIn(-TAG_SCORE_CAP, TAG_SCORE_CAP)
            }
        }
        return profile.copy(
            tagScores = scores,
            seen = profile.seen + seenIds,
            liked = profile.liked + likedIds,
        )
    }


    /**
     * 学会一次反馈：把 [tags] 的权重各加 [weight]，并记录看过的剧。
     * [liked] 非空时同步收藏集合（收藏 +，取消收藏 -）。
     * [hidden] 为 true 时把这部剧拉进「不感兴趣」名单，从此不再出现在流里。
     */
    fun learned(
        profile: SwipeTasteProfile,
        seriesId: String,
        tags: List<String>,
        weight: Float,
        liked: Boolean? = null,
        digged: Boolean? = null,
        hidden: Boolean? = null,
    ): SwipeTasteProfile {        if (weight == 0f && liked == null && digged == null && hidden == null &&
            seriesId.isBlank()
        ) {
            return profile
        }
        val scores = profile.tagScores.toMutableMap()
        if (weight != 0f) {
            // 热度文案不进口味模型，只学真题材
            SwipeTags.genres(tags).forEach { tag ->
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
        val diggedSet = when (digged) {
            true -> if (seriesId.isBlank()) profile.digged else profile.digged + seriesId
            false -> profile.digged - seriesId
            null -> profile.digged
        }
        val hiddenSet = when (hidden) {
            true -> if (seriesId.isBlank()) profile.hidden else profile.hidden + seriesId
            false -> profile.hidden - seriesId
            null -> profile.hidden
        }
        return profile.copy(
            tagScores = scores,
            seen = seen,
            liked = likedSet,
            digged = diggedSet,
            hidden = hiddenSet,
        )
    }
}

/**
 * 被「不感兴趣」屏蔽的一部剧：设置页要按标题列出来，恢复时要按当时扣掉的分原样补回。
 *
 * [weight] 是屏蔽时实际记下的题材权重（负数；个性化关着时为 0）。
 */
data class HiddenSeries(
    val id: String,
    val title: String = "",
    val weight: Float = 0f,
)

/** [HiddenSeries] 的小抄编解码：`id\u0001标题\u0001权重`，存进 SharedPreferences 的 StringSet。 */
object SwipeHidden {

    const val SEP = '\u0001'

    fun encode(item: HiddenSeries): String = buildString {
        append(item.id)
        append(SEP)
        // 标题里万一带分隔符会串行，落盘前换成空格
        append(item.title.replace(SEP, ' ').trim())
        append(SEP)
        append(item.weight)
    }

    fun decode(line: String): HiddenSeries? {
        val first = line.indexOf(SEP)
        if (first <= 0) return null
        val id = line.substring(0, first)
        // 旧数据可能只有 id：没有分隔符时标题为空、权重按 0 处理
        val rest = line.substring(first + 1)
        val second = rest.indexOf(SEP)
        val title = if (second >= 0) rest.substring(0, second) else rest
        val weight = if (second >= 0) rest.substring(second + 1).toFloatOrNull() ?: 0f else 0f
        return HiddenSeries(id = id, title = title, weight = weight)
    }
}
