package com.ruangcerita

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

internal data class Story(
    val id: Long,
    val title: String,
    val lastChapterId: Long?,
    val changedAt: Long,
    val lastChapterTitle: String?,
    val lastChapterNumber: Int?,
)

internal data class Chapter(val id: Long, val number: Int, val title: String, val body: String, val cursor: Int? = null)

internal class StoryStore(context: Context, databaseName: String = "ruang-cerita.db") :
    SQLiteOpenHelper(context.applicationContext, databaseName, null, 2) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE stories (
                id INTEGER PRIMARY KEY, title TEXT NOT NULL,
                last_chapter INTEGER, changed_at INTEGER NOT NULL, opened_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE chapters (
                id INTEGER PRIMARY KEY,
                story_id INTEGER NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
                position INTEGER NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL,
                UNIQUE(story_id, position)
            )
            """.trimIndent(),
        )
        addChatStorage(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion == 1 && newVersion == 2) addChatStorage(db)
        else error("Tidak ada migrasi dari versi $oldVersion ke $newVersion.")
    }

    private fun addChatStorage(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE stories ADD COLUMN assistant_preset TEXT NOT NULL DEFAULT 'DEFAULT'")
        db.execSQL("ALTER TABLE stories ADD COLUMN assistant_instructions TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE chapters ADD COLUMN cursor_position INTEGER")
        db.execSQL(
            """
            CREATE TABLE story_messages (
                id INTEGER PRIMARY KEY,
                story_id INTEGER NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
                role TEXT NOT NULL CHECK (role IN ('user', 'assistant')),
                body TEXT NOT NULL, request_context TEXT, error TEXT
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX story_messages_story_id ON story_messages(story_id, id)")
    }

    fun stories(): List<Story> = readableDatabase.rawQuery(
        """
        SELECT s.id, s.title, s.last_chapter, s.changed_at, c.title, c.position
        FROM stories s LEFT JOIN chapters c ON c.id = s.last_chapter
        ORDER BY s.opened_at DESC, s.id DESC
        """.trimIndent(),
        null,
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(Story(
                    cursor.getLong(0), cursor.getString(1),
                    if (cursor.isNull(2)) null else cursor.getLong(2), cursor.getLong(3),
                    cursor.getString(4), if (cursor.isNull(5)) null else cursor.getInt(5),
                ))
            }
        }
    }

    fun createStory(title: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = insertStory(db, title)
            val chapterId = insertChapter(db, id, 1, "Bab 1")
            updateStory(id, lastChapterId = chapterId)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun deleteStory(storyId: Long) {
        check(writableDatabase.delete("stories", "id = ?", arrayOf(storyId.toString())) == 1)
    }

    fun backup(storyId: Long): StoryBackup {
        val story = stories().first { it.id == storyId }
        val source = chapters(storyId)
        return StoryBackup(
            story.title, source.map { BackupChapter(it.title, it.body, it.cursor) },
            source.indexOfFirst { it.id == story.lastChapterId }.coerceAtLeast(0),
            messages(storyId).map { CompletionMessage(it.role, it.body) },
            assistantSettings(storyId),
        )
    }

    fun restore(backup: StoryBackup): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val usedTitles = stories().mapTo(hashSetOf()) { it.title }
            var title = backup.title
            var copy = 1
            while (title in usedTitles) {
                title = "${backup.title} (${if (copy == 1) "salinan" else "salinan $copy"})"
                copy++
            }
            val storyId = insertStory(db, title)
            val ids = backup.chapters.mapIndexed { index, chapter ->
                insertChapter(db, storyId, index + 1, chapter.title, chapter.body, chapter.cursor)
            }
            updateStory(storyId, lastChapterId = ids[backup.activeChapter])
            saveAssistantSettings(storyId, backup.assistant)
            backup.messages.forEach { insertMessage(db, storyId, it.role, it.body) }
            db.setTransactionSuccessful()
            return storyId
        } finally {
            db.endTransaction()
        }
    }

    fun addChapter(storyId: Long, title: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val number = db.rawQuery(
                "SELECT COALESCE(MAX(position), 0) + 1 FROM chapters WHERE story_id = ?",
                arrayOf(storyId.toString()),
            ).use { it.moveToFirst(); it.getInt(0) }
            val id = insertChapter(db, storyId, number, title)
            updateStory(storyId, lastChapterId = id)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun updateStory(storyId: Long, lastChapterId: Long? = null) {
        val values = ContentValues().apply {
            put("changed_at", System.currentTimeMillis())
            if (lastChapterId != null) put("last_chapter", lastChapterId)
        }
        check(writableDatabase.update("stories", values, "id = ?", arrayOf(storyId.toString())) == 1)
    }

    fun openStory(storyId: Long, lastChapterId: Long? = null) {
        val values = ContentValues().apply {
            put("opened_at", System.currentTimeMillis())
            if (lastChapterId != null) put("last_chapter", lastChapterId)
        }
        check(writableDatabase.update("stories", values, "id = ?", arrayOf(storyId.toString())) == 1)
    }

    fun saveChapter(storyId: Long, chapterId: Long, title: String? = null, body: String? = null, cursor: Int? = null) {
        val db = writableDatabase
        val values = ContentValues().apply {
            if (title != null) put("title", title)
            if (body != null) put("body", body)
            if (cursor != null) put("cursor_position", cursor)
        }
        db.beginTransaction()
        try {
            check(db.update("chapters", values, "id = ? AND story_id = ?",
                arrayOf(chapterId.toString(), storyId.toString())) == 1)
            if (title != null || body != null) updateStory(storyId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun chapters(storyId: Long): List<Chapter> = readableDatabase.rawQuery(
        "SELECT id, position, title, body, cursor_position FROM chapters WHERE story_id = ? ORDER BY position",
        arrayOf(storyId.toString()),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(Chapter(cursor.getLong(0), cursor.getInt(1), cursor.getString(2), cursor.getString(3),
                    if (cursor.isNull(4)) null else cursor.getInt(4)))
            }
        }
    }

    fun assistantSettings(storyId: Long): AssistantSettings = readableDatabase.rawQuery(
        "SELECT assistant_preset, assistant_instructions FROM stories WHERE id = ?", arrayOf(storyId.toString()),
    ).use { cursor ->
        check(cursor.moveToFirst())
        val preset = AssistantPreset.entries.firstOrNull { it.name == cursor.getString(0) } ?: AssistantPreset.DEFAULT
        AssistantSettings(preset, cursor.getString(1))
    }

    fun saveAssistantSettings(storyId: Long, settings: AssistantSettings) {
        val values = ContentValues().apply {
            put("assistant_preset", settings.preset.name)
            put("assistant_instructions", settings.instructions)
        }
        check(writableDatabase.update("stories", values, "id = ?", arrayOf(storyId.toString())) == 1)
    }

    fun messages(storyId: Long): List<ChatMessage> = readableDatabase.rawQuery(
        "SELECT id, role, body, request_context, error FROM story_messages WHERE story_id = ? ORDER BY id",
        arrayOf(storyId.toString()),
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(ChatMessage(cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getString(4)))
            }
        }
    }

    fun addUserMessage(storyId: Long, text: String, requestContext: String): ChatMessage {
        val id = insertMessage(writableDatabase, storyId, "user", text, requestContext)
        return ChatMessage(id, "user", text, requestContext)
    }

    fun finishMessage(storyId: Long, userId: Long, reply: String?, error: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val update = ContentValues().apply { put("error", error) }
            check(db.update("story_messages", update, "id = ? AND story_id = ? AND role = 'user'",
                arrayOf(userId.toString(), storyId.toString())) == 1)
            if (reply != null) insertMessage(db, storyId, "assistant", reply)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun discardMessage(storyId: Long, userId: Long) {
        check(writableDatabase.delete("story_messages", "id = ? AND story_id = ? AND role = 'user'",
            arrayOf(userId.toString(), storyId.toString())) == 1)
    }

    private fun insertMessage(db: SQLiteDatabase, storyId: Long, role: String, body: String, context: String? = null): Long =
        db.insertOrThrow("story_messages", null, ContentValues().apply {
            put("story_id", storyId)
            put("role", role)
            put("body", body)
            put("request_context", context)
        })

    fun <T> run(operation: StoryStore.() -> T, onResult: (Result<T>) -> Unit) {
        worker.execute {
            val result = runCatching { operation() }
            main.post { onResult(result) }
        }
    }

    private fun insertStory(db: SQLiteDatabase, title: String): Long =
        db.insertOrThrow("stories", null, ContentValues().apply {
            val now = System.currentTimeMillis()
            put("title", title)
            put("changed_at", now)
            put("opened_at", now)
        })

    private fun insertChapter(
        db: SQLiteDatabase, storyId: Long, number: Int, title: String, body: String = "", cursor: Int? = null,
    ): Long =
        db.insertOrThrow("chapters", null, ContentValues().apply {
            put("story_id", storyId)
            put("position", number)
            put("title", title)
            put("body", body)
            put("cursor_position", cursor)
        })

    private companion object {
        val worker = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
    }
}
