package com.ruangcerita

import android.animation.ValueAnimator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private lateinit var store: StoryStore
    private lateinit var chat: StoryChatController
    private var stories by mutableStateOf<List<Story>>(emptyList())
    private var story by mutableStateOf<Story?>(null)
    private var chapters by mutableStateOf<List<Chapter>>(emptyList())
    private var chapterId by mutableStateOf<Long?>(null)
    private var busy by mutableStateOf(true)
    private var error by mutableStateOf<String?>(null)
    private var pendingSaves by mutableStateOf(0)
    private var failedSaves by mutableStateOf<Map<Long, ChapterEdit>>(emptyMap())

    override fun onCreate(savedInstanceState: Bundle?) {
        val playIntro = savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()
        setTheme(R.style.Theme_RuangCerita)
        super.onCreate(savedInstanceState)
        val transparent = android.graphics.Color.TRANSPARENT
        val bars = if (playIntro) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        enableEdgeToEdge(bars, bars)
        store = StoryStore(this)
        chat = StoryChatController(store, AiSettingsStore(this), lifecycleScope)
        setContent {
            var showIntro by remember { mutableStateOf(playIntro) }
            if (showIntro) {
                LaunchIntro {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = true
                    controller.isAppearanceLightNavigationBars = true
                    showIntro = false
                }
            } else {
                WritingApp(
                    stories = stories,
                    story = story,
                    chapters = chapters,
                    chapter = chapters.find { it.id == chapterId },
                    chat = chat,
                    store = store,
                    busy = busy,
                    error = error,
                    saving = pendingSaves > 0,
                    unsaved = failedSaves.isNotEmpty(),
                    onClearError = { error = null },
                    onOpen = ::openStory,
                    onCreate = ::createStory,
                    onDeleteStory = ::deleteStory,
                    onBack = ::showLibrary,
                    onSelectChapter = ::selectChapter,
                    onAddChapter = ::addChapter,
                    onRenameChapter = ::renameChapter,
                    onEdit = ::editChapter,
                    onRetrySave = { failedSaves.values.toList().forEach(::queueSave) },
                    onReload = ::showLibrary,
                )
            }
        }
        val restoredStory = savedInstanceState?.getLong("story", -1L) ?: -1L
        if (restoredStory >= 0L) openStory(restoredStory) else showLibrary()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        story?.let { outState.putLong("story", it.id) }
    }

    private fun showLibrary() {
        story = null
        chapterId = null
        chapters = emptyList()
        request({ stories() }) { stories = it }
    }

    private fun openStory(id: Long) {
        request({
            this.openStory(id)
            stories().first { it.id == id } to chapters(id)
        }, ::showStory)
    }

    private fun createStory(title: String) {
        request({
            val id = this.createStory(title)
            stories().first { it.id == id } to chapters(id)
        }, ::showStory)
    }

    private fun deleteStory(id: Long, onComplete: (Boolean) -> Unit) {
        if (story?.id != id || busy || pendingSaves > 0 || chat.sending) {
            onComplete(false)
            return
        }
        busy = true
        store.run({ this.deleteStory(id) }) { result ->
            if (isDestroyed) return@run
            busy = false
            if (result.isSuccess) {
                failedSaves = failedSaves.filterValues { it.storyId != id }
                stories = stories.filterNot { it.id == id }
                chat.closeStory()
                showLibrary()
            }
            onComplete(result.isSuccess)
        }
    }

    private fun showStory(result: Pair<Story, List<Chapter>>) {
        story = result.first
        chat.open(result.first.id)
        chapters = result.second.map { stored ->
            failedSaves[stored.id]?.let { stored.copy(body = it.body, cursor = it.cursor) } ?: stored
        }
        chapterId = result.first.lastChapterId ?: chapters.firstOrNull()?.id
    }

    private fun selectChapter(id: Long) {
        val current = story ?: return
        request({ openStory(current.id, id) }) { chapterId = id }
    }

    private fun addChapter(title: String) {
        val current = story ?: return
        request({
            val id = this.addChapter(current.id, title)
            chapters(current.id).first { it.id == id }
        }) { newChapter ->
            chapters = chapters + newChapter
            chapterId = newChapter.id
        }
    }

    private fun renameChapter(id: Long, title: String) {
        val current = story ?: return
        request({ saveChapter(current.id, id, title = title) }) {
            chapters = chapters.map { if (it.id == id) it.copy(title = title) else it }
        }
    }

    private fun editChapter(text: String, cursor: Int) {
        val current = story ?: return
        val id = chapterId ?: return
        val previous = chapters.firstOrNull { it.id == id } ?: return
        if (previous.body == text && previous.cursor == cursor) return
        chapters = chapters.map { if (it.id == id) it.copy(body = text, cursor = cursor) else it }
        if (previous.body != text || id in failedSaves) queueSave(ChapterEdit(current.id, id, text, cursor))
        else store.run({ saveChapter(current.id, id, cursor = cursor) }) {}
    }

    private fun queueSave(edit: ChapterEdit) {
        failedSaves = failedSaves - edit.chapterId
        pendingSaves++
        store.run({ saveChapter(edit.storyId, edit.chapterId, body = edit.body, cursor = edit.cursor) }) { result ->
            if (isDestroyed) return@run
            pendingSaves--
            failedSaves = if (result.isSuccess) failedSaves - edit.chapterId
            else failedSaves + (edit.chapterId to edit)
        }
    }

    private fun <T> request(operation: StoryStore.() -> T, onSuccess: (T) -> Unit) {
        busy = true
        error = null
        store.run(operation) { result ->
            if (isDestroyed) return@run
            busy = false
            result.fold(onSuccess) { error = "Proyek tidak bisa diakses. Coba lagi." }
        }
    }

    private data class ChapterEdit(val storyId: Long, val chapterId: Long, val body: String, val cursor: Int)
}
