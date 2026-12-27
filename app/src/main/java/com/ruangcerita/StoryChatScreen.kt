package com.ruangcerita

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoryChatScreen(
    story: Story,
    chapter: Chapter,
    chat: StoryChatController,
    draft: String,
    onDraft: (String) -> Unit,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onAiSettings: () -> Unit,
    onManuscript: () -> Unit,
    onInsert: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    var preview by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val lastUser = chat.messages.lastOrNull()?.takeIf { it.role == "user" }
    val ready = chat.configured == true && !chat.loading && !chat.sending && lastUser == null
    LaunchedEffect(story.id) { chat.refreshConnection() }
    LaunchedEffect(chat.messages.size) {
        if (chat.messages.isNotEmpty()) list.scrollToItem(chat.messages.size - 1)
    }
    Column(Modifier.fillMaxSize()) {
        ChatTopBar(story.title, "CHAT DALAM PROYEK", onBack, onMenu)
        Row(
            Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Sage), contentAlignment = Alignment.Center) {
                FigmaIcon(R.raw.figma_chat_spark, 26)
            }
            Column {
                Text("Asisten cerita", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text("Satu percakapan untuk semua bab", fontSize = 13.sp, color = Muted)
            }
        }
        if (chat.configured == false) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(20.dp)).background(Stone).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Caption("KONEKSI AI")
                Text("AI belum tersambung", fontFamily = Serif, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text("Pesan dan cuplikan naskah dikirim langsung dari HP ke provider pilihanmu.", color = Muted)
                MainAction("Atur koneksi AI", Modifier.fillMaxWidth(), true, onAiSettings)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = list,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(chat.messages, key = { it.id }) { message ->
                val user = message.role == "user"
                val readableBody = remember(message.body, user) {
                    if (user) message.body else readableAssistantReply(message.body)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
                    val shape = RoundedCornerShape(20.dp)
                    val width = if (user) .85f else 1f
                    val border = if (user) Modifier else Modifier.border(1.dp, Border, shape)
                    Column(Modifier.fillMaxWidth(width).clip(shape).background(if (user) Sage else Cream)
                        .then(border).padding(16.dp)) {
                        if (user) Caption("KAMU")
                        else {
                            val selectedQuote = selection?.takeIf { it.first == message.id }?.second
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Caption("ASISTEN", Modifier.weight(1f))
                                TextButton(onClick = { onInsert(selectedQuote ?: readableBody) }) {
                                    Text(if (selectedQuote == null) "Sisipkan balasan" else "Sisipkan kutipan")
                                }
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        if (user) Text(message.body, fontSize = 16.sp, lineHeight = 23.sp, color = Ink)
                        else SelectableReply(readableBody, selection?.first == message.id) { text ->
                            if (text.isNotEmpty()) selection = message.id to text
                            else if (selection?.first == message.id) selection = null
                        }
                    }
                }
            }
            if (chat.messages.isEmpty() && chat.configured == true && !chat.loading) {
                item { Text("Tanya soal alur, tokoh, atau adegan yang sedang kamu tulis.", color = Muted) }
            }
        }
        if (chat.sending || chat.loading || chat.configured == null) {
            Text(if (chat.sending) "Asisten sedang membalas…" else "Memuat chat…",
                Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 13.sp, color = Muted)
        } else if (lastUser != null) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(lastUser.error ?: "Balasan sebelumnya belum tersimpan.", color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { chat.retry(chapter) }, enabled = chat.configured == true) { Text("Coba lagi") }
                    TextButton(onClick = chat::discard) { Text("Buang pesan") }
                }
            }
        }
        chat.error?.let {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                if (chat.messages.isEmpty()) TextButton(onClick = chat::reload) { Text("Muat ulang") }
            }
        }
        selection?.second?.let { quote ->
            Row(Modifier.padding(horizontal = 24.dp, vertical = 5.dp).fillMaxWidth()
                .clip(RoundedCornerShape(25.dp)).background(Ink).padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { focus.clearFocus(); selection = null }) {
                    FigmaIcon(R.raw.figma_chat_close, 17, "Batalkan pemilihan")
                }
                OutlineAction("Sisipkan ke Bab ${chapter.number}", Modifier.weight(1f)) { onInsert(quote) }
            }
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(24.dp)).background(Sage)
                    .clickable { focus.clearFocus(); preview = true }.height(48.dp).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                FigmaIcon(R.raw.figma_chat_link, 16)
                Text("Konteks · Bab ${chapter.number}", fontWeight = FontWeight.SemiBold, color = Pine, fontSize = 13.sp)
                FigmaIcon(R.raw.figma_chat_down, 16, "Pratinjau konteks")
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val shape = RoundedCornerShape(26.dp)
                val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, color = Ink)
                BasicTextField(
                    value = draft,
                    onValueChange = onDraft,
                    modifier = Modifier.weight(1f).clip(shape).background(Cream).border(1.dp, Border, shape)
                        .heightIn(min = 50.dp).semantics { contentDescription = "Tulis pesan" },
                    textStyle = style, cursorBrush = SolidColor(Pine), maxLines = 4,
                    decorationBox = { field ->
                        Box(Modifier.heightIn(min = 50.dp).padding(horizontal = 15.dp, vertical = 13.dp),
                            contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) Text("Tulis pesan…", style = style, color = Muted)
                            field()
                        }
                    },
                )
                val canSend = ready && draft.isNotBlank()
                IconButton(
                    onClick = {
                        val outgoing = draft.trim()
                        focus.clearFocus()
                        chat.send(chapter, outgoing) { onDraft("") }
                    }, enabled = canSend,
                    modifier = Modifier.size(50.dp).clip(CircleShape).background(if (canSend) Pine else Stone),
                ) {
                    FigmaIcon(if (canSend) R.raw.figma_chat_send else R.raw.figma_chat_send_disabled, 20, "Kirim pesan")
                }
            }
        }
        HorizontalDivider(color = Border)
        Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ProjectTab("Naskah", R.raw.figma_chat_book, false, Modifier.weight(1f), onManuscript)
            ProjectTab("Chat", R.raw.figma_chat_chat, true, Modifier.weight(1f))
        }
    }
    if (preview) {
        ModalBottomSheet(onDismissRequest = { preview = false }, containerColor = Paper,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Caption("CUPLIKAN YANG AKAN DIKIRIM")
                Text("Bab ${chapter.number} · ${chapter.title}", fontFamily = Serif, fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold)
                Text("Chat otomatis menyertakan teks di sekitar posisi terakhir kursor.", color = Muted)
                val window = manuscriptWindow(chapter)
                Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(14.dp))
                    .background(Stone).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    if (window.excerpt.isEmpty()) Text("Bab ini belum berisi naskah.", color = Muted)
                    else {
                        if (window.before.isNotEmpty()) Text(window.before, fontFamily = Serif, fontSize = 16.sp)
                        Caption("POSISI TERAKHIR KURSOR", Modifier.padding(vertical = 4.dp))
                        if (window.after.isNotEmpty()) Text(window.after, fontFamily = Serif, fontSize = 16.sp)
                    }
                }
                OutlineAction("Tutup", Modifier.fillMaxWidth()) { preview = false }
            }
        }
    }
}

