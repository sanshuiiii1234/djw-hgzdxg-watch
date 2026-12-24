// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

import com.duanjuwu.watch.data.SwipeCard
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTasteClientTest {

    private val client = AgentTasteClient()

    @Test
    fun `falls back to minimal chat when models endpoint missing`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(200).setBody("{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}"))
            val settings = AgentTasteSettings(
                presetId = "zhipu_flash", // 该预设不跳过 /models，用于验证 404 回退
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test",
                model = "glm-4-flash",
            )
            val result = client.testConnection(settings)
            assertTrue(result, result.startsWith("✓"))
            assertEquals(2, server.requestCount)
            assertEquals("/v1/models", server.takeRequest().path)
            assertEquals("/v1/chat/completions", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `refresh profile parses json content`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                "{\"choices\":[{\"message\":{\"content\":\"{\\\"likes\\\":[\\\"女主复仇\\\"],\\\"summary\\\":\\\"爱爽剧\\\"}\"}}]}",
            ))
            val settings = AgentTasteSettings(
                presetId = "deepseek",
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test",
                model = "deepseek-flash",
            )
            val digest = BehaviorDigest(
                positives = listOf(BehaviorSample("复仇剧", listOf("都市"), 2f, "收藏")),
                fingerprint = "fp",
            )
            val profile = client.refreshProfile(digest, settings)
            assertEquals("爱爽剧", profile?.summary)
            assertEquals(listOf("女主复仇"), profile?.likes)
            val body = server.takeRequest().body.readUtf8()
            assertTrue("deepseek 应关闭 thinking", body.contains("\"thinking\""))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `score cards returns empty on malformed response`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("not json at all"))
            val settings = AgentTasteSettings(
                presetId = "zhipu_flash",
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test",
                model = "glm-4-flash",
            )
            val scores = client.scoreCards(
                AgentTasteProfile(summary = "爱爽剧"),
                listOf(SwipeCard("a")),
                settings,
            )
            assertTrue(scores.isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `built-in channel sends no auth header and posts to relay endpoint`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                "{\"choices\":[{\"message\":{\"content\":\"{\\\"likes\\\":[\\\"复仇\\\"],\\\"summary\\\":\\\"爱爽剧\\\"}\"}}]}",
            ))
            val settings = AgentTasteSettings(
                enabled = true,
                presetId = "agnes_relay",
                model = "agnes-3.0-flash",
                relayUrl = server.url("/agnes/v1/chat/completions").toString(),
            )
            val digest = BehaviorDigest(
                positives = listOf(BehaviorSample("复仇剧", listOf("都市"), 2f, "收藏")),
                fingerprint = "fp",
            )
            val profile = client.refreshProfile(digest, settings)
            assertEquals("爱爽剧", profile?.summary)
            val req = server.takeRequest()
            assertEquals("/agnes/v1/chat/completions", req.path)
            assertTrue("内置通道不应发送 Authorization", req.getHeader("Authorization") == null)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `built-in channel test connection reports missing relay url`() {
        val msg = client.testConnection(
            AgentTasteSettings(enabled = true, presetId = "agnes_relay", relayUrl = ""),
        )
        assertTrue(msg.startsWith("✗"))
    }

    @Test
    fun `confirm profile sends user draft text and marks confirmed`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                "{\"choices\":[{\"message\":{\"content\":\"{\\\"likes\\\":[\\\"重生复仇\\\"],\\\"dislikes\\\":[\\\"甜宠\\\"],\\\"rules\\\":[\\\"复仇优先\\\"],\\\"summary\\\":\\\"只看复仇\\\"}\"}}]}",
            ))
            val settings = AgentTasteSettings(
                presetId = "zhipu_flash",
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test",
                model = "glm-4-flash",
            )
            val draft = "口味总结：只看重生复仇\n偏爱：\n- 重生复仇\n雷区：\n- 甜宠"
            val profile = client.confirmProfile(draft, settings)!!
            assertEquals("只看复仇", profile.summary)
            assertEquals(listOf("重生复仇"), profile.likes)
            assertEquals(listOf("甜宠"), profile.dislikes)
            assertTrue(profile.confirmed)
            assertEquals(draft, profile.draftText)
            val body = server.takeRequest().body.readUtf8()
            assertTrue("审核文本应完整发给 AI 分析", body.contains("只看重生复仇"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `error message never leaks response body`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(400).setBody("SECRET_KEY_OR_PROMPT_LEAK"))
            server.enqueue(MockResponse().setResponseCode(400).setBody("SECRET_KEY_OR_PROMPT_LEAK"))
            val settings = AgentTasteSettings(
                presetId = "zhipu_flash",
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test",
                model = "glm-4-flash",
            )
            val digest = BehaviorDigest(
                positives = listOf(BehaviorSample("剧", emptyList(), 1f, "点赞")),
                fingerprint = "fp",
            )
            // 画像请求失败安全降级为 null，不抛出、不泄漏响应原文
            assertEquals(null, client.refreshProfile(digest, settings))
            // 失败原因可被设置页读取，同样不含响应原文
            assertTrue("应记录失败原因", client.lastError.isNotBlank())
            assertFalseContains(client.lastError, "SECRET_KEY_OR_PROMPT_LEAK")
            // 测试连接的状态码文案也不含响应原文
            val msg = client.testConnection(settings)
            assertFalseContains(msg, "SECRET_KEY_OR_PROMPT_LEAK")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `last error cleared on successful profile`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(400).setBody("err"))
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                "{\"choices\":[{\"message\":{\"content\":\"{\\\"likes\\\":[\\\"复仇\\\"],\\\"summary\\\":\\\"爱爽剧\\\"}\"}}]}",
            ))
            val settings = AgentTasteSettings(
                presetId = "zhipu_flash",
                baseUrl = server.url("/v1").toString(),
                apiKey = "sk-test",
                model = "glm-4-flash",
            )
            val digest = BehaviorDigest(
                positives = listOf(BehaviorSample("复仇剧", listOf("都市"), 2f, "收藏")),
                fingerprint = "fp",
            )
            assertEquals(null, client.refreshProfile(digest, settings))
            assertTrue(client.lastError.isNotBlank())
            assertEquals("爱爽剧", client.refreshProfile(digest, settings)?.summary)
            assertEquals("", client.lastError)
        } finally {
            server.shutdown()
        }
    }

    private fun assertFalseContains(text: String, needle: String) {
        assertTrue("不应包含响应原文：$needle", !text.contains(needle))
    }
}
