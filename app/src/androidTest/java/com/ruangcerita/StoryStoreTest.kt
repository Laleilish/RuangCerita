package com.ruangcerita

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StoryStoreTest {
    @Test
    fun deletingOneStoryRemovesItsChaptersAndChatOnly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "ruang-cerita-delete-test-${UUID.randomUUID()}.db"
        try {
            StoryStore(context, databaseName).use { store ->
                val keep = store.createStory("Tetap ada")
                val remove = store.createStory("Hapus")
                store.addChapter(remove, "Bab kedua")
                store.addUserMessage(remove, "Pesan yang dihapus", "")
                store.addUserMessage(keep, "Pesan yang disimpan", "")

                store.deleteStory(remove)

                assertEquals(listOf(keep), store.stories().map { it.id })
                assertEquals(emptyList<Chapter>(), store.chapters(remove))
                assertEquals(emptyList<ChatMessage>(), store.messages(remove))
                assertEquals(1, store.chapters(keep).size)
                assertEquals("Pesan yang disimpan", store.messages(keep).single().body)
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun twoChaptersRetainTitlesTextOrderAndActiveChapterAfterReopening() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "ruang-cerita-test-${UUID.randomUUID()}.db"
        try {
            val (story, first, second) = StoryStore(context, databaseName).use { store ->
                val storyId = store.createStory("Cerita uji")
                val firstId = store.chapters(storyId).single().id
                store.saveChapter(storyId, firstId, title = "Pembuka", body = "Baris satu.\nBaris dua.")
                val secondId = store.addChapter(storyId, "Awal")
                store.saveChapter(storyId, secondId, title = "Undangan", body = "Undangan tiba.")
                store.updateStory(storyId, lastChapterId = firstId)
                Triple(storyId, firstId, secondId)
            }

            StoryStore(context, databaseName).use { store ->
                assertEquals(
                    listOf(
                        Chapter(first, 1, "Pembuka", "Baris satu.\nBaris dua."),
                        Chapter(second, 2, "Undangan", "Undangan tiba."),
                    ),
                    store.chapters(story),
                )
                assertEquals(first, store.stories().first { it.id == story }.lastChapterId)
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }
}
