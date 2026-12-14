package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.Episode
import com.duanjuwu.watch.data.model.Series
import com.duanjuwu.watch.data.model.SeriesDetail
import com.duanjuwu.watch.data.model.SeriesSource
import com.duanjuwu.watch.upstream.str
import org.json.JSONArray
import org.json.JSONObject

/**
 * 详情次兜底：bookapi 目录解析（主路径已改为 `video_detail/v1`）。
 *
 * - 元数据：`GET /reading/bookapi/multi-detail/v1/` → `data[0]`
 * - 选集：`GET /reading/bookapi/directory/all_items/v/` → `data.item_data_list`
 *
 * `item_id` 可直接作播放 episode id（2026-12-03 live 已验证）。
 */
object BookapiDirectoryDetailParser {
    private val SERIES_ID = Regex("^[1-9][0-9]{5,29}$")
    private val EPISODE_TITLE_NUMBER = Regex("""第\s*(\d+)\s*集""")

    /** video_detail / 旧 preload 空包或无分集时切 directory；网络硬错误不吞。 */
    fun shouldUseDirectoryFallback(error: Throwable): Boolean {
        val message = error.message.orEmpty()
        return message == "上游返回空响应" ||
            message == "分集数据为空" ||
            message == "分集列表为空" ||
            message == "无 video_data" ||
            message == "返回剧集与请求不一致" ||
            message.startsWith("App 分集接口暂不可用") ||
            error is org.json.JSONException
    }

    internal fun needsFullDirectory(detail: SeriesDetail): Boolean =
        detail.episodes.size < detail.series.episodeCount ||
            (detail.episodes.firstOrNull()?.number ?: 1) > 1

    /**
     * 最后保底：片源把整季标成「143…284」这类整体偏移时，减去偏移量回到 1 起。
     * ID 原样保留（续播/下载按 episodeId 匹配，不受影响）；集数声明同步为实际最大集号，
     * 避免「共 142 集却从 143 开始」的显示矛盾。
     *
     * 用「整体平移」而不是按下标重排：万一中间缺集，平移后仍保留缺口（1、3、5），
     * 不会把缺集悄悄补成连续号、让用户点到不存在的集。
     */
    internal fun normalizeEpisodeNumbers(detail: SeriesDetail): SeriesDetail {
        val first = detail.episodes.firstOrNull()?.number ?: 1
        if (first <= 1) return detail
        val offset = first - 1
        val normalized = detail.episodes.map { episode ->
            val number = (episode.number - offset).coerceAtLeast(1)
            if (number == episode.number) {
                episode
            } else {
                episode.copy(
                    number = number,
                    // 默认标题带集号，跟着改；自定义标题（如「大结局」）原样保留
                    title = if (episode.title == "第 ${episode.number} 集") {
                        "第 $number 集"
                    } else {
                        episode.title
                    },
                )
            }
        }
        val maxNumber = normalized.maxOfOrNull { it.number } ?: normalized.size
        return detail.copy(
            series = detail.series.copy(episodeCount = maxNumber),
            episodes = normalized,
        )
    }

    /** Only replace a partial list with a complete directory containing the same episodes in order. */
    internal fun preferFullDirectory(primary: SeriesDetail, directory: SeriesDetail): SeriesDetail {
        val episodes = directory.episodes
        val expectedCount = maxOf(primary.series.episodeCount, directory.series.episodeCount)
        // 目录必须编号从 1 连续开始，否则不可信。
        val directoryNormal = episodes.withIndex().all { (index, episode) -> episode.number == index + 1 }
        if (directory.series.id != primary.series.id || !directoryNormal) {
            return primary
        }
        // 主列表首集号 > 1 = 明显错位（如「共 142 集却从 143 开始」的片源冲突）。
        val primaryOffset = (primary.episodes.firstOrNull()?.number ?: 1) > 1
        // 情况 A：目录严格更完整（集数更多且达到声明值）。
        val strictlyMore = episodes.size > primary.episodes.size && episodes.size >= expectedCount
        // 情况 B：主列表错位，目录编号从 1 连续且集数不少于主列表（即使相等，如 142=142）。
        // 上次目录返回 154 集属 A；这次目录只返回 142 集但编号正确，属 B——旧逻辑会因
        // 「集数没有更多」误拒，导致真机仍显示错位的 143 起。这里放行 B。
        val fixesOffset = primaryOffset && episodes.size >= primary.episodes.size && episodes.size >= expectedCount
        if (!strictlyMore && !fixesOffset) {
            return primary
        }
        val primaryIds = primary.episodes.map { it.id }.distinct()
        val knownIds = primaryIds.toSet()
        val directoryIds = episodes.map { it.id }
        // 目录自身不能有重复 ID（否则集数不可信）。
        if (directoryIds.toSet().size != directoryIds.size) return primary
        // 放宽：旧逻辑要求 directoryIds.filter{in knownIds} == primaryIds 完全相等，
        // 片源冲突（两个接口返回的 episode ID 体系不同）时会拒绝整份更完整的目录，
        // 导致真机上仍显示「1/142 却从 143 开始」。只要目录编号完整连续、集数不少于声明，
        // 且与原始列表有任一 ID 交集（同剧证据）或原本首集号就 >1（明显偏移），即采用目录。
        val hasOverlap = directoryIds.any { it in knownIds }
        if (!hasOverlap && !primaryOffset) return primary
        return primary.copy(
            series = primary.series.copy(episodeCount = episodes.size),
            episodes = episodes,
        )
    }

