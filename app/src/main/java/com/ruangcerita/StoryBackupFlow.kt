package com.ruangcerita

import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StoryBackupFlow(
    store: StoryStore,
    onLibraryRefresh: () -> Unit,
    onOpenStory: (Long) -> Unit,
    content: @Composable (startImport: () -> Unit, confirmExport: (Story) -> Unit, busy: Boolean) -> Unit,
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var exportId by rememberSaveable { mutableStateOf<Long?>(null) }
    var exportName by rememberSaveable { mutableStateOf("") }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var confirmation by remember { mutableStateOf<Story?>(null) }
    var preview by remember { mutableStateOf<StoryBackup?>(null) }
    var imported by remember { mutableStateOf<ImportedStory?>(null) }
    var exported by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<BackupError?>(null) }

    fun write(uri: Uri, data: ByteArray) {
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri, "w")).use { it.write(data) }
                    runCatching {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull()
                }
                exported = name ?: exportName
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = BackupError("Cadangan gagal disimpan", "Periksa ruang penyimpanan dan coba ekspor lagi.")
            } finally {
                busy = false
                exportId = null
                exportName = ""
                bytes = null
            }
        }
    }

    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id = exportId
        val prepared = bytes
        if (uri == null || id == null) {
            exportId = null
            exportName = ""
            bytes = null
        } else {
            busy = true
            if (prepared != null) write(uri, prepared)
            else store.run({ StoryBackupFormat.encode(backup(id)) }) { result ->
                result.onSuccess { write(uri, it) }.onFailure {
                    busy = false
                    exportId = null
                    error = BackupError("Cadangan gagal disiapkan", "Buka kembali cerita dan coba ekspor lagi.")
                }
            }
        }
    }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    preview = withContext(Dispatchers.IO) {
                        checkNotNull(resolver.openInputStream(uri)).use(StoryBackupFormat::read)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = BackupError("File tidak bisa dibaca",
                        "Pilih file cadangan Ruang Cerita yang utuh dan berukuran hingga 16 MB.", retryImport = true)
                } finally {
                    busy = false
                }
            }
        }
    }
    fun startImport() {
        if (busy) return
        try {
            openDocument.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            error = BackupError("Pemilih file tidak tersedia", "Perangkat ini perlu menyediakan pemilih file Android.")
        }
    }

    val importedStory = imported
    val previewStory = preview
    BackHandler(importedStory != null || previewStory != null || busy) {
        if (!busy) {
            imported = null
            preview = null
        }
    }
    when {
        importedStory != null -> ImportedStoryPage(importedStory, onBack = { imported = null }) {
            imported = null
            onOpenStory(importedStory.id)
        }
        previewStory != null -> BackupPreviewPage(previewStory, busy, onBack = { if (!busy) preview = null }) {
            if (!busy) {
                busy = true
                store.run({
                    val id = restore(previewStory)
                    ImportedStory(id, stories().first { it.id == id }.title, previewStory.chapters.size)
                }) { result ->
                    busy = false
                    result.onSuccess {
                        preview = null
                        imported = it
                        onLibraryRefresh()
                    }.onFailure {
                        error = BackupError("Impor gagal", "Periksa ruang penyimpanan dan coba impor lagi.")
                    }
                }
            }
        }
        else -> content(::startImport, { if (!busy) confirmation = it }, busy)
    }

    confirmation?.let { story ->
        BackupDialog(onDismiss = { confirmation = null }) {
            BackupIcon(R.raw.figma_backup_export, 22)
            BackupTitle("Ekspor cadangan?")
            Text("Satu file memuat semua bab, riwayat chat, preset, dan instruksi tambahan.", color = Muted)
            BackupInfo(R.raw.figma_provider_lock, 19, "API key disimpan terpisah",
                "Cadangan ini berisi data cerita. API key tersimpan di perangkat.", Stone)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineAction("Batal", Modifier.weight(1f)) { confirmation = null }
                MainAction("Ekspor", Modifier.weight(1f), !busy) {
                    confirmation = null
                    busy = true
                    store.run({ StoryBackupFormat.encode(backup(story.id)) }) { result ->
                        busy = false
                        result.onSuccess { prepared ->
                            bytes = prepared
                            exportId = story.id
                            exportName = fileName(story.title)
                            try {
                                createDocument.launch(exportName)
                            } catch (_: ActivityNotFoundException) {
                                bytes = null
                                exportId = null
                                error = BackupError("Pemilih file tidak tersedia", "Perangkat ini perlu menyediakan pemilih file Android.")
                            }
                        }.onFailure {
                            error = BackupError("Cadangan gagal disiapkan",
                                "Pastikan setiap bagian berukuran hingga 1 MB dan seluruh file hingga 16 MB.")
                        }
                    }
                }
            }
        }
    }
    exported?.let { file ->
        BackupDialog(onDismiss = { exported = null }) {
            BackupIcon(R.raw.figma_backup_check, 22)
            BackupTitle("Cadangan disimpan")
            Text(file, color = Muted)
            MainAction("Selesai", Modifier.fillMaxWidth(), true) { exported = null }
        }
    }
    error?.let { failure ->
        BackupDialog(onDismiss = { error = null }) {
            BackupTitle(failure.title)
            Text(failure.detail, color = Muted)
            if (failure.retryImport) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineAction("Batal", Modifier.weight(1f)) { error = null }
                    MainAction("Pilih file lain", Modifier.weight(1f), true) { error = null; startImport() }
                }
            } else MainAction("Tutup", Modifier.fillMaxWidth(), true) { error = null }
        }
    }
    if (busy && previewStory == null) {
        BackupDialog(onDismiss = {}) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(Modifier.size(22.dp))
                Text("Memproses cadangan…")
            }
        }
    }
}

