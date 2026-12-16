package com.duanjuwu.watch.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用内公告规则测试：版本门控、已读去重、镜像顺序与 JSON 解析。
 */
class AppNoticeTest {

    private fun notice(
        id: String,
        version: String = "",
        action: String = AppNotice.Notice.ACTION_NONE,
    ) = AppNotice.Notice(id = id, title = "t-$id", body = "b-$id", minAppVersion = version, action = action)

    @Test
    fun mirrorsComeBeforeDirect() {
        val urls = AppNotice.candidateUrls("https://raw.githubusercontent.com/x/y/main/notice.json")
        assertTrue(urls.first().startsWith("https://gh"))
        assertEquals("https://raw.githubusercontent.com/x/y/main/notice.json", urls.last())
        assertTrue(urls.dropLast(1).all { it.endsWith(urls.last()) })
    }

    @Test
    fun pickCurrent_skipsSeenAndVersionIneligible() {
        val notices = listOf(
            notice("seen-1"),
            notice("old-only", version = "2.12.0"), // 当前 2.23.0 不低于它 → 跳过
            notice("upgrade-hint", version = "2.24.0"), // 当前 2.23.0 < 2.24.0 → 命中
            notice("later"),
        )
        val picked = AppNotice.pickCurrent(
            notices = notices,
            currentVersion = "2.23.0",
            seenIds = setOf("seen-1"),
        )
        assertEquals("upgrade-hint", picked?.id)
    }

    @Test
    fun pickCurrent_returnsNullWhenAllSeen() {
        val notices = listOf(notice("a"), notice("b", version = "9.9.9"))
        assertNull(AppNotice.pickCurrent(notices, "2.23.0", setOf("a", "b")))
    }

    @Test
    fun pickCurrent_noVersionGate_showsToEveryone() {
        val picked = AppNotice.pickCurrent(
            notices = listOf(notice("notice-all")),
            currentVersion = "2.10.5",
            seenIds = emptySet(),
        )
        assertEquals("notice-all", picked?.id)
    }

    @Test
    fun parsesNoticeJson_andSkipsBlankIds() {
        val json = """
            {"notices":[
              {"id":"n1","title":"标题","body":"正文","min_app_version":"2.24.0","action":"update"},
              {"id":"  ","title":"应跳过"},
              {"id":"n2","body":"只有正文","action":"link","action_url":"https://example.com"}
            ]}
        """.trimIndent()
        val notices = AppNotice.parseNotices(json)
        assertEquals(2, notices.size)
        assertEquals("n1", notices[0].id)
        assertEquals("2.24.0", notices[0].minAppVersion)
        assertEquals(AppNotice.Notice.ACTION_UPDATE, notices[0].action)
        assertEquals(AppNotice.Notice.ACTION_LINK, notices[1].action)
        assertEquals("https://example.com", notices[1].actionUrl)
    }

    @Test
    fun parsesTopLevelArray() {
        val notices = AppNotice.parseNotices("""[{"id":"x","title":"X","body":"Y"}]""")
        assertEquals(1, notices.size)
        assertEquals("x", notices[0].id)
        assertEquals(AppNotice.Notice.ACTION_NONE, notices[0].action)
    }
}
