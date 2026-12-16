package com.ruangcerita

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal data class BackupChapter(val title: String, val body: String, val cursor: Int?)
internal data class StoryBackup(
    val title: String,
    val chapters: List<BackupChapter>,
    val activeChapter: Int,
    val messages: List<CompletionMessage>,
    val assistant: AssistantSettings,
)

internal object StoryBackupFormat {
    private const val format = "ruang-cerita.story"
    private const val version = 1
    private const val sizeLimit = 16 * 1024 * 1024
    private const val fieldLimit = 1024 * 1024

    fun read(input: InputStream): StoryBackup {
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(data.size() + count <= sizeLimit) { "File cadangan melebihi 16 MB." }
            data.write(buffer, 0, count)
        }
        return decode(data.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
    }

    fun encode(backup: StoryBackup): ByteArray {
        validate(backup)
        val root = JSONObject()
            .put("format", format)
            .put("version", version)
            .put("title", backup.title)
            .put("activeChapter", backup.activeChapter)
            .put("chapters", JSONArray().apply {
                backup.chapters.forEach {
                    put(JSONObject().put("title", it.title).put("body", it.body)
                        .put("cursor", it.cursor ?: JSONObject.NULL))
                }
            })
            .put("chat", JSONArray().apply {
                backup.messages.forEach { put(JSONObject().put("role", it.role).put("body", it.body)) }
            })
            .put("assistant", JSONObject().put("preset", backup.assistant.preset.name)
                .put("instructions", backup.assistant.instructions))
        return root.toString().encodeToByteArray().also {
            require(it.size <= sizeLimit) { "File cadangan melebihi 16 MB." }
        }
    }

    private fun decode(text: String): StoryBackup {
        val tokenizer = org.json.JSONTokener(text)
        val root = tokenizer.nextValue() as? JSONObject ?: error("File cadangan tidak valid.")
        require(tokenizer.nextClean() == '\u0000')
        require(root.text("format") == format)
        require(root.integer("version") == version) { "Versi file cadangan tidak didukung." }
        val chapters = root.getJSONArray("chapters")
        val messages = root.getJSONArray("chat")
        val assistant = root.getJSONObject("assistant")
        val preset = AssistantPreset.valueOf(assistant.text("preset"))
        return StoryBackup(
            root.text("title"),
            List(chapters.length()) { index ->
                val chapter = chapters.getJSONObject(index)
                BackupChapter(chapter.text("title"), chapter.text("body"),
                    if (chapter.isNull("cursor")) null else chapter.integer("cursor"))
            },
            root.integer("activeChapter"),
            List(messages.length()) { index ->
                val item = messages.getJSONObject(index)
                CompletionMessage(item.text("role"), item.text("body"))
            },
            AssistantSettings(preset, assistant.text("instructions")),
        ).also(::validate)
    }

    private fun validate(backup: StoryBackup) {
        require(backup.title.isNotBlank())
        require(backup.activeChapter in backup.chapters.indices)
        backup.title.checkSize()
        backup.chapters.forEach {
            require(it.title.isNotBlank() && (it.cursor == null || it.cursor in 0..it.body.length))
            it.title.checkSize()
            it.body.checkSize()
        }
        backup.messages.forEachIndexed { index, item ->
            require(item.role == if (index % 2 == 0) "user" else "assistant")
            require(item.body.isNotBlank())
            item.body.checkSize()
        }
        backup.assistant.instructions.checkSize()
    }

    private fun String.checkSize() {
        require(length <= fieldLimit && encodeToByteArray().size <= fieldLimit) {
            "Ada bagian cerita yang melebihi 1 MB."
        }
    }

    private fun JSONObject.text(name: String): String = get(name) as? String ?: error("Isi cadangan tidak valid.")

    private fun JSONObject.integer(name: String): Int {
        val value = get(name)
        require(value is Int || value is Long && value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())
        return (value as Number).toInt()
    }
}
