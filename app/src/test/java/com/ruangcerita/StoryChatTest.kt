package com.ruangcerita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryChatTest {
    @Test
    fun replyRemovesCommonMarkdownMarkersWhileKeepingDialogueAndSceneBreaks() {
        val reply = """
            ## Pembuka
            **Rani** bertanya, "Kamu yakin?"
            * Jawab dengan _pelan_.
            + Tunggu sebentar.
            ---
            Nilainya 3 * 4 dan kodenya bab_1.
        """.trimIndent()
        assertEquals(
            """
                Pembuka
                Rani bertanya, "Kamu yakin?"
                - Jawab dengan pelan.
                - Tunggu sebentar.
                ---
                Nilainya 3 * 4 dan kodenya bab_1.
            """.trimIndent(),
            readableAssistantReply(reply),
        )
    }

    @Test
    fun excerptUsesLocalTextAndProjectInstructions() {
        val before = "Jauh dari kursor " + "a".repeat(650) + "Halo "
        val chapter = Chapter(4, 2, "Undangan", before + "Rani" + "b".repeat(650), before.length)
        val window = manuscriptWindow(chapter)
        assertTrue(window.before.endsWith("Halo "))
        assertTrue(window.after.startsWith("Rani"))
        assertEquals(1200, window.excerpt.length)
        val context = assistantContext(AssistantSettings(AssistantPreset.ROMANCE, "Gunakan dialog pendek"), chapter)
        assertTrue(context.contains("Gunakan dialog pendek"))
        assertTrue(context.contains("perasaan antartokoh"))
        assertTrue(context.contains("Halo Rani"))
        assertFalse(context.contains("Jauh dari kursor"))
    }

    @Test
    fun insertionAddsOnlyChosenTextWithoutReplacingAdjacentWords() {
        val chapter = Chapter(4, 2, "Undangan", "Rani. Dimas.", 6)
        val inserted = insertAtCursor(chapter, "Halo! ")
        assertEquals("Rani. Halo! Dimas.", inserted.body)
        assertEquals(12, inserted.cursor)
        assertEquals("Rani. Dimas.OK", insertAtCursor(chapter.copy(cursor = null), "OK").body)
    }

    @Test
    fun emptyManuscriptStillProducesWritingInstructions() {
        val chapter = Chapter(4, 1, "Bab 1", "")
        assertEquals("", manuscriptWindow(chapter).excerpt)
        assertFalse(assistantContext(AssistantSettings(), chapter).contains("Cuplikan"))
    }
}
