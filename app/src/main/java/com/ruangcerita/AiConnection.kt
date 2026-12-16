package com.ruangcerita

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

internal class AiConnection(transport: OkHttpClient = OkHttpClient()) {
    private val client = transport.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(90, TimeUnit.SECONDS)
        .readTimeout(85, TimeUnit.SECONDS)
        .build()

    fun test(config: AiConfig): String =
        complete(config, listOf(CompletionMessage("user", "Balas hanya dengan kata OK.")), probe = true)

    fun reply(config: AiConfig, messages: List<CompletionMessage>): String = complete(config, messages)

    private fun complete(config: AiConfig, messages: List<CompletionMessage>, probe: Boolean = false): String {
        val openRouter = config.url.host in openRouterHosts
        val dahl = config.url.host == "inference.dahl.global"
        val payload = payload(config, messages, probe)
        if (config.provider == AiProvider.CUSTOM && (openRouter || dahl)) {
            payload.put("max_tokens", if (probe) 128 else 1024)
        }
        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val builder = Request.Builder().url(config.url).post(body)
        when (config.provider) {
            AiProvider.OPENAI, AiProvider.CUSTOM -> builder.header("Authorization", "Bearer ${config.apiKey}")
            AiProvider.CLAUDE -> builder.header("x-api-key", config.apiKey).header("anthropic-version", "2026-10-21")
            AiProvider.GEMINI -> builder.header("x-goog-api-key", config.apiKey)
        }

        try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val error = if (response.code in setOf(400, 402, 403, 404, 422)) {
                        runCatching {
                            JSONObject(response.peekBody(16_384).string())
                                .optJSONObject("error")
                        }.getOrNull()
                    } else null
                    throw ConnectionFailure(httpError(response.code, error, config.provider, openRouter, dahl))
                }
                val message = replyText(config.provider, JSONObject(response.peekBody(262_144).string()))
                return message?.takeIf(String::isNotBlank)
                    ?.let { if (config.apiKey.length >= 8) it.replace(config.apiKey, "••••") else it }
                    ?.let { if (probe) it.take(120) else it }
                    ?: throw ConnectionFailure("Model merespons, tetapi tidak mengirim balasan teks.")
            }
        } catch (_: JSONException) {
            val format = if (config.provider == AiProvider.CUSTOM) "OpenAI Chat Completions" else config.provider.modelLabel
            throw ConnectionFailure("Respons endpoint tidak sesuai format $format.")
        } catch (_: UnknownHostException) {
            throw ConnectionFailure("Alamat server tidak ditemukan. Periksa alamat dan koneksi internet.")
        } catch (failure: SSLException) {
            throw ConnectionFailure("Sertifikat HTTPS server tidak dapat diverifikasi.", failure)
        } catch (_: InterruptedIOException) {
            throw ConnectionFailure("Koneksi melebihi batas waktu. Coba lagi.")
        } catch (_: IOException) {
            throw ConnectionFailure("Gagal tersambung. Periksa internet dan alamat endpoint.")
        }
    }

    private fun payload(config: AiConfig, messages: List<CompletionMessage>, probe: Boolean): JSONObject {
        val system = messages.filter { it.role == "system" }.joinToString("\n\n") { it.body }
        val turns = messages.filter { it.role != "system" }
        return when (config.provider) {
            AiProvider.OPENAI, AiProvider.CUSTOM -> JSONObject()
                .put("model", config.model)
                .put("messages", chatMessages(messages))
                .put("stream", false)
                .apply {
                    if (config.provider == AiProvider.OPENAI) put("max_completion_tokens", if (probe) 512 else 2048)
                }
            AiProvider.CLAUDE -> JSONObject()
                .put("model", config.model)
                .put("messages", chatMessages(turns))
                .put("max_tokens", if (probe) 128 else 2048)
                .apply { if (system.isNotBlank()) put("system", system) }
            AiProvider.GEMINI -> JSONObject()
                .put("contents", JSONArray().apply {
                    turns.forEach {
                        val role = if (it.role == "assistant") "model" else "user"
                        put(geminiContent(it.body).put("role", role))
                    }
                })
                .put("generationConfig", JSONObject().put("maxOutputTokens", if (probe) 512 else 2048))
                .apply { if (system.isNotBlank()) put("systemInstruction", geminiContent(system)) }
        }
    }

    private fun chatMessages(messages: List<CompletionMessage>): JSONArray = JSONArray().apply {
        messages.forEach { put(JSONObject().put("role", it.role).put("content", it.body)) }
    }

    private fun geminiContent(text: String) = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun replyText(provider: AiProvider, result: JSONObject): String? = when (provider) {
        AiProvider.OPENAI, AiProvider.CUSTOM -> result.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.opt("content") as? String
        AiProvider.CLAUDE -> joinParts(result.optJSONArray("content")) { it.optString("type") == "text" }
        AiProvider.GEMINI -> joinParts(result.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")) { !it.optBoolean("thought") }
    }

    private fun joinParts(parts: JSONArray?, visible: (JSONObject) -> Boolean): String = buildString {
        if (parts != null) for (index in 0 until parts.length()) {
            val part = parts.optJSONObject(index) ?: continue
            if (visible(part)) (part.opt("text") as? String)?.let { append(it) }
        }
    }

    private fun httpError(
        status: Int, error: JSONObject?, provider: AiProvider, openRouter: Boolean, dahl: Boolean,
    ): String = when {
        status in 300..399 -> "Endpoint mengalihkan permintaan. Masukkan alamat tujuan HTTPS secara langsung."
        status == 401 -> "API key ditolak (401). Periksa key dari provider."
        status == 400 && provider == AiProvider.GEMINI && hasErrorReason(error, "API_KEY_INVALID") ->
            "API key Gemini ditolak (400). Periksa key dari Google AI Studio."
        status == 402 || status == 403 -> {
            val metadata = error?.optJSONObject("metadata")
            when {
                openRouter && (metadata?.optString("limit_source") == "openrouter_in_flight_budget" ||
                    metadata?.optString("reason") == "in_flight_budget_exhausted") ->
                    "Anggaran permintaan bersamaan sedang penuh. Tunggu permintaan lain selesai lalu coba lagi."
                openRouter && metadata?.optString("limit_source") == "openrouter_key_limit" ->
                    "Permintaan melewati batas kredit API key (HTTP $status). Periksa batas key dan ID model."
                status == 402 && openRouter ->
                    "OpenRouter menolak permintaan karena kredit (402). Kalau memakai model gratis, periksa akhiran :free atau gunakan openrouter/free."
                status == 402 && dahl ->
                    "Token pada API key Dahl belum mencukupi (402). Cek saldo key dan alokasikan token dari pool akun jika masih tersedia."
                status == 402 ->
                    "Provider menolak permintaan karena saldo atau akses model (402). Cocokkan provider, akun, dan ID model."
                else -> "Akses ditolak (403). Periksa izin API key dan model."
            }
        }
        error?.optString("code") in setOf("model_not_found", "invalid_model") -> "Model tidak ditemukan atau tidak tersedia."
        status == 404 -> "Endpoint atau model tidak ditemukan (404). Periksa alamat dasar API dan ID model."
        status == 429 -> "Batas permintaan atau kuota provider tercapai (429)."
        status >= 500 -> "Server provider bermasalah (HTTP $status). Coba lagi nanti."
        else -> "Provider menolak permintaan (HTTP $status). Periksa alamat dan model."
    }

    private fun hasErrorReason(error: JSONObject?, reason: String): Boolean {
        val details = error?.optJSONArray("details") ?: return false
        return (0 until details.length()).any { details.optJSONObject(it)?.optString("reason") == reason }
    }

    private companion object {
        val openRouterHosts = setOf("openrouter.ai", "eu.openrouter.ai", "us.openrouter.ai")
    }
}

internal class ConnectionFailure(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