    data class Meta(
        val title: String,
        val cover: String,
        val description: String,
        val declaredEpisodeCount: Int,
        val collectCount: Long,
        val ratingText: String = "",
        val heatText: String = "",
    )

    fun parseMeta(root: JSONObject, seriesId: String): Meta? {
        val row = findBookRow(root, seriesId) ?: return null
        val title = row.firstText("book_name", "series_title", "title")
            .ifBlank { "未命名短剧" }
        val cover = CoverUrls.normalize(
            row.firstText(
                "thumb_url",
                "audio_thumb_uri",
                "audio_thumb_url_hd",
                "series_cover_url",
                "cover_url",
                "series_cover",
            ),
        )
        val description = row.firstText("abstract", "series_intro", "book_abstract", "video_desc")
        val declared = listOf(
            row.optInt("drama_chapter_number", 0),
            row.optInt("serial_count", 0),
            row.optInt("chapter_number", 0),
            row.optInt("final_chapter_number", 0),
        ).firstOrNull { it > 0 } ?: 0
        val collectCount = CollectCountParser.parse(row)
        return Meta(
            title = title,
            cover = cover,
            description = description,
            declaredEpisodeCount = declared,
            collectCount = collectCount,
            ratingText = DetailSecondaryMeta.ratingText(row),
            heatText = DetailSecondaryMeta.heatText(row),
        )
    }

    fun parseEpisodes(
        root: JSONObject,
        seriesId: String,
        seriesTitle: String,
        cover: String,
    ): List<Episode> {
        val data = root.optJSONObject("data") ?: return emptyList()
        val returnedId = data.firstText("series_id_str", "series_id", "book_id_str", "book_id")
        if (returnedId.isNotBlank() && returnedId != seriesId) return emptyList()
        val list = data.optJSONArray("item_data_list")
            ?: data.optJSONArray("item_list")
            ?: JSONArray()
        if (list.length() == 0) return emptyList()

        val episodes = ArrayList<Episode>(list.length())
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val vid = item.firstText("item_id", "vid", "chapter_id", "group_id")
            if (!SERIES_ID.matches(vid)) continue
            val titleRaw = item.firstText("title", "chapter_title", "item_title")
            val number = EPISODE_TITLE_NUMBER.find(titleRaw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: item.optInt("order", 0).takeIf { it > 0 }
                ?: item.optInt("index", 0).takeIf { it > 0 }
                ?: (i + 1)
            val title = titleRaw.ifBlank { "第 $number 集" }
            episodes += Episode(
                id = vid,
                number = number.coerceAtLeast(1),
                title = title,
                seriesId = seriesId,
                seriesTitle = seriesTitle,
                cover = CoverUrls.normalize(
                    item.firstText("cover_url", "thumb_url", "audio_thumb_uri").ifBlank { cover },
                ),
            )
        }
        if (episodes.isEmpty()) return emptyList()
        return episodes.sortedWith(compareBy<Episode> { it.number }.thenBy { it.id })
            .dedupeByNumberPreferFirst()
    }

    fun toSeriesDetail(
        seriesId: String,
        meta: Meta?,
        episodes: List<Episode>,
    ): SeriesDetail {
        require(episodes.isNotEmpty()) { "分集列表为空" }
        val title = meta?.title?.takeIf { it.isNotBlank() }
            ?: episodes.first().seriesTitle.takeIf { it.isNotBlank() }
            ?: "未命名短剧"
        val cover = meta?.cover.orEmpty().ifBlank { episodes.firstOrNull()?.cover.orEmpty() }
        val withTitle = if (episodes.first().seriesTitle == title) {
            episodes
        } else {
            episodes.map { it.copy(seriesTitle = title) }
        }
        return SeriesDetail(
            series = Series(
                id = seriesId,
                title = title,
                cover = cover,
                description = meta?.description.orEmpty(),
                episodeCount = maxOf(withTitle.size, meta?.declaredEpisodeCount ?: 0),
                source = SeriesSource.APP,
                collectCount = meta?.collectCount ?: 0L,
                ratingText = meta?.ratingText.orEmpty(),
                heatText = meta?.heatText.orEmpty(),
            ),
            episodes = withTitle,
        )
    }

    private fun findBookRow(root: JSONObject, seriesId: String): JSONObject? {
        when (val data = root.opt("data")) {
            is JSONArray -> {
                var single: JSONObject? = null
                for (i in 0 until data.length()) {
                    val row = data.optJSONObject(i) ?: continue
                    val id = row.firstText("book_id", "book_id_str", "series_id")
                    if (id == seriesId) return row
                    if (data.length() == 1) single = row
                }
                return single
            }
            is JSONObject -> {
                val nested = data.optJSONArray("book_list") ?: data.optJSONArray("data")
                if (nested != null) {
                    return findBookRow(JSONObject().put("data", nested), seriesId)
                }
                val id = data.firstText("book_id", "book_id_str", "series_id")
                return if (id.isBlank() || id == seriesId) data else null
            }
            else -> return null
        }
    }

    private fun JSONObject.firstText(vararg keys: String): String {
        for (key in keys) {
            val value = str(key)
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun List<Episode>.dedupeByNumberPreferFirst(): List<Episode> {
        if (size <= 1) return this
        val seen = HashSet<Int>()
        val out = ArrayList<Episode>(size)
        for (ep in this) {
            if (!seen.add(ep.number)) continue
            out += ep
        }
        return out
    }
}
