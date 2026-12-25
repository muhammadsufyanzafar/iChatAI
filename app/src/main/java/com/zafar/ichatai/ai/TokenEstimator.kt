package com.zafar.ichatai.ai

import kotlin.math.ceil

/**
 * Conservative token estimates. No tokenizer is bundled (they differ per model and are large), so we
 * deliberately over-estimate. Values produced here are always labelled "estimated" in the UI; provider
 * usage replaces them when available.
 */
object TokenEstimator {
    /** Average characters per token for Latin-script text (real models: ~3.7–4.2). */
    private const val CHARS_PER_TOKEN = 3.5

    /** Per-message framing overhead (role, separators). */
    const val MESSAGE_OVERHEAD = 4

    /** Upper bound for one downscaled (≤1600 px) image on common vision models. */
    const val IMAGE_TOKENS = 1_600

    /** A fairly full page of text. */
    const val PDF_PAGE_TOKENS = 800

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var dense = 0 // characters that tokenize roughly 1:1 (CJK, Indic, Arabic, emoji …)
        var other = 0
        for (ch in text) {
            if (isDenseScript(ch)) dense++ else other++
        }
        return dense + ceil(other / CHARS_PER_TOKEN).toInt()
    }

    fun estimateMessage(text: String, imageCount: Int = 0): Int =
        estimate(text) + MESSAGE_OVERHEAD + imageCount * IMAGE_TOKENS

    private fun isDenseScript(ch: Char): Boolean {
        val code = ch.code
        return code in 0x0600..0x06FF || // Arabic, Urdu
            code in 0x0750..0x077F ||
            code in 0x0900..0x0DFF || // Devanagari (Hindi) and other Indic scripts
            code in 0x3040..0x30FF || // Japanese kana
            code in 0x3400..0x9FFF || // CJK
            code in 0xAC00..0xD7AF || // Hangul
            Character.isSurrogate(ch) // emoji & supplementary planes
    }
}
