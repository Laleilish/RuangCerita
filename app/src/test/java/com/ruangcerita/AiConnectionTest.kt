package com.ruangcerita

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class AiConnectionTest {
    @Test
    fun openAiUsesItsOfficialEndpointAndBearerKey() = withServer(routeBuiltIns = true) { server, connection ->
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"Halo OpenAI"}}]}"""))
        val config = AiConfig.validate("https://unused.example", "gpt-4.1-mini", "openai-test", AiProvider.OPENAI)
        assertEquals("api.openai.com", config.url.host)
        assertEquals("Halo OpenAI", connection.reply(config, conversation))
        val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer openai-test", request.getHeader("Authorization"))
        assertEquals(null, request.getHeader("x-goog-api-key"))
        assertEquals("system", JSONObject(request.body.readUtf8()).getJSONArray("messages")
            .getJSONObject(0).getString("role"))
    }

    @Test
    fun claudeUsesMessagesAndJoinsVisibleTextBlocks() = withServer(routeBuiltIns = true) { server, connection ->
        server.enqueue(MockResponse().setBody(
            """{"content":[{"type":"thinking","thinking":"internal"},{"type":"text","text":"Halo "},{"type":"text","text":"Claude"}]}""",
        ))
        val config = AiConfig.validate("", "claude-sonnet-4-6", "claude-test", AiProvider.CLAUDE)
        assertEquals("api.anthropic.com", config.url.host)
        assertEquals("Halo Claude", connection.reply(config, conversation))
        val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("/v1/messages", request.path)
        assertEquals("claude-test", request.getHeader("x-api-key"))
        assertEquals("2026-10-21", request.getHeader("anthropic-version"))
        assertEquals(null, request.getHeader("Authorization"))
        val payload = JSONObject(request.body.readUtf8())
        assertEquals("Arahan cerita", payload.getString("system"))
        assertEquals("assistant", payload.getJSONArray("messages").getJSONObject(1).getString("role"))
        assertTrue(payload.getInt("max_tokens") > 0)
    }

    @Test
    fun geminiUsesModelRoleAndOmitsThoughtParts() = withServer(routeBuiltIns = true) { server, connection ->
        server.enqueue(MockResponse().setBody(
            """{"candidates":[{"content":{"parts":[{"thought":true,"text":"internal"},{"text":"Halo "},{"text":"Gemini"}]}}]}""",
        ))
        val config = AiConfig.validate("", "models/gemini-3.5-flash-lite", "gemini-test", AiProvider.GEMINI)
        assertEquals("generativelanguage.googleapis.com", config.url.host)
        assertEquals("Halo Gemini", connection.reply(config, conversation))
        val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", request.path)
        assertEquals("gemini-test", request.getHeader("x-goog-api-key"))
        assertEquals(null, request.getHeader("Authorization"))
        assertEquals(null, request.getHeader("x-api-key"))
        val payload = JSONObject(request.body.readUtf8())
        assertEquals("Arahan cerita", payload.getJSONObject("systemInstruction")
            .getJSONArray("parts").getJSONObject(0).getString("text"))
        assertEquals("model", payload.getJSONArray("contents").getJSONObject(1).getString("role"))
    }

    @Test
    fun chatSendsContextAndHistoryInOrderAndKeepsFullReply() = withServer { server, connection ->
        val fullReply = "Saran adegan. ".repeat(80)
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",
            org.json.JSONArray().put(JSONObject().put("message", JSONObject().put("content", fullReply)))).toString()))
        val config = AiConfig.validate(loopbackUrl(server, "/v1"), "model", "test-key")
        val messages = listOf(
            CompletionMessage("system", "Arahan proyek dan cuplikan yang relevan"),
            CompletionMessage("user", "Ide awal"),
            CompletionMessage("assistant", "Usulan awal"),
            CompletionMessage("user", "Teruskan"),
        )
        assertEquals(fullReply, connection.reply(config, messages))
        val payload = JSONObject(checkNotNull(server.takeRequest(1, TimeUnit.SECONDS)).body.readUtf8())
        val sent = payload.getJSONArray("messages")
        assertEquals(messages, (0 until sent.length()).map { index ->
            val item = sent.getJSONObject(index)
            CompletionMessage(item.getString("role"), item.getString("content"))
        })
    }

    @Test
    fun postUsesConfiguredPathModelAndBearerKey() = withServer { server, connection ->
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
        val config = AiConfig.validate(loopbackUrl(server, "/gateway/v1/"), "vendor/story-model", "test-key")
        assertEquals("OK", connection.test(config))
        val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("POST", request.method)
        assertEquals("/gateway/v1/chat/completions", request.path)
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
        val payload = JSONObject(request.body.readUtf8())
        assertEquals("vendor/story-model", payload.getString("model"))
        assertFalse(payload.getBoolean("stream"))
        assertFalse(payload.has("max_tokens"))
        assertEquals("user", payload.getJSONArray("messages").getJSONObject(0).getString("role"))
    }

    @Test
    fun openRouterProbeCapsOutputAndDistinguishesItsCreditErrors() = withServer { server, connection ->
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
        server.enqueue(MockResponse().setResponseCode(402).setBody(
            """{"error":{"metadata":{"limit_source":"openrouter_key_limit"}}}""",
        ))
        server.enqueue(MockResponse().setResponseCode(402).setBody(
            """{"error":{"metadata":{"reason":"in_flight_budget_exhausted"}}}""",
        ))
        val config = AiConfig.validate("https://openrouter.ai:${server.port}/api/v1", "openrouter/free", "test-key")
        assertEquals("OK", connection.test(config))
        val payload = JSONObject(checkNotNull(server.takeRequest(1, TimeUnit.SECONDS)).body.readUtf8())
        assertEquals(128, payload.getInt("max_tokens"))
        assertEquals("openrouter/free", payload.getString("model"))
        assertTrue(assertThrows(ConnectionFailure::class.java) { connection.test(config) }
            .message.orEmpty().contains("batas kredit API key"))
        assertTrue(assertThrows(ConnectionFailure::class.java) { connection.test(config) }
            .message.orEmpty().contains("permintaan bersamaan"))
    }

    @Test
    fun dahlProbeCapsOutputAndExplainsKeyAllocation() = withServer { server, connection ->
        server.enqueue(MockResponse().setResponseCode(402).setBody(
            """{"error":{"message":"available tokens exhausted"}}""",
        ))
        val config = AiConfig.validate("https://inference.dahl.global:${server.port}/v1",
            "MiniMaxAI/MiniMax-M2.7", "test-key")
        assertTrue(assertThrows(ConnectionFailure::class.java) { connection.test(config) }
            .message.orEmpty().contains("pool akun"))
        val payload = JSONObject(checkNotNull(server.takeRequest(1, TimeUnit.SECONDS)).body.readUtf8())
        assertEquals(128, payload.getInt("max_tokens"))
        assertEquals("MiniMaxAI/MiniMax-M2.7", payload.getString("model"))
    }

    @Test
    fun fullCompletionUrlDoesNotDuplicatePathAndRedirectIsNotFollowed() = withServer { server, connection ->
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", loopbackUrl(server, "/other")))
        val config = AiConfig.validate(loopbackUrl(server, "/v1/chat/completions/"), "model", "test-key")
        val failure = assertThrows(ConnectionFailure::class.java) { connection.test(config) }
        assertTrue(failure.message.orEmpty().contains("mengalihkan"))
        assertEquals("/v1/chat/completions", server.takeRequest(1, TimeUnit.SECONDS)?.path)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun httpErrorsAndIncompatibleResponsesGiveSafeMessages() = withServer { server, connection ->
        server.enqueue(MockResponse().setResponseCode(401).setBody("Error: test-key"))
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"code":"model_not_found"}}"""))
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setBody("<html>"))
        val config = AiConfig.validate(loopbackUrl(server, "/v1"), "model", "test-key")
        listOf("API key ditolak", "Model tidak ditemukan", "kuota", "tidak sesuai format").forEach { expected ->
            val failure = assertThrows(ConnectionFailure::class.java) { connection.test(config) }
            assertTrue(failure.message.orEmpty().contains(expected))
            assertFalse(failure.message.orEmpty().contains("test-key"))
        }
    }

    @Test
    fun rejectsCleartextAddressesCredentialsAndInvalidInput() {
        listOf("http://example.com/v1", "https://user:pass@example.com/v1", "https://example.com/v1?key=abc")
            .forEach { address ->
                assertThrows(IllegalArgumentException::class.java) {
                    AiConfig.validate(address, "model", "test-key")
                }
            }
        assertThrows(IllegalArgumentException::class.java) {
            AiConfig.validate("https://example.com/v1", "model", "bad\nkey")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiConfig.validate("https://example.com/v1", " ", "test-key")
        }
    }

    private val conversation = listOf(
        CompletionMessage("system", "Arahan cerita"),
        CompletionMessage("user", "Usul?"),
        CompletionMessage("assistant", "Satu ide."),
        CompletionMessage("user", "Lanjutkan."),
    )

    private fun withServer(routeBuiltIns: Boolean = false, block: (MockWebServer, AiConnection) -> Unit) {
        val root = HeldCertificate.Builder().commonName("Ruang Cerita tes").certificateAuthority(0).build()
        val certificate = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1").addSubjectAlternativeName("openrouter.ai")
            .addSubjectAlternativeName("inference.dahl.global").signedBy(root).build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate, root.certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val transport = OkHttpClient.Builder()
                .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        listOf(InetAddress.getByName("127.0.0.1"))
                })
                .apply {
                    if (routeBuiltIns) addInterceptor { chain ->
                        val request = chain.request()
                        val local = loopbackUrl(server, request.url.encodedPath).toHttpUrl()
                        chain.proceed(request.newBuilder().url(local).build())
                    }
                }
                .build()
            block(server, AiConnection(transport))
        }
    }

    private fun loopbackUrl(server: MockWebServer, path: String) = "https://127.0.0.1:${server.port}$path"
}
