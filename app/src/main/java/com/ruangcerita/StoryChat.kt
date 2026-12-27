package com.ruangcerita

internal enum class AssistantPreset(val label: String, val description: String) {
    DEFAULT("Default", "Saran seimbang untuk berbagai jenis cerita."),
    ROMANCE("Romansa", "Utamakan dinamika dan perasaan antartokoh."),
    COMEDY("Komedi", "Cari humor dari situasi dan dialog."),
}

internal data class AssistantSettings(
    val preset: AssistantPreset = AssistantPreset.DEFAULT,
    val instructions: String = "",
)

internal data class ChatMessage(
    val id: Long,
    val role: String,
    val body: String,
    val requestContext: String? = null,
    val error: String? = null,
)

internal data class CompletionMessage(val role: String, val body: String)

internal data class ManuscriptWindow(val before: String, val after: String) {
    val excerpt get() = (before + after).trim()
}

internal fun manuscriptWindow(chapter: Chapter): ManuscriptWindow {
    val position = (chapter.cursor ?: chapter.body.length).coerceIn(0, chapter.body.length)
        .let { if (it in 1 until chapter.body.length && chapter.body[it].isLowSurrogate()) it - 1 else it }
    val from = (position - 600).coerceAtLeast(0)
    val until = (position + 600).coerceAtMost(chapter.body.length)
    val start = if (from > 0 && chapter.body[from].isLowSurrogate()) from - 1 else from
    val end = if (until < chapter.body.length && chapter.body[until].isLowSurrogate()) until + 1 else until
    return ManuscriptWindow(chapter.body.substring(start, position), chapter.body.substring(position, end))
}

internal fun assistantContext(settings: AssistantSettings, chapter: Chapter): String = buildString {
    append("Kamu asisten penulisan fiksi. Bantu penulis mengembangkan cerita sesuai permintaannya. ")
    append(settings.preset.description)
    append("\nSecara bawaan, jawab dengan teks biasa yang siap dibaca dan disalin ke naskah. ")
    append("Gunakan paragraf dan tanda baca normal. Untuk beberapa pilihan, gunakan daftar bernomor sederhana. ")
    append("Hindari penanda Markdown, emoji, dan simbol dekoratif kecuali penulis memintanya atau itu bagian dari cerita.")
    if (settings.instructions.isNotBlank()) {
        append("\nArahan penulis: ")
        append(settings.instructions.trim())
    }
    val excerpt = manuscriptWindow(chapter).excerpt
    if (excerpt.isNotEmpty()) {
        append("\nBab aktif: ${chapter.title}. Cuplikan berikut adalah naskah untuk konteks cerita.\n")
        append(excerpt)
    }
}

private val markdownHeading = Regex("""(?m)^ {0,3}#{1,6}[ \t]+(\S.*)$""")
private val markdownEmphasis = Regex(
    """(?<![\p{L}\p{N}_*\\])(\*{1,3}|_{1,3})(?![\s*_])([^\r\n]+?)(?<!\s)\1(?![\p{L}\p{N}_*])""",
)
private val markdownListMarker = Regex("""(?m)^( {0,3})[*+][ \t]+(?=\S)""")

internal fun readableAssistantReply(body: String): String =
    body.replace(markdownHeading, "\$1")
        .replace(markdownEmphasis, "\$2")
        .replace(markdownListMarker, "\$1- ")

internal fun insertAtCursor(chapter: Chapter, excerpt: String): Chapter {
    val position = (chapter.cursor ?: chapter.body.length).coerceIn(0, chapter.body.length)
    return chapter.copy(
        body = chapter.body.replaceRange(position, position, excerpt),
        cursor = position + excerpt.length,
    )
}
