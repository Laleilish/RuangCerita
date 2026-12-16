package com.ruangcerita

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiSettingsScreen(onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AiSettingsStore(context) }
    val connection = remember { AiConnection() }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var address by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf(AiProvider.OPENAI) }
    var drafts by remember { mutableStateOf<Map<AiProvider, ProviderDraft>>(emptyMap()) }
    var revealKey by remember { mutableStateOf(false) }
    var providerMenu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf("Memuat…") }
    var notice by remember { mutableStateOf<ConnectionNotice?>(null) }
    val busy = operation.isNotEmpty()
    BackHandler { if (!busy) onBack() }

    LaunchedEffect(store) {
        try {
            val saved = withContext(Dispatchers.IO) { store.profiles() }
            drafts = saved.byProvider.mapValues { (_, config) -> ProviderDraft(config.address, config.apiKey, config.model) }
            provider = saved.active
            val active = drafts[provider] ?: ProviderDraft.empty(provider)
            address = active.address
            key = active.key
            model = active.model
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notice = ConnectionNotice("Pengaturan tidak bisa dibuka", "Masukkan kembali alamat, API key, dan ID model.", true)
        } finally {
            operation = ""
        }
    }

    fun submit(save: Boolean) {
        focus.clearFocus()
        revealKey = false
        val config = try {
            AiConfig.validate(address, model, key, provider)
        } catch (invalid: IllegalArgumentException) {
            notice = ConnectionNotice("Periksa pengaturan", invalid.message.orEmpty(), true)
            return
        }
        operation = if (save) "Menyimpan…" else "Menguji koneksi…"
        notice = null
        scope.launch {
            try {
                if (save) {
                    withContext(Dispatchers.IO) { store.save(config) }
                    onSaved()
                } else {
                    withContext(Dispatchers.IO) { connection.test(config) }
                    notice = ConnectionNotice("Koneksi berhasil", "Endpoint merespons model ${config.model}.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ConnectionFailure) {
                notice = ConnectionNotice("Koneksi gagal", failure.message.orEmpty(), true)
            } catch (_: Exception) {
                notice = if (save) ConnectionNotice("Pengaturan gagal disimpan", "Coba simpan kembali.", true)
                else ConnectionNotice("Koneksi gagal", "Periksa pengaturan dan coba lagi.", true)
            } finally {
                operation = ""
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = !busy) { FigmaIcon(R.raw.figma_back, 20, "Kembali") }
            Text("Pengaturan AI", Modifier.padding(start = 6.dp), color = Ink, fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 19.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Sage).padding(15.dp)) {
                Caption("KONEKSI AI")
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        notice?.title == "Koneksi berhasil" -> "Koneksi siap disimpan"
                        provider == AiProvider.OPENAI -> "Hubungkan provider AI"
                        else -> provider.label
                    },
                    fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp,
                    lineHeight = 29.sp, color = Ink,
                )
                Spacer(Modifier.height(3.dp))
                Text("Berlaku untuk semua cerita di perangkat ini", fontSize = 13.sp, color = Muted)
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FieldLabel("Provider")
                Box {
                    Row(
                        fieldFrame().clickable(enabled = !busy) { focus.clearFocus(); revealKey = false; providerMenu = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(provider.label, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
                        FigmaIcon(R.raw.figma_provider_down, 18, "Pilih provider")
                    }
                }
            }
            if (provider == AiProvider.CUSTOM) {
                ProviderField(
                    label = "Alamat dasar API", value = address, placeholder = "https://api.example.com/v1",
                    enabled = !busy, keyboardType = KeyboardType.Uri,
                ) {
                    if (address.trim().isNotEmpty() && address.trim() != it.trim()) {
                        key = ""
                        revealKey = false
                    }
                    address = it
                    notice = null
                }
            }
            ProviderField(
                label = "API key", value = key, placeholder = "Masukkan API key",
                enabled = !busy, keyboardType = KeyboardType.Password,
                masked = !revealKey,
                trailing = {
                    IconButton(onClick = { revealKey = !revealKey }, enabled = !busy) {
                        FigmaIcon(R.raw.figma_provider_eye, 20,
                            if (revealKey) "Sembunyikan API key" else "Tampilkan API key")
                    }
                },
            ) {
                key = it
                notice = null
            }
            if (provider == AiProvider.CUSTOM) {
                ProviderField(
                    label = "ID model", value = model, placeholder = "contoh-model", enabled = !busy,
                ) {
                    model = it
                    notice = null
                }
                Text("Kompatibel dengan OpenAI Chat Completions", fontSize = 13.sp, color = Muted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    FieldLabel("Model")
                    Row(fieldFrame().clickable(enabled = !busy) {
                        focus.clearFocus()
                        revealKey = false
                        modelMenu = true
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Text(model, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
                        FigmaIcon(R.raw.figma_provider_down, 18, "Pilih model")
                    }
                }
            }
            val currentNotice = notice
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (currentNotice?.error == true) MaterialTheme.colorScheme.errorContainer else Stone)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentNotice?.error != true) FigmaIcon(R.raw.figma_provider_lock, 19)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(currentNotice?.title ?: "API key disimpan di perangkat", fontWeight = FontWeight.SemiBold,
                        color = if (currentNotice?.error == true) MaterialTheme.colorScheme.onErrorContainer else Pine)
                    Text(currentNotice?.detail ?: "Uji koneksi mengirim pesan singkat langsung ke provider pilihanmu.",
                        fontSize = 13.sp, color = Muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineAction(if (operation == "Menguji koneksi…") operation else "Uji koneksi",
                Modifier.weight(1f), enabled = !busy) { submit(save = false) }
            MainAction(if (operation == "Menyimpan…") operation else "Simpan",
                Modifier.weight(1f), enabled = !busy) { submit(save = true) }
        }
    }
    if (providerMenu) {
        AiChoiceSheet(title = "Pilih provider", onDismiss = { providerMenu = false }) {
            AiProvider.entries.forEach { option ->
                AiChoiceRow(
                    option.label,
                    if (option == AiProvider.CUSTOM) "Endpoint kompatibel dengan OpenAI"
                    else "API key dan model ${option.modelLabel}",
                    selected = option == provider,
                ) {
                    if (option != provider) {
                        drafts = drafts + (provider to ProviderDraft(address, key, model))
                        val next = drafts[option] ?: ProviderDraft.empty(option)
                        provider = option
                        address = next.address
                        key = next.key
                        model = next.model
                        notice = null
                    }
                    providerMenu = false
                }
            }
        }
    }
    if (modelMenu) {
        var manualModel by remember(provider, model) { mutableStateOf(model.takeUnless { it in provider.suggestedModels }.orEmpty()) }
        fun chooseModel(value: String) {
            model = value.trim()
            modelMenu = false
            notice = null
        }
        AiChoiceSheet(title = "Pilih model", onDismiss = { modelMenu = false }) {
            Text("Model yang tersedia mengikuti provider dan akses API key.", color = Muted)
            provider.suggestedModels.forEach { option ->
                AiChoiceRow(option, detail = null, selected = model == option) { chooseModel(option) }
            }
            ProviderField("ID model lain", manualModel, "Masukkan ID model", enabled = true) { manualModel = it }
            if (manualModel.isNotBlank()) TextButton(onClick = { chooseModel(manualModel) }) { Text("Pakai ID ini") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiChoiceSheet(title: String, onDismiss: () -> Unit, choices: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Paper,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontFamily = Serif, fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            choices()
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Batal") }
        }
    }
}

@Composable
private fun AiChoiceRow(title: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) Sage else Cream)
        .clickable(onClick = onClick).heightIn(min = if (detail == null) 48.dp else 58.dp)
        .padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        FigmaIcon(if (selected) R.raw.figma_chat_active else R.raw.figma_chat_radio, 20)
        Column {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (detail != null) Text(detail, color = Muted, fontSize = 13.sp)
        }
    }
}

private class ProviderDraft(val address: String, val key: String, val model: String) {
    companion object {
        fun empty(provider: AiProvider) = ProviderDraft("", "", provider.suggestedModels.firstOrNull().orEmpty())
    }
}

@Composable
private fun ProviderField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Ascii,
    masked: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    val style = MaterialTheme.typography.bodyLarge.copy(color = Ink, fontSize = 15.sp)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FieldLabel(label)
        Row(fieldFrame(), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                textStyle = style,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false),
                visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
                cursorBrush = SolidColor(Pine),
                decorationBox = { field ->
                    Box {
                        if (value.isEmpty()) Text(placeholder, style = style, color = Muted)
                        field()
                    }
                },
            )
            trailing?.invoke()
        }
    }
}

private fun fieldFrame(): Modifier {
    val shape = RoundedCornerShape(12.dp)
    return Modifier.fillMaxWidth().heightIn(min = 53.dp).clip(shape)
        .background(Cream).border(1.dp, Border, shape).padding(horizontal = 14.dp)
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
}

private data class ConnectionNotice(val title: String, val detail: String, val error: Boolean = false)
