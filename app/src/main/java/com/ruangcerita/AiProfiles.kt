package com.ruangcerita

import org.json.JSONObject

internal class AiProfiles(
    val active: AiProvider = AiProvider.OPENAI,
    val byProvider: Map<AiProvider, AiConfig> = emptyMap(),
) {
    val connection: AiConfig? get() = byProvider[active]

    fun activate(config: AiConfig): AiProfiles = AiProfiles(config.provider, byProvider + (config.provider to config))

    fun encode(): String = JSONObject()
        .put("active", active.name)
        .put("profiles", JSONObject().apply {
            byProvider.forEach { (provider, config) ->
                put(provider.name, JSONObject().put("address", config.address).put("model", config.model)
                    .put("key", config.apiKey))
            }
        })
        .toString()

    companion object {
        fun decode(serialized: String): AiProfiles {
            val root = JSONObject(serialized)
            val profiles = root.optJSONObject("profiles")
            if (profiles == null) return AiProfiles().activate(readProfile(AiProvider.CUSTOM, root))
            val active = AiProvider.entries.firstOrNull { it.name == root.optString("active") } ?: AiProvider.OPENAI
            return AiProfiles(active, AiProvider.entries.mapNotNull { provider ->
                profiles.optJSONObject(provider.name)?.let { provider to readProfile(provider, it) }
            }.toMap())
        }

        private fun readProfile(provider: AiProvider, json: JSONObject): AiConfig =
            AiConfig.validate(json.optString("address"), json.getString("model"), json.getString("key"), provider)
    }
}