@Composable
private fun SelectableReply(body: String, selected: Boolean, onSelection: (String) -> Unit) {
    var value by remember(body) { mutableStateOf(TextFieldValue(body)) }
    LaunchedEffect(selected) {
        if (!selected && !value.selection.collapsed) value = value.copy(selection = TextRange.Zero)
    }
    CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(Pine, Sage)) {
        BasicTextField(
            value = value,
            onValueChange = {
                value = it
                onSelection(it.text.substring(it.selection.min, it.selection.max))
            },
            modifier = Modifier.fillMaxWidth(),
            readOnly = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink, lineHeight = 24.sp),
        )
    }
}

@Composable
internal fun ChatTopBar(title: String, subtitle: String?, onBack: () -> Unit, onMenu: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { FigmaIcon(R.raw.figma_back, 20, "Kembali") }
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(title, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Caption(subtitle, color = Muted)
        }
        if (onMenu != null) IconButton(onClick = onMenu) { FigmaIcon(R.raw.figma_more, 20, "Menu proyek") }
    }
}

@Composable
internal fun AssistantSettingsScreen(story: Story, chat: StoryChatController, onBack: () -> Unit) {
    var preset by remember(story.id) { mutableStateOf(chat.assistant.preset) }
    var instructions by remember(story.id) { mutableStateOf(chat.assistant.instructions) }
    val busy = chat.savingSettings
    Column(Modifier.fillMaxSize()) {
        ChatTopBar("Setelan asisten", null, onBack = { if (!busy) onBack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Caption(story.title.uppercase())
            Spacer(Modifier.height(3.dp))
            Text("Gaya asisten", color = Ink, fontFamily = Serif, fontSize = 36.sp, fontWeight = FontWeight.SemiBold)
            Text("Atur cara asisten memberi ide untuk cerita ini.", color = Muted)
            Spacer(Modifier.height(3.dp))
            AssistantPreset.entries.forEach { option ->
                val chosen = preset == option
                Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (chosen) Sage else Cream).clickable(enabled = !busy) { preset = option }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FigmaIcon(if (chosen) R.raw.figma_chat_active else R.raw.figma_chat_radio, 20)
                    Column {
                        Text(option.label, fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 16.sp)
                        Text(option.description, color = Muted, fontSize = 13.sp)
                    }
                }
            }
            OutlinedTextField(
                value = instructions, onValueChange = { instructions = it },
                modifier = Modifier.fillMaxWidth(), enabled = !busy, minLines = 2, maxLines = 5,
                label = { Text("Instruksi tambahan · opsional") },
                placeholder = { Text("Tunjukkan rasa canggung lewat dialog pendek") },
                shape = RoundedCornerShape(12.dp),
            )
            Text("Setelan ini hanya berlaku untuk cerita ini dan dipakai lagi saat kamu membukanya.", color = Muted, fontSize = 13.sp)
            chat.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        MainAction("Simpan setelan", Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), !busy) {
            chat.setAssistant(AssistantSettings(preset, instructions.trim()), onBack)
        }
    }
}
