package com.zafar.ichatai.ai

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import com.zafar.ichatai.network.ApiChatMessage
import com.zafar.ichatai.network.ApiRole

/** What one summarization call produced. */
data class SummaryResult(
    val summary: String,
    val title: String?,
    val memories: List<MemoryCandidate>
)

/** The slice of history a summarization should cover. */
data class SummaryPlan(
    val messages: List<HistoryMessage>,
    /** New value for `chat_sessions.summarizedUpToId` once the summary is saved. */
    val coversUpToId: Long
)

/**
 * Pure summarization policy and prompt construction (the network call lives in ChatEngine).
 *
 * Incremental: only messages after `summarizedUpToId` are considered, the newest
 * [AiConfig.KEEP_RECENT_MESSAGES] are never summarized, and the previous summary is folded into the
 * new one. Unchanged content is therefore never summarized twice.
 */
object SummaryLogic {

    fun triggerTokens(contextLength: Int): Int =
        (contextLength * AiConfig.SUMMARY_TRIGGER_FRACTION).toInt()
            .coerceIn(AiConfig.SUMMARY_TRIGGER_MIN_TOKENS, AiConfig.SUMMARY_TRIGGER_MAX_TOKENS)

    /**
     * Decides whether to summarize.
     * @param history completed history of the conversation, oldest → newest.
     * @param summarizedUpToId the id already covered by the current summary (0 = none).
     * @param contextWasTruncated true when the last request had to drop uncovered history.
     */
    fun plan(
        history: List<HistoryMessage>,
        summarizedUpToId: Long,
        contextLength: Int,
        contextWasTruncated: Boolean
    ): SummaryPlan? {
        val unsummarized = history.filter { it.id > summarizedUpToId }
        if (unsummarized.size <= AiConfig.KEEP_RECENT_MESSAGES) return null
        var candidates = unsummarized.dropLast(AiConfig.KEEP_RECENT_MESSAGES)

        // Never split a turn: if the last candidate is a user message, its reply is in the kept window.
        while (candidates.isNotEmpty() && candidates.last().role == ApiRole.USER) candidates = candidates.dropLast(1)
        if (candidates.isEmpty()) return null

        val tokens = candidates.sumOf { TokenEstimator.estimateMessage(it.content) }
        if (!contextWasTruncated && tokens < triggerTokens(contextLength)) return null

        // Cap one request's input; the next completed reply continues with the remainder.
        val chunk = mutableListOf<HistoryMessage>()
        var used = 0
        for (m in candidates) {
            val cost = TokenEstimator.estimateMessage(m.content)
            if (chunk.isNotEmpty() && used + cost > AiConfig.SUMMARY_MAX_INPUT_TOKENS) break
            chunk += m
            used += cost
        }
        while (chunk.size > 1 && chunk.last().role == ApiRole.USER) chunk.removeAt(chunk.lastIndex)
        return SummaryPlan(chunk, chunk.last().id)
    }

    fun buildPrompt(previousSummary: String?, plan: SummaryPlan, memoryEnabled: Boolean): List<ApiChatMessage> {
        val instructions = buildString {
            append("You maintain a compact running summary of a chat between a user and an AI assistant. ")
            append("Merge the previous summary with the new messages into ONE updated summary.\n")
            append("Summary rules: bullet points under the headings Goals, Key facts, Decisions, Technical details, ")
            append("Open questions, Preferences (omit empty headings). Keep names, numbers, versions, code identifiers and ")
            append("references exactly. No narrative, no greetings. Max 250 words. Write in the conversation's language.\n")
            append("Also give a short title (max 6 words) for the whole conversation.\n")
            if (memoryEnabled) {
                append("Also list at most 3 durable facts worth remembering about the USER across future chats ")
                append("(stable preferences, ongoing projects, standing instructions, facts they stated about themselves). ")
                append("Only facts the user explicitly stated. NEVER include health, religion, politics, sexuality, ethnicity, ")
                append("finances, passwords, identity numbers, contact details or precise location. Return [] if none.\n")
            }
            append("Reply with JSON only: {\"title\": string, \"summary\": string")
            if (memoryEnabled) append(", \"memories\": [{\"content\": string, \"category\": \"preference|instruction|project|fact\", \"importance\": 1-5}]")
            append("}")
        }
        val transcript = buildString {
            append("Previous summary:\n").append(previousSummary?.takeIf { it.isNotBlank() } ?: "(none)")
            append("\n\nNew messages:\n")
            plan.messages.forEach { m ->
                append(if (m.role == ApiRole.USER) "User: " else "Assistant: ")
                append(m.content.ifBlank { "[image]" }.take(4_000)).append("\n")
            }
        }
        return listOf(
            ApiChatMessage.text(ApiRole.SYSTEM, instructions),
            ApiChatMessage.text(ApiRole.USER, transcript)
        )
    }

    private data class RawSummary(
        @SerializedName("title") val title: String? = null,
        @SerializedName("summary") val summary: Any? = null,
        @SerializedName("memories") val memories: List<RawMemory>? = null
    )

    private data class RawMemory(
        @SerializedName("content") val content: String? = null,
        @SerializedName("category") val category: String? = null,
        @SerializedName("importance") val importance: Double? = null
    )

    /** Parses the model reply. Tolerates code fences and surrounding prose; falls back to plain text. */
    fun parse(reply: String, gson: Gson = Gson()): SummaryResult? {
        val text = reply.trim()
        if (text.isEmpty()) return null
        val json = extractJsonObject(text)
        if (json != null) {
            val raw = runCatching { gson.fromJson(json, RawSummary::class.java) }.getOrNull()
            val summary = when (val s = raw?.summary) {
                is String -> s
                null -> null
                else -> gson.toJson(s) // some models return the sections as an object
            }?.trim()
            if (raw != null && !summary.isNullOrBlank()) {
                return SummaryResult(
                    summary = summary,
                    title = TitleGenerator.sanitizeModelTitle(raw.title),
                    memories = raw.memories.orEmpty().mapNotNull { m ->
                        val content = m.content?.trim().orEmpty()
                        if (content.isEmpty()) null
                        else MemoryCandidate(content, MemoryCategory.normalize(m.category), (m.importance ?: 3.0).toInt())
                    }
                )
            }
        }
        // Not JSON: accept plain prose as the summary only if it looks like one (not a refusal or empty echo).
        if (json == null && text.length in 40..4_000 && !text.startsWith("{")) {
            return SummaryResult(summary = text, title = null, memories = emptyList())
        }
        return null
    }

    internal fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val candidate = text.substring(start, end + 1)
        return runCatching { JsonParser.parseString(candidate); candidate }.getOrNull()
    }
}
