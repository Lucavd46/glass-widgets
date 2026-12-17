package com.glass.widgets.feature.jarvis

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class JarvisAiTest {
    private lateinit var server: MockWebServer
    private val ai = JarvisAi(OkHttpClient())

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { runCatching { server.shutdown() } }

    private fun base() = server.url("/").toString().trimEnd('/')

    @Test fun notConfiguredSendsNothing() = runTest {
        assertEquals(AiResult.NotConfigured, ai.ask(AiConfig(AiProvider.NONE, "", ""), "k", "q"))
        assertEquals(AiResult.NotConfigured, ai.ask(AiConfig(AiProvider.ANTHROPIC, base(), "m"), null, "q"))
        assertEquals(0, server.requestCount)
    }

    @Test fun anthropicMessagesApi() = runTest {
        server.enqueue(MockResponse().setBody("""{"id":"msg_1","type":"message","role":"assistant","content":[{"type":"text","text":"Paris."}],"stop_reason":"end_turn"}"""))
        val r = ai.ask(AiConfig(AiProvider.ANTHROPIC, base(), "claude-sonnet-5-5"), " cle ", "Capitale de la France ?")
        assertEquals(AiResult.Answer("Paris."), r)
        val req = server.takeRequest()
        assertEquals("/v1/messages", req.path)
        assertEquals("cle", req.getHeader("x-api-key"))
        assertEquals("2023-06-01", req.getHeader("anthropic-version"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"model\":\"claude-sonnet-5-5\"") && body.contains("Capitale de la France ?"))
    }

    @Test fun openAiCompatible() = runTest {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Quarante-deux."}}]}"""))
        val r = ai.ask(AiConfig(AiProvider.OPENAI, base() + "/v1/", "mon-modele"), "k", "Sens de la vie ?")
        assertEquals(AiResult.Answer("Quarante-deux."), r)
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer k", req.getHeader("Authorization"))
    }

    @Test fun errors() = runTest {
        val cfg = AiConfig(AiProvider.OPENAI, base(), "m")
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        assertEquals(AiResult.InvalidKey, ai.ask(cfg, "k", "q"))
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"message":"surcharge"}}"""))
        val e = ai.ask(cfg, "k", "q")
        assertTrue(e is AiResult.Error && e.message.contains("500") && e.message.contains("surcharge"))
        server.enqueue(MockResponse().setBody("pas du json"))
        assertTrue(ai.ask(cfg, "k", "q") is AiResult.Error)
        server.shutdown()
        assertEquals(AiResult.Offline, ai.ask(cfg, "k", "q"))
        assertTrue(ai.ask(AiConfig(AiProvider.OPENAI, "pas une url", "m"), "k", "q") is AiResult.Error)
    }
}