@Composable
private fun BackupPreviewPage(backup: StoryBackup, busy: Boolean, onBack: () -> Unit, onImport: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Paper).safeDrawingPadding()) {
        ChatTopBar("Impor cadangan", null, onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Caption("PRATINJAU CADANGAN")
                Spacer(Modifier.height(12.dp))
                Text(backup.title, color = Ink, fontFamily = Serif, fontSize = 35.sp, lineHeight = 41.sp,
                    fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Text("Periksa isi cadangan sebelum menambahkan salinan cerita ke perangkat ini.", color = Muted)
            }
            itemsIndexed(backup.chapters) { index, chapter ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Stone).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FigmaIcon(R.raw.figma_backup_file, 20)
                    Text("Bab ${index + 1} · ${chapter.title}", color = Ink, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                BackupInfo(R.raw.figma_backup_preview_check, 19, "${backup.messages.size} pesan dan setelan asisten",
                    "Preset ${backup.assistant.preset.label} dan instruksi tambahan ikut dipulihkan.", Sage)
            }
            item {
                BackupInfo(R.raw.figma_provider_lock, 19, "Mengikuti pengaturan AI di perangkat ini",
                    "Gunakan API key yang tersimpan di HP tujuan.", Stone)
            }
        }
        MainAction(if (busy) "Mengimpor…" else "Impor cerita",
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), !busy, onImport)
    }
}

@Composable
private fun ImportedStoryPage(story: ImportedStory, onBack: () -> Unit, onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Paper).safeDrawingPadding()) {
        ChatTopBar("Impor cadangan", null, onBack)
        Column(Modifier.padding(24.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Sage).padding(19.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BackupIcon(R.raw.figma_backup_check, 22)
            Caption("IMPOR SELESAI")
            Text("Cerita siap dibuka", color = Ink, fontFamily = Serif, fontSize = 34.sp,
                lineHeight = 40.sp, fontWeight = FontWeight.SemiBold)
            Text("${story.title} ditambahkan beserta ${story.chapters} bab, riwayat chat, dan setelan asisten.", color = Muted)
        }
        Spacer(Modifier.weight(1f))
        MainAction("Buka cerita", Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), true, onOpen)
    }
}

@Composable
private fun BackupDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Paper).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun BackupTitle(label: String) {
    Text(label, color = Ink, fontFamily = Serif, fontSize = 26.sp, lineHeight = 31.sp,
        fontWeight = FontWeight.SemiBold)
}

@Composable
private fun BackupIcon(resource: Int, size: Int) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Sage), contentAlignment = Alignment.Center) {
        FigmaIcon(resource, size)
    }
}

@Composable
private fun BackupInfo(icon: Int, iconSize: Int, title: String, detail: String, color: Color) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FigmaIcon(icon, iconSize)
        Column {
            Text(title, color = Pine, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(detail, color = Muted, fontSize = 13.sp)
        }
    }
}

private fun fileName(title: String): String {
    val stem = title.lowercase().replace(Regex("""[^\p{L}\p{N}._-]+"""), "-").take(55).trim('-', '.')
    return "${stem.ifEmpty { "cerita" }}.ruangcerita"
}

private data class ImportedStory(val id: Long, val title: String, val chapters: Int)
private data class BackupError(val title: String, val detail: String, val retryImport: Boolean = false)
