package com.duanjuwu.watch.data

import com.duanjuwu.watch.data.model.Episode
import com.duanjuwu.watch.data.model.Series
import com.duanjuwu.watch.data.model.SeriesDetail
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookapiDirectoryDetailParserTest {
    private val seriesId = "7702682740923042841"

    @Test
    fun parsesMetaFromMultiDetail() {
        val root = JSONObject()
            .put("code", 0)
            .put(
                "data",
                JSONArray().put(
                    JSONObject()
                        .put("book_id", seriesId)
                        .put("book_name", "乱世边军：儒骨人屠")
                        .put("thumb_url", "https://p3-novel.byteimg.com/cover~tplv-shrink:640:0.image")
                        .put("abstract", "乱世边军故事")
                        .put("drama_chapter_number", 20)
                        .put("serial_count", 1000)
                        .put("all_bookshelf_count", "188000"),
                ),
            )
        val meta = BookapiDirectoryDetailParser.parseMeta(root, seriesId)!!
        assertEquals("乱世边军：儒骨人屠", meta.title)
        assertTrue(meta.cover.contains("byteimg.com") || meta.cover.contains("tplv"))
        assertEquals("乱世边军故事", meta.description)
        assertEquals(20, meta.declaredEpisodeCount)
        assertEquals(188_000L, meta.collectCount)
    }

    @Test
    fun parsesEpisodesFromItemDataList() {
        val root = JSONObject()
            .put("code", 0)
            .put(
                "data",
                JSONObject()
                    .put("item_list", JSONArray())
                    .put(
                        "item_data_list",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("item_id", "7702684318870555672")
                                    .put("title", "第1集"),
                            )
                            .put(
                                JSONObject()
                                    .put("item_id", "7702684318870555673")
                                    .put("title", "第2集"),
                            )
                            .put(
                                JSONObject()
                                    .put("item_id", "7706314100745194521")
                                    .put("title", "第1000集"),
                            ),
                    ),
            )
        val episodes = BookapiDirectoryDetailParser.parseEpisodes(
            root = root,
            seriesId = seriesId,
            seriesTitle = "乱世边军：儒骨人屠",
            cover = "https://example.com/c.jpg",
        )
        assertEquals(3, episodes.size)
        assertEquals("7702684318870555672", episodes[0].id)
        assertEquals(1, episodes[0].number)
        assertEquals("第1集", episodes[0].title)
        assertEquals(2, episodes[1].number)
        assertEquals(1000, episodes[2].number)
        assertEquals(seriesId, episodes[0].seriesId)
    }

    @Test
    fun buildsSeriesDetailPreferringMetaTitle() {
        val episodes = listOf(
            Episode(
                id = "7702684318870555672",
                number = 1,
                title = "第1集",
                seriesId = seriesId,
                seriesTitle = "占位",
            ),
        )
        val meta = BookapiDirectoryDetailParser.Meta(
            title = "乱世边军：儒骨人屠",
            cover = "https://example.com/a.jpg",
            description = "简介",
            declaredEpisodeCount = 1000,
            collectCount = 12L,
        )
        val detail = BookapiDirectoryDetailParser.toSeriesDetail(seriesId, meta, episodes)
        assertEquals("乱世边军：儒骨人屠", detail.series.title)
        assertEquals(1000, detail.series.episodeCount)
        assertEquals(12L, detail.series.collectCount)
        assertEquals("乱世边军：儒骨人屠", detail.episodes.first().seriesTitle)
    }

    @Test
    fun fallsBackOnEmptyUpstreamMessage() {
        assertTrue(
            BookapiDirectoryDetailParser.shouldUseDirectoryFallback(
                IllegalStateException("上游返回空响应"),
            ),
        )
        assertTrue(
            BookapiDirectoryDetailParser.shouldUseDirectoryFallback(
                org.json.JSONException("A JSONObject text must begin with '{'"),
            ),
        )
        assertTrue(
            !BookapiDirectoryDetailParser.shouldUseDirectoryFallback(
                IllegalStateException("HTTP 403"),
            ),
        )
    }

    @Test
    fun offsetListUsesCompleteDirectoryForTheSameSeries() {
        val primary = detail(13..154, offset = 130)
        val directory = detail(1..154).let {
            it.copy(series = it.series.copy(title = "目录标题", description = "目录简介"))
        }
        assertEquals(142, primary.episodes.size)
        assertEquals(143, primary.episodes.first().number)
        assertTrue(BookapiDirectoryDetailParser.needsFullDirectory(primary))

        val preferred = BookapiDirectoryDetailParser.preferFullDirectory(primary, directory)

        assertEquals(primary.series.copy(episodeCount = 154), preferred.series)
        assertEquals(directory.episodes.map { it.id }, preferred.episodes.map { it.id })
        assertEquals((1..154).toList(), preferred.episodes.map { it.number })
    }

    @Test
    fun onlySuspectsListsWithAnOffsetOrFewerEntriesThanDeclared() {
        assertFalse(BookapiDirectoryDetailParser.needsFullDirectory(detail(1..154)))
        assertTrue(BookapiDirectoryDetailParser.needsFullDirectory(detail(1..142, episodeCount = 154)))
        assertTrue(BookapiDirectoryDetailParser.needsFullDirectory(detail(13..154, 0, offset = 130)))
    }

    @Test
    fun keepsPrimaryWhenDirectoryIsPartialOrMalformed() {
        val primary = detail(13..154, episodeCount = 154, offset = 130)
        val directory = detail(1..154)
        // 目录本身残缺 / 编号不连续 / 有重复 ID / 剧 ID 不同 —— 仍拒绝，防止错误目录被采用。
        // 注意：ID 体系不同或乱序不再是拒绝理由（见 adoptsDirectoryWhenPrimaryIsOffset），
        // 因为 series.id 校验已保证同剧，而片源冲突下两个接口的 episode ID 常常对不上。
        val alternatives = listOf(
            detail(2..154, episodeCount = 154, offset = -1),
            directory.copy(series = directory.series.copy(episodeCount = 155)),
            directory.copy(episodes = listOf(directory.episodes.first().copy(number = 0)) + directory.episodes.drop(1)),
            directory.copy(episodes = listOf(directory.episodes.first().copy(id = directory.episodes[1].id)) +
                directory.episodes.drop(1)),
            directory.copy(series = directory.series.copy(id = "7702682740923042842")),
        )
        alternatives.forEach { candidate ->
            assertEquals(primary, BookapiDirectoryDetailParser.preferFullDirectory(primary, candidate))
        }
    }

    @Test
    fun adoptsDirectoryWhenPrimaryIsOffsetEvenIfIdsDiffer() {
        // 复现真机「1/142 却从 143 开始」：主接口返回偏移残缺列表，
        // 目录接口返回同剧完整列表但 episode ID 体系不同（片源冲突）。应改用完整目录。
        val primary = detail(13..154, episodeCount = 142, offset = 130)
        val offIdDir = detail(1..154).let {
            it.copy(episodes = it.episodes.map { ep -> ep.copy(id = "9${ep.id}") })
        }
        assertEquals(142, primary.episodes.size)
        assertEquals(143, primary.episodes.first().number)

        val preferred = BookapiDirectoryDetailParser.preferFullDirectory(primary, offIdDir)
        assertEquals((1..154).toList(), preferred.episodes.map { it.number })
        assertEquals(154, preferred.series.episodeCount)
    }

    @Test
    fun adoptsDirectoryWithEqualCountWhenPrimaryIsOffset() {
        // 真机复现：主接口返回 142 集但编号 143..284（错位），
        // 目录接口这次只返回 142 集但编号正确的 1..142。旧逻辑因「集数没有更多」误拒，
        // 这里验证相等集数也应采用目录，让选集从 1 开始。
        val primary = detail(13..154, episodeCount = 142, offset = 130)
        val directory = detail(1..142)
        assertEquals(142, primary.episodes.size)
        assertEquals(143, primary.episodes.first().number)

        val preferred = BookapiDirectoryDetailParser.preferFullDirectory(primary, directory)

        assertEquals((1..142).toList(), preferred.episodes.map { it.number })
        assertEquals(142, preferred.series.episodeCount)
    }

    @Test
    fun normalizeShiftsWholeOffsetListBackToOne() {
        // 真机：142 集却编号 143..284（片源整体偏移）。应平移回 1..142。
        val offset = detail(13..154, episodeCount = 142, offset = 130)
        assertEquals(143, offset.episodes.first().number)

        val fixed = BookapiDirectoryDetailParser.normalizeEpisodeNumbers(offset)

        assertEquals((1..142).toList(), fixed.episodes.map { it.number })
        assertEquals(142, fixed.series.episodeCount)
        // ID 与顺序原样保留，续播/下载不受影响
        assertEquals(offset.episodes.map { it.id }, fixed.episodes.map { it.id })
    }

    @Test
    fun normalizeKeepsGapsInsteadOfRenumbering() {
        // 中间缺集时只平移，不按下标补成连续号（否则会点到不存在的集）
        val ep1 = detail(143..145).episodes[0]
        val ep3 = detail(143..145).episodes[2]
        val detail = SeriesDetail(
            series = Series(id = seriesId, title = "t", description = "", episodeCount = 3),
            episodes = listOf(ep1, ep3),
        )

        val fixed = BookapiDirectoryDetailParser.normalizeEpisodeNumbers(detail)

        assertEquals(listOf(1, 3), fixed.episodes.map { it.number })
        assertEquals(3, fixed.series.episodeCount)
    }

    @Test
    fun normalizeKeepsListStartingAtOne() {
        val normal = detail(1..142)
        assertEquals(normal, BookapiDirectoryDetailParser.normalizeEpisodeNumbers(normal))
    }

    @Test
    fun normalizeRewritesDefaultEpisodeTitle() {
        val offset = detail(143..144, episodeCount = 2).let { d ->
            d.copy(episodes = d.episodes.map { it.copy(title = "第 ${it.number} 集") })
        }
        val fixed = BookapiDirectoryDetailParser.normalizeEpisodeNumbers(offset)
        assertEquals(listOf("第 1 集", "第 2 集"), fixed.episodes.map { it.title })
    }

    @Test
    fun rejectsDirectoryWithExplicitDifferentSeriesOrBookId() {
        for (field in listOf("series_id", "book_id")) {
            val data = JSONObject()
                .put(field, "7702682740923042842")
                .put("item_data_list", JSONArray().put(JSONObject().put("item_id", "7702684318870555672")))
            val root = JSONObject().put("code", 0).put("data", data)

            val episodes = BookapiDirectoryDetailParser.parseEpisodes(root, seriesId, "标题", "")

            assertTrue(field, episodes.isEmpty())
        }
    }

    private fun detail(
        numbers: IntRange,
        episodeCount: Int = numbers.count(),
        offset: Int = 0,
    ): SeriesDetail {
        val series = Series(id = seriesId, title = "原剧标题", description = "原剧简介", episodeCount = episodeCount)
        return SeriesDetail(
            series = series,
            episodes = numbers.map { number ->
                Episode(
                    id = "77026843188705${number.toString().padStart(4, '0')}",
                    number = number + offset,
                    seriesId = series.id,
                    seriesTitle = series.title,
                )
            },
        )
    }
}
