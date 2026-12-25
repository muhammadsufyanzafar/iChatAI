package com.zafar.ichatai.ai

/**
 * Every AI tuning constant lives here so behaviour is easy to audit and adjust.
 * See docs/TOKEN_OPTIMIZATION.md and docs/AI_MEMORY_DESIGN.md for the reasoning.
 */
object AiConfig {
    /** Built-in model that has always shipped with the app (OpenRouter's free-model router). */
    const val DEFAULT_MODEL_ID = "openrouter/free"

    /** Context window assumed when the server doesn't tell us. Conservative. */
    const val DEFAULT_CONTEXT_TOKENS = 8_192

    /** Reserved headroom so token-estimation error never overflows the real window. */
    const val SAFETY_MARGIN_FRACTION = 0.10
    const val MIN_SAFETY_MARGIN_TOKENS = 256

    /** Shares of the available input budget. */
    const val SUMMARY_BUDGET_FRACTION = 0.25
    const val MEMORY_BUDGET_FRACTION = 0.10
    /** Most of the budget the text files of one message may take. */
    const val FILE_TEXT_BUDGET_FRACTION = 0.70
    /** Photos from earlier messages sent again with a new question. */
    const val MAX_HISTORY_IMAGES = 4

    /** Upper bound of history rows read from Room per request (older content lives in the summary). */
    const val MAX_HISTORY_ROWS = 200

    /** Messages always kept verbatim (never summarized away). */
    const val KEEP_RECENT_MESSAGES = 8

    /** Summarize when older unsummarized history exceeds this share of the model context (clamped). */
    const val SUMMARY_TRIGGER_FRACTION = 0.25
    const val SUMMARY_TRIGGER_MIN_TOKENS = 1_200
    const val SUMMARY_TRIGGER_MAX_TOKENS = 6_000

    /** Maximum input sent to a single summarization request (older chunks are handled first). */
    const val SUMMARY_MAX_INPUT_TOKENS = 6_000
    const val SUMMARY_MAX_OUTPUT_TOKENS = 700
    const val SUMMARY_TEMPERATURE = 0.2f

    /** Output limits per response-length preference. */
    const val CONCISE_MAX_TOKENS = 512
    const val BALANCED_MAX_TOKENS = 1_024
    const val DETAILED_MAX_TOKENS = 2_048

    /** Long-term memory. */
    const val MAX_MEMORIES_PER_REQUEST = 8
    const val MEMORY_MAX_LENGTH = 300
    const val MAX_STORED_MEMORIES = 200

    /** How often a streaming reply is checkpointed to Room (protects against process death). */
    const val STREAM_CHECKPOINT_MS = 1_500L

    /** Usage rows older than this are pruned. */
    const val USAGE_RETENTION_DAYS = 90
}

/** User preference for answer length; maps to an instruction and an output-token cap. */
enum class ResponseLength(val maxTokens: Int, val instruction: String?) {
    CONCISE(AiConfig.CONCISE_MAX_TOKENS, "Keep answers brief and to the point."),
    BALANCED(AiConfig.BALANCED_MAX_TOKENS, null),
    DETAILED(AiConfig.DETAILED_MAX_TOKENS, "Give thorough, detailed answers when the question warrants it.");

    companion object {
        fun fromName(name: String?): ResponseLength =
            entries.firstOrNull { it.name == name } ?: BALANCED
    }
}
