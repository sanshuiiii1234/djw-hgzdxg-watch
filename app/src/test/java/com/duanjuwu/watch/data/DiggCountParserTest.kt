// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class DiggCountParserTest {

    @Test
    fun `reads direct digg count`() {
        assertEquals(12034L, DiggCountParser.parse(JSONObject("""{"digg_count":12034}""")))
    }

    @Test
    fun `falls back to nested video detail`() {
        val row = JSONObject("""{"video_detail":{"like_count":"8800"}}""")
        assertEquals(8800L, DiggCountParser.parse(row))
    }

    @Test
    fun `unknown or invalid returns zero`() {
        assertEquals(0L, DiggCountParser.parse(JSONObject("""{"digg_count":""}"'""")))
        assertEquals(0L, DiggCountParser.parse(JSONObject("{}")))
    }

    @Test
    fun `parses chinese label`() {
        assertEquals(12000L, DiggCountParser.parseLabel("1.2万点赞"))
        assertEquals(3567L, DiggCountParser.parseLabel("3567赞"))
        assertEquals(120000000L, DiggCountParser.parseLabel("1.2亿点赞"))
        assertEquals(0L, DiggCountParser.parseLabel("点赞"))
    }
}
