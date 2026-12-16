package com.ruangcerita

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class StoryChatController(
    private val store: StoryStore,
    private val aiSettings: AiSettingsStore,
    private val scope: CoroutineScope,
) {
    private val connection = AiConnection()
    private var storyId by mutableStateOf<Long?>(null)
    private var workingStories by mutableStateOf(setOf<Long>())
    var messages by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    var assistant by mutableStateOf(AssistantSettings())
        private set
    var loading by mutableStateOf(false)
        private set
    var configured by mutableStateOf<Boolean?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var savingSettings by mutableStateOf(false)
        private set
    val sending get() = storyId in workingStories

    fun open(id: Long) {
        if (id == storyId) return
        storyId = id
        messages = emptyList()
        assistant = AssistantSettings()
        error = null
        reload()
    }

    fun closeStory() {
        storyId = null
        messages = emptyList()
        assistant = AssistantSettings()
        loading = false
        error = null
    }

    fun reload() {
        val id = storyId ?: return
        loading = true
        error = null
        store.run({ messages(id) to assistantSettings(id) }) { result ->
            if (storyId != id) return@run
            loading = false
            result.onSuccess { (history, settings) ->
                messages = history
                assistant = settings
            }.onFailure { error = "Riwayat chat dan setelan asisten belum bisa dibuka." }
        }
    }

    fun refreshConnection() {
        configured = null
        scope.launch {
            configured = withContext(Dispatchers.IO) {
                runCatching { aiSettings.read() != null }.getOrDefault(false)
            }
        }
    }

    fun setAssistant(settings: AssistantSettings, onSaved: () -> Unit) {
        val id = storyId ?: return
        if (savingSettings) return
        savingSettings = true
        error = null
        store.run({ saveAssistantSettings(id, settings) }) { result ->
            savingSettings = false
            if (storyId != id) return@run
            result.onSuccess {
                assistant = settings
                onSaved()
            }.onFailure { error = "Setelan asisten gagal disimpan." }
        }
    }

    fun send(chapter: Chapter, text: String, onAccepted: () -> Unit) {
        val id = storyId ?: return
        if (sending || loading || text.isBlank() || configured != true || messages.lastOrNull()?.role == "user") {
            return
        }
        val history = messages
        val context = assistantContext(assistant, chapter)
        error = null
        workingStories += id
        store.run({ addUserMessage(id, text, context) }) { result ->
            result.onSuccess { user ->
                if (storyId == id) {
                    messages = history + user
                    onAccepted()
                }
                request(id, history, user, chapter)
            }.onFailure {
                workingStories -= id
                if (storyId == id) error = "Pesan belum tersimpan. Coba kirim lagi."
            }
        }
    }

    fun retry(chapter: Chapter) {
        val id = storyId ?: return
        val user = messages.lastOrNull()?.takeIf { it.role == "user" } ?: return
        if (sending || loading || configured != true) return
        val history = messages.dropLast(1)
        workingStories += id
        request(id, history, user, chapter)
    }

    fun discard() {
        val id = storyId ?: return
        val user = messages.lastOrNull()?.takeIf { it.role == "user" } ?: return
        if (sending || loading) return
        workingStories += id
        store.run({ discardMessage(id, user.id) }) { result ->
            workingStories -= id
            if (storyId != id) return@run
            result.onSuccess { messages = messages.dropLast(1) }
                .onFailure { error = "Pesan gagal dibuang." }
        }
    }

    private fun request(id: Long, history: List<ChatMessage>, user: ChatMessage, chapter: Chapter) {
        val context = user.requestContext ?: assistantContext(assistant, chapter)
        val prompt = listOf(CompletionMessage("system", context)) +
            history.takeLast(16).map { CompletionMessage(it.role, it.body) } +
            CompletionMessage("user", user.body)
        scope.launch {
            var reply: String? = null
            var failure: String? = null
            try {
                reply = withContext(Dispatchers.IO) {
                    val config = aiSettings.read()
                        ?: throw ConnectionFailure("Sambungkan provider di Pengaturan AI.")
                    connection.reply(config, prompt)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (connectionError: ConnectionFailure) {
                failure = connectionError.message
            } catch (_: Exception) {
                failure = "Koneksi tidak tersedia. Periksa Pengaturan AI."
            }
            store.run({
                finishMessage(id, user.id, reply, failure)
                messages(id)
            }) { result ->
                workingStories -= id
                if (storyId != id) return@run
                result.onSuccess { messages = it }
                    .onFailure { error = "Balasan gagal disimpan. Pesan terakhir bisa dicoba lagi." }
            }
        }
    }
}
