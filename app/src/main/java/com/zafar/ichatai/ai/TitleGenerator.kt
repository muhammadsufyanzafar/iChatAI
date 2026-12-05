package com.zafar.ichatai.ai

/**
 * Zero-token conversation titles from the first user message. The summarizer may later replace it
 * with a model-written title (unless the user renamed the chat).
 */
object TitleGenerator {
    const val DEFAULT_TITLE = "New Chat"
    const val IMAGE_TITLE = "Image Chat"
    private const val MAX_LENGTH = 42

    private val leadingFiller = Regex(
        "^(hi|hello|hey|hii+|please|pls|can you|could you|would you|i want you to|i need you to|help me( to)?)[,!.\\s]+",
        RegexOption.IGNORE_CASE
    )

    fun fromFirstMessage(text: String, hasImages: Boolean = false): String {
        var t = text
            .replace(Regex("```[\\s\\S]*?```"), " ") // drop code blocks
            .replace(Regex("[#*_`>\\[\\]]"), "") // markdown symbols
            .replace(Regex("\\s+"), " ")
            .trim()
        repeat(3) { t = t.replace(leadingFiller, "").trim() }
        if (t.isEmpty()) return if (hasImages) IMAGE_TITLE else DEFAULT_TITLE

        // Prefer the first sentence when it is reasonably long.
        val sentenceEnd = t.indexOfFirst { it == '.' || it == '?' || it == '!' || it == '\n' }
        if (sentenceEnd in 12 until t.length) t = t.substring(0, sentenceEnd + 1).trimEnd('.')

        if (t.length > MAX_LENGTH) {
            val cut = t.substring(0, MAX_LENGTH)
            val lastSpace = cut.lastIndexOf(' ')
            t = (if (lastSpace > MAX_LENGTH / 2) cut.substring(0, lastSpace) else cut).trimEnd(',', ';', ':', '-') + "…"
        }
        return t.replaceFirstChar { it.uppercaseChar() }
    }

    fun sanitizeModelTitle(raw: String?): String? {
        val t = raw?.trim()?.trim('"', '\'', '*', '#', ' ')?.replace(Regex("\\s+"), " ") ?: return null
        if (t.isEmpty() || t.length > 80) return null
        return t
    }
}
