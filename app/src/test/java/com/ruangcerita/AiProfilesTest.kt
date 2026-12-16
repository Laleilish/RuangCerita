package com.ruangcerita

import org.junit.Assert.assertEquals
import org.junit.Test

class AiProfilesTest {
    @Test
    fun legacyCustomProfileStaysActiveAndEachProviderRetainsItsOwnCredentials() {
        val original = AiProfiles.decode("""{"address":"https://example.com/v1","model":"dahl-model","key":"old-custom"}""")
        assertEquals(AiProvider.CUSTOM, original.active)
        assertEquals("old-custom", original.connection?.apiKey)
        val updated = original
            .activate(AiConfig.validate("", "gpt-4.1-mini", "openai-test", AiProvider.OPENAI))
            .activate(AiConfig.validate("", "claude-haiku-4-5", "claude-test", AiProvider.CLAUDE))
            .activate(AiConfig.validate("", "gemini-3.5-flash-lite", "gemini-test", AiProvider.GEMINI))
        val restored = AiProfiles.decode(updated.encode())
        assertEquals(AiProvider.GEMINI, restored.active)
        assertEquals("gemini-test", restored.connection?.apiKey)
        assertEquals("openai-test", restored.byProvider[AiProvider.OPENAI]?.apiKey)
        assertEquals("claude-test", restored.byProvider[AiProvider.CLAUDE]?.apiKey)
        val custom = checkNotNull(restored.byProvider[AiProvider.CUSTOM])
        assertEquals("https://example.com/v1/chat/completions", custom.url.toString())
        assertEquals("dahl-model", custom.model)
        assertEquals("old-custom", custom.apiKey)
        assertEquals(AiProvider.CUSTOM, restored.activate(custom).active)
    }
}
