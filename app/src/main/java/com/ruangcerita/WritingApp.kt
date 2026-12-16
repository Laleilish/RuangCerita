package com.ruangcerita

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Paper = Color(0xFFFBF9F3)
internal val Cream = Color(0xFFFFFEFA)
internal val Ink = Color(0xFF242C27)
internal val Muted = Color(0xFF526057)
internal val Pine = Color(0xFF174B38)
internal val Sage = Color(0xFFDFECE1)
internal val Stone = Color(0xFFEFEEE5)
internal val Border = Color(0xFFDDDCD2)
@OptIn(ExperimentalTextApi::class)
private val Sans = FontFamily(
    Font(R.font.instrument_sans),
    Font(R.font.instrument_sans, FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)
@OptIn(ExperimentalTextApi::class)
internal val Serif = FontFamily(
    Font(R.font.source_serif),
    Font(R.font.source_serif, FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WritingApp(
    stories: List<Story>,
    story: Story?,
    chapters: List<Chapter>,
    chapter: Chapter?,
    chat: StoryChatController,
    store: StoryStore,
    busy: Boolean,
    error: String?,
    saving: Boolean,
    unsaved: Boolean,
    onClearError: () -> Unit,
    onOpen: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onDeleteStory: (Long, (Boolean) -> Unit) -> Unit,
    onBack: () -> Unit,
    onSelectChapter: (Long) -> Unit,
    onAddChapter: (String) -> Unit,
    onRenameChapter: (Long, String) -> Unit,
    onEdit: (String, Int) -> Unit,
    onRetrySave: () -> Unit,
    onReload: () -> Unit,
) {
    var showChapters by rememberSaveable(story?.id) { mutableStateOf(false) }
    var dialog by rememberSaveable(story?.id) { mutableStateOf<String?>(null) }
    var renameId by rememberSaveable(story?.id) { mutableStateOf<Long?>(null) }
    var showAiSettings by rememberSaveable { mutableStateOf(false) }
    var showChat by rememberSaveable(story?.id) { mutableStateOf(false) }
    var showAssistant by rememberSaveable(story?.id) { mutableStateOf(false) }
    var showProjectMenu by rememberSaveable(story?.id) { mutableStateOf(false) }
    var confirmDelete by rememberSaveable(story?.id) { mutableStateOf(false) }
    var deleting by remember(story?.id) { mutableStateOf(false) }
    var deleteFailed by remember(story?.id) { mutableStateOf(false) }
    var chatDraft by rememberSaveable(story?.id) { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var undoInsertion by remember { mutableStateOf<InsertionUndo?>(null) }
    LaunchedEffect(undoInsertion) {
        val undo = undoInsertion ?: return@LaunchedEffect
        if (story?.id == undo.storyId && chapter != null && chapter.id == undo.after.id && chapter.body == undo.after.body) {
            onEdit(undo.before.body, undo.before.cursor ?: undo.before.body.length)
        }
        undoInsertion = null
    }
    LaunchedEffect(error) {
        if (error != null) {
            val result = snackbar.showSnackbar(error, if (story == null) "Muat ulang" else "Tutup")
            onClearError()
            if (result == SnackbarResult.ActionPerformed && story == null) onReload()
        }
    }
    BackHandler(story != null && dialog == null && !showChapters && !showAiSettings && !showProjectMenu && !confirmDelete) {
        if (showAssistant) {
            if (!chat.savingSettings) showAssistant = false
        } else onBack()
    }
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pine, onPrimary = Cream, background = Paper, onBackground = Ink,
            surface = Paper, onSurface = Ink, surfaceVariant = Sage, outline = Border,
        ),
        typography = Typography(
            bodyLarge = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp),
            labelLarge = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        ),
    ) {
        StoryBackupFlow(store, onLibraryRefresh = onReload, onOpenStory = onOpen) { startImport, confirmExport, backupBusy ->
            Box(Modifier.fillMaxSize().background(Paper).safeDrawingPadding().imePadding()) {
                if (showAiSettings) {
                    AiSettingsScreen(
                        onBack = { showAiSettings = false },
                        onSaved = {
                            showAiSettings = false
                            if (story != null) onBack()
                            scope.launch { snackbar.showSnackbar("Pengaturan AI tersimpan") }
                        },
                    )
                } else if (story == null) {
                    StoryLibrary(stories, busy || backupBusy, onOpen,
                        onSettings = { showAiSettings = true }, onImport = startImport) { dialog = "story" }
                } else if (chapter != null) {
                    when {
                        showAssistant -> AssistantSettingsScreen(story, chat, onBack = { showAssistant = false })
                        showChat -> StoryChatScreen(
                            story, chapter, chat, chatDraft, { chatDraft = it }, onBack,
                            onMenu = { showProjectMenu = true },
                            onAiSettings = { showAiSettings = true },
                            onManuscript = { showChat = false },
                            onInsert = { excerpt ->
                                val changed = insertAtCursor(chapter, excerpt)
                                onEdit(changed.body, checkNotNull(changed.cursor))
                                showChat = false
                                scope.launch {
                                    if (snackbar.showSnackbar("Teks disisipkan", "Urungkan",
                                            withDismissAction = true) == SnackbarResult.ActionPerformed) {
                                        undoInsertion = InsertionUndo(story.id, chapter, changed)
                                    }
                                }
                            },
                        )
                        else -> StoryEditor(
                            story, chapter, saving, unsaved, onBack, onRetrySave,
                            onChapters = { showChapters = true }, onEdit = onEdit,
                            onMenu = { showProjectMenu = true }, onChat = { showChat = true },
                        )
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
            if (showProjectMenu && story != null) {
                ModalBottomSheet(onDismissRequest = { showProjectMenu = false }, containerColor = Paper) {
                    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                        Text("Menu proyek", color = Ink, fontFamily = Serif, fontSize = 27.sp)
                        TextButton(onClick = {
                            showProjectMenu = false
                            showAssistant = true
                        }, enabled = !chat.loading) { Text("Setelan asisten") }
                        TextButton(onClick = {
                            showProjectMenu = false
                            showAiSettings = true
                        }) { Text("Pengaturan AI") }
                        TextButton(onClick = {
                            showProjectMenu = false
                            confirmExport(story)
                        }, enabled = !saving && !unsaved && !backupBusy) { Text("Ekspor cadangan") }
                        HorizontalDivider(color = Border)
                        TextButton(
                            onClick = {
                                showProjectMenu = false
                                deleteFailed = false
                                confirmDelete = true
                            },
                            enabled = !busy && !saving && !chat.sending && !backupBusy,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Hapus cerita") }
                    }
                }
            }
        }
        if (confirmDelete && story != null) {
            val dismiss = { if (!deleting) confirmDelete = false }
            AlertDialog(
                onDismissRequest = dismiss,
                containerColor = Paper,
                titleContentColor = Ink,
                textContentColor = Muted,
                title = { Text("Hapus cerita?", fontFamily = Serif, fontSize = 26.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(story.title, fontWeight = FontWeight.SemiBold)
                        Text("Semua bab, riwayat chat, dan setelan asisten untuk cerita ini akan dihapus permanen dari perangkat.")
                        if (deleteFailed) Text("Cerita gagal dihapus. Coba lagi.", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = dismiss, enabled = !deleting) { Text("Batal") } },
                confirmButton = {
                    Button(
                        onClick = {
                            deleting = true
                            deleteFailed = false
                            onDeleteStory(story.id) { success ->
                                deleting = false
                                if (success) {
                                    confirmDelete = false
                                    scope.launch { snackbar.showSnackbar("Cerita dihapus") }
                                } else deleteFailed = true
                            }
                        },
                        enabled = !deleting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) { Text(if (deleting) "Menghapus…" else "Hapus") }
                },
            )
        }
        if (showChapters && story != null && chapter != null) {
            ModalBottomSheet(
                onDismissRequest = { showChapters = false },
                containerColor = Paper,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            ) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
                    Text("Daftar bab", fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 27.sp)
                    Spacer(Modifier.height(12.dp))
                    Caption(story.title.uppercase(Locale.forLanguageTag("id-ID")))
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(chapters, key = { it.id }) { item ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(if (item.id == chapter.id) Sage else Cream)
                                    .heightIn(min = 58.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    Modifier.weight(1f).heightIn(min = 48.dp)
                                        .clickable(enabled = !busy) {
                                            showChapters = false
                                            onSelectChapter(item.id)
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Caption(item.number.toString().padStart(2, '0'))
                                    Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(enabled = !busy, onClick = {
                                    showChapters = false
                                    renameId = item.id
                                    dialog = "rename"
                                }) {
                                    FigmaIcon(R.raw.figma_edit, 20, "Ubah judul ${item.title}")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineAction("Tutup", Modifier.weight(1f)) { showChapters = false }
                        MainAction("+ Tambah bab", Modifier.weight(1f), !busy) {
                            showChapters = false
                            dialog = "chapter"
                        }
                    }
                }
            }
        }
        dialog?.let { type ->
            val renaming = chapters.firstOrNull { it.id == renameId }
            val title = when (type) {
                "story" -> "Cerita baru"
                "chapter" -> "Tambah bab"
                else -> "Ubah judul bab"
            }
            TitleDialog(
                title, if (type == "story") "Judul cerita" else "Judul bab",
                when (type) {
                    "chapter" -> "Bab ${chapters.size + 1}"
                    "rename" -> renaming?.title.orEmpty()
                    else -> ""
                },
                if (type == "rename") "Simpan" else "Buat",
                onDismiss = { dialog = null },
            ) { value ->
                dialog = null
                when (type) {
                    "story" -> onCreate(value)
                    "chapter" -> onAddChapter(value)
                    else -> renaming?.let { onRenameChapter(it.id, value) }
                }
            }
        }
    }
}

@Composable
private fun StoryLibrary(
    stories: List<Story>,
    busy: Boolean,
    onOpen: (Long) -> Unit,
    onSettings: () -> Unit,
    onImport: () -> Unit,
    onCreate: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Ruang Cerita", Modifier.weight(1f), color = Ink, fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onSettings) { FigmaIcon(R.raw.figma_settings, 20, "Pengaturan AI") }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 24.dp, top = 28.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Caption("RUANG TULIS PRIBADI")
                Spacer(Modifier.height(15.dp))
                Text("Cerita kamu", color = Ink, fontFamily = Serif, fontSize = 44.sp,
                    lineHeight = 51.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Text("Mulai dari satu kalimat. Lanjutkan kapan saja.", color = Muted, fontSize = 15.sp)
                Spacer(Modifier.height(24.dp))
                if (stories.isNotEmpty()) Caption("TERAKHIR DIBUKA")
                else if (busy) CircularProgressIndicator(Modifier.size(24.dp))
                else Text("Belum ada cerita.", color = Muted)
            }
            items(stories, key = { it.id }) { story ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Pine)
                        .clickable(enabled = !busy) { onOpen(story.id) }.padding(22.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Caption("PROYEK CERITA", Modifier.weight(1f), Sage)
                        FigmaIcon(R.raw.figma_next, 20)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(story.title, color = Cream, fontFamily = Serif, fontSize = 34.sp,
                        fontWeight = FontWeight.SemiBold, lineHeight = 39.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("Bab ${story.lastChapterNumber ?: 1} · ${story.lastChapterTitle.orEmpty()}",
                        color = Cream, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("Diedit ${formatDate(story.changedAt)}", color = Sage, fontSize = 13.sp)
                }
            }
            item {
                MainAction("+ Cerita baru", Modifier.fillMaxWidth(), !busy, onCreate)
                Spacer(Modifier.height(8.dp))
                OutlineAction("Impor cadangan", Modifier.fillMaxWidth(), enabled = !busy, onImport)
            }
        }
        Row(
            Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)).background(Sage).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            FigmaIcon(R.raw.figma_lock, 16)
            Text("Naskah tersimpan di perangkat.", color = Pine, fontSize = 13.sp)
        }
    }
}

@Composable
private fun StoryEditor(
    story: Story,
    chapter: Chapter,
    saving: Boolean,
    unsaved: Boolean,
    onBack: () -> Unit,
    onRetrySave: () -> Unit,
    onChapters: () -> Unit,
    onEdit: (String, Int) -> Unit,
    onMenu: () -> Unit,
    onChat: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { FigmaIcon(R.raw.figma_back, 20, "Kembali") }
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(story.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Caption("PROYEK CERITA", color = Muted)
            }
            IconButton(onClick = onMenu) { FigmaIcon(R.raw.figma_more, 20, "Menu proyek") }
        }
        Row(
            Modifier.padding(horizontal = 24.dp, vertical = 18.dp).fillMaxWidth()
                .clip(RoundedCornerShape(14.dp)).background(Stone).clickable(onClick = onChapters)
                .heightIn(min = 48.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            FigmaIcon(R.raw.figma_book, 17)
            Text("Bab ${chapter.number} · ${chapter.title}", Modifier.weight(1f), color = Pine,
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            FigmaIcon(R.raw.figma_chev, 17)
        }
        Column(Modifier.weight(1f).padding(horizontal = 24.dp)) {
            Caption("NASKAH  /  BAB ${chapter.number.toString().padStart(2, '0')}")
            Spacer(Modifier.height(12.dp))
            Text(chapter.title, fontFamily = Serif, color = Ink, fontSize = 40.sp,
                lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.width(46.dp).height(2.dp).background(Pine))
            Spacer(Modifier.height(12.dp))
            key(chapter.id) {
                val manuscriptStyle = TextStyle(fontFamily = Serif, color = Ink, fontSize = 20.sp,
                    lineHeight = 31.sp)
                var field by remember { mutableStateOf(TextFieldValue(chapter.body,
                    TextRange((chapter.cursor ?: chapter.body.length).coerceIn(0, chapter.body.length)))) }
                LaunchedEffect(chapter.body, chapter.cursor) {
                    if (field.text != chapter.body) {
                        field = TextFieldValue(chapter.body,
                            TextRange((chapter.cursor ?: chapter.body.length).coerceIn(0, chapter.body.length)))
                    }
                }
                BasicTextField(
                    value = field,
                    onValueChange = {
                        field = it
                        onEdit(it.text, it.selection.end)
                    },
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = "Isi naskah" },
                    textStyle = manuscriptStyle,
                    cursorBrush = SolidColor(Pine),
                    decorationBox = { innerField ->
                        Box(Modifier.fillMaxSize()) {
                            if (field.text.isEmpty()) Text("Mulai menulis…", style = manuscriptStyle,
                                color = Muted)
                            innerField()
                        }
                    },
                )
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            when {
                unsaved -> TextButton(onClick = onRetrySave) { Text("Gagal menyimpan · Coba lagi") }
                saving -> Text("Menyimpan…", color = Muted, fontSize = 13.sp)
                else -> {
                    FigmaIcon(R.raw.figma_check, 14)
                    Text("Tersimpan di perangkat", color = Muted, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold)
                }
            }
        }
        HorizontalDivider(color = Border)
        Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ProjectTab("Naskah", R.raw.figma_book1, true, Modifier.weight(1f))
            ProjectTab("Chat", R.raw.figma_chat, false, Modifier.weight(1f), onChat)
        }
    }
}

@Composable
internal fun ProjectTab(label: String, icon: Int, selected: Boolean, modifier: Modifier, onClick: (() -> Unit)? = null) {
    val action = if (onClick == null) modifier else modifier.clickable(onClick = onClick)
    Column(action.heightIn(min = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(62.dp, 28.dp).clip(RoundedCornerShape(20.dp))
                .background(if (selected) Sage else Paper),
            contentAlignment = Alignment.Center,
        ) { FigmaIcon(icon, 18) }
        Text(label, color = if (selected) Pine else Muted, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun Caption(label: String, modifier: Modifier = Modifier, color: Color = Pine) {
    Text(label, modifier, color = color, fontFamily = Sans, fontSize = 11.sp,
        letterSpacing = 1.1.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun MainAction(label: String, modifier: Modifier, enabled: Boolean, click: () -> Unit) {
    Button(click, modifier.heightIn(min = 48.dp), enabled = enabled) { Text(label) }
}

@Composable
internal fun OutlineAction(label: String, modifier: Modifier, enabled: Boolean = true, click: () -> Unit) {
    OutlinedButton(click, modifier.heightIn(min = 48.dp), enabled = enabled,
        border = androidx.compose.foundation.BorderStroke(1.dp, Border),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Cream)) { Text(label) }
}

@Composable
private fun TitleDialog(title: String, label: String, initial: String, action: String,
    onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var input by rememberSaveable(title, initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontFamily = Serif, fontSize = 26.sp) },
        text = {
            OutlinedTextField(input, { input = it }, label = { Text(label) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton({ onConfirm(input.trim()) }, enabled = input.isNotBlank()) { Text(action) } },
        dismissButton = { TextButton(onDismiss) { Text("Batal") } },
    )
}

@Composable
internal fun FigmaIcon(id: Int, iconSize: Int, label: String? = null) {
    val resources = LocalContext.current.resources
    val picture = remember(resources, id) { SVG.getFromResource(resources, id).renderToPicture() }
    val semantics = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(semantics.size(iconSize.dp)) {
        val scale = minOf(size.width / picture.width, size.height / picture.height)
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate((size.width - picture.width * scale) / 2, (size.height - picture.height * scale) / 2)
            native.scale(scale, scale)
            native.drawPicture(picture)
            native.restore()
        }
    }
}

private fun formatDate(timestamp: Long): String = DateTimeFormatter
    .ofPattern("dd MMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(timestamp))

private data class InsertionUndo(val storyId: Long, val before: Chapter, val after: Chapter)
