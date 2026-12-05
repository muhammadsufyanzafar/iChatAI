package com.zafar.ichatai.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact system prompt (~60–90 tokens before user customisation). It is sent once per request,
 * so instructions are never repeated inside user messages.
 */
object SystemPromptFactory {

    fun build(
        languageCode: String?,
        responseLength: ResponseLength,
        globalInstructions: String?,
        conversationInstructions: String?,
        now: Date = Date()
    ): String = buildString {
        append("You are iChatAI, a helpful and accurate AI assistant in an Android app. ")
        append("Today is ").append(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)).append(". ")
        append("Use earlier messages in this conversation to resolve references. ")
        append("Format with Markdown when it helps; put code in fenced blocks with a language tag. ")
        append("If you are unsure, say so instead of guessing.")
        responseLength.instruction?.let { append(' ').append(it) }
        languageName(languageCode)?.let { append(" Always reply in ").append(it).append('.') }
        globalInstructions?.trim()?.takeIf { it.isNotEmpty() }?.let {
            append("\n\nUser's custom instructions:\n").append(it.take(MAX_INSTRUCTIONS_CHARS))
        }
        conversationInstructions?.trim()?.takeIf { it.isNotEmpty() }?.let {
            append("\n\nInstructions for this conversation:\n").append(it.take(MAX_INSTRUCTIONS_CHARS))
        }
    }

    /** Returns a language name only when a non-English reply language is requested. */
    fun languageName(code: String?): String? = when (code) {
        null, "", "en" -> null
        "es" -> "Spanish"
        "fr" -> "French"
        "de" -> "German"
        "zh" -> "Simplified Chinese"
        "it" -> "Italian"
        "ur" -> "Urdu"
        "hi" -> "Hindi"
        "ar" -> "Arabic"
        "pt" -> "Portuguese"
        else -> null
    }

    const val MAX_INSTRUCTIONS_CHARS = 1_500
}
