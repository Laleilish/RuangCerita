package com.ruangcerita

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class StoryBackupTest {
    private val story = StoryBackup(
        "Rani & Dimas",
        listOf(BackupChapter("Pembuka", "Rani berkata, \"Halo.\"\n📝", 5), BackupChapter("Akhir", "", null)),
        1,
        listOf(CompletionMessage("user", "Kasih ide"), CompletionMessage("assistant", "Coba pakai dialog.")),
        AssistantSettings(AssistantPreset.COMEDY, "Pakai dialog pendek."),
    )

    @Test
    fun oneFileRoundTripsAllStoryDataAndContainsOnlyStoryFields() {
        val bytes = StoryBackupFormat.encode(story)
        val json = JSONObject(bytes.decodeToString())
        assertEquals(story, StoryBackupFormat.read(bytes.inputStream()))
        assertEquals(setOf("format", "version", "title", "activeChapter", "chapters", "chat", "assistant"),
            json.keys().asSequence().toSet())
        assertFalse(json.toString().contains("apiKey", ignoreCase = true))
    }

    @Test
    fun malformedAndUnknownBackupVersionsAreRejected() {
        val content = StoryBackupFormat.encode(story).decodeToString()
        listOf("teks biasa", content.dropLast(1), "$content {}", content.replace("\"version\":1", "\"version\":2"))
            .forEach { bad ->
                assertThrows(Exception::class.java) { StoryBackupFormat.read(bad.encodeToByteArray().inputStream()) }
            }
    }

    @Test
    fun extraProviderFieldsNeverBecomePartOfTheImportedStory() {
        val document = JSONObject(StoryBackupFormat.encode(story).decodeToString())
            .put("provider", JSONObject().put("key", "should-not-be-imported"))
        val restored = StoryBackupFormat.read(document.toString().encodeToByteArray().inputStream())
        assertEquals(story, restored)
        assertFalse(StoryBackupFormat.encode(restored).decodeToString().contains("should-not-be-imported"))
    }
}
