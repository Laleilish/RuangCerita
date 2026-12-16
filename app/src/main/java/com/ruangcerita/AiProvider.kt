package com.ruangcerita

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal enum class AiProvider(val label: String, val modelLabel: String, val suggestedModels: List<String>) {
    OPENAI("OpenAI", "OpenAI", listOf("gpt-4.1-mini", "gpt-4.1")),
    CLAUDE("Claude (Anthropic)", "Claude", listOf("claude-sonnet-4-6", "claude-haiku-4-5")),
    GEMINI("Google (Gemini)", "Gemini", listOf("gemini-3.5-flash-lite", "gemini-3.8-flash")),
    CUSTOM("Provider kustom", "", emptyList()),
}

internal class AiConfig private constructor(
    val provider: AiProvider,
    val address: String,
    val url: HttpUrl,
    val model: String,
    val apiKey: String,
) {
    companion object {
        fun validate(address: String, model: String, apiKey: String, provider: AiProvider = AiProvider.CUSTOM): AiConfig {
            val key = apiKey.trim()
            require(key.isNotEmpty() && key.all { it in '!'..'~' }) { "Masukkan API key yang valid." }
            val rawModel = model.trim()
            val modelId = if (provider == AiProvider.GEMINI) rawModel.removePrefix("models/") else rawModel
            require(modelId.isNotEmpty() && modelId.none(Char::isWhitespace)) { "Masukkan ID model yang valid." }
            val url = when (provider) {
                AiProvider.OPENAI -> "https://api.openai.com/v1/chat/completions".toHttpUrl()
                AiProvider.CLAUDE -> "https://api.anthropic.com/v1/messages".toHttpUrl()
                AiProvider.GEMINI -> {
                    require(modelId.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*"))) { "Masukkan ID model Gemini yang valid." }
                    "https://generativelanguage.googleapis.com/v1beta/models".toHttpUrl().newBuilder()
                        .addPathSegment("$modelId:generateContent").build()
                }
                AiProvider.CUSTOM -> customUrl(address)
            }
            return AiConfig(provider, if (provider == AiProvider.CUSTOM) address.trim() else "", url, modelId, key)
        }

        private fun customUrl(address: String): HttpUrl {
            val url = address.trim().toHttpUrlOrNull()
            require(url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
                url.query == null && url.fragment == null) {
                "Masukkan alamat HTTPS yang valid tanpa parameter atau kredensial."
            }
            val path = url.encodedPath.trimEnd('/')
            return url.newBuilder().encodedPath(if (path.endsWith("/chat/completions")) path
                else "$path/chat/completions").build()
        }
    }
}
