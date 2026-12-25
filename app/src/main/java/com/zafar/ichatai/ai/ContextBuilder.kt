package com.zafar.ichatai.ai

import com.zafar.ichatai.network.ApiChatMessage
import com.zafar.ichatai.network.ApiContentPart
import com.zafar.ichatai.network.ApiFile
import com.zafar.ichatai.network.ApiImageUrl
import com.zafar.ichatai.network.ApiRole
import kotlin.math.max

/** A persisted, successfully completed message eligible to be sent as history. */
data class HistoryMessage(
    val id: Long,
    val role: String,
    val content: String,
    val imageCount: Int = 0,
    val fileNames: List<String> = emptyList(),
    /** Photos and files of this message to send again, so follow-up questions still see them. Empty: only mentioned. */
    val attachments: List<Attachment> = emptyList()
)

data class ContextInput(
    val systemPrompt: String,
    val summary: String?,
    /** Memories already ranked by relevance, most relevant first. */
    val memories: List<String>,
    /** Completed history of THIS conversation only, oldest → newest, excluding the current message. */
    val history: List<HistoryMessage>,
    val currentText: String,
    val currentAttachments: List<Attachment> = emptyList(),
    val contextLength: Int,
    val maxOutputTokens: Int
)

data class BuiltContext(
    val messages: List<ApiChatMessage>,
    val estimatedPromptTokens: Int,
    val includedHistoryCount: Int,
    val droppedHistoryCount: Int,
    /** Id of the oldest history message that was included, or null if none. */
    val oldestIncludedId: Long?,
    /** Id of the newest history message that did NOT fit, or null if nothing was dropped. */
    val newestDroppedId: Long?,
    val usedSummary: Boolean,
    val usedMemoryCount: Int,
    val inputBudget: Int
)

/**
 * Builds a token-budgeted OpenRouter request for one conversation turn.
 *
 * Pure and deterministic. All persistence and retrieval happen before this is called, which makes
 * the exact content the model receives fully unit-testable.
 */
object ContextBuilder {

    fun inputBudget(contextLength: Int, maxOutputTokens: Int): Int {
        val margin = max(AiConfig.MIN_SAFETY_MARGIN_TOKENS, (contextLength * AiConfig.SAFETY_MARGIN_FRACTION).toInt())
        return max(512, contextLength - maxOutputTokens - margin)
    }

    fun build(input: ContextInput): BuiltContext {
        val budget = inputBudget(input.contextLength, input.maxOutputTokens)

        // 1. Optional sections, each with its own cap.
        val summaryText = input.summary?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { truncateToTokens(it, (budget * AiConfig.SUMMARY_BUDGET_FRACTION).toInt()) }

        val memoryCap = (budget * AiConfig.MEMORY_BUDGET_FRACTION).toInt()
        val memoryLines = mutableListOf<String>()
        var memoryTokens = 0
        for (memory in input.memories.take(AiConfig.MAX_MEMORIES_PER_REQUEST)) {
            val line = "- " + memory.trim()
            val cost = TokenEstimator.estimate(line) + 1
            if (memoryTokens + cost > memoryCap) break
            memoryLines += line
            memoryTokens += cost
        }

        val systemText = buildString {
            append(input.systemPrompt.trim())
            if (memoryLines.isNotEmpty()) {
                append("\n\nWhat you know about the user (long-term memory; use only when relevant, never mention this list):\n")
                append(memoryLines.joinToString("\n"))
            }
            if (summaryText != null) {
                append("\n\nSummary of earlier parts of this conversation (older messages are not shown):\n")
                append(summaryText)
            }
        }
        val systemMessage = ApiChatMessage.text(ApiRole.SYSTEM, systemText)
        val currentText = withFileText(input.currentText, input.currentAttachments, (budget * AiConfig.FILE_TEXT_BUDGET_FRACTION).toInt())
        val currentMessage = ApiChatMessage.withParts(ApiRole.USER, currentText, parts(input.currentAttachments))

        val fixedTokens = TokenEstimator.estimateMessage(systemText) +
            TokenEstimator.estimateMessage(currentText) + uploadTokens(input.currentAttachments)

        // 2. History, newest → oldest, by whole turns, while it fits.
        val turns = groupIntoTurns(input.history)
        var remaining = budget - fixedTokens
        val includedTurns = ArrayDeque<List<HistoryMessage>>()
        fun cost(turn: List<HistoryMessage>) =
            turn.sumOf { TokenEstimator.estimateMessage(historyText(it)) + uploadTokens(it.attachments) }
        var newestDroppedId: Long? = null
        for (full in turns.asReversed()) {
            // Too big with its attachments? Then keep at least the words.
            val turn = if (cost(full) <= remaining) full else full.map { it.copy(attachments = emptyList()) }
            val cost = cost(turn)
            if (cost > remaining) {
                newestDroppedId = turn.last().id
                break
            }
            includedTurns.addFirst(turn)
            remaining -= cost
        }

        val includedHistory = includedTurns.flatten()
        val historyMessages = includedHistory.map { msg ->
            ApiChatMessage.withParts(msg.role, historyText(msg), parts(msg.attachments))
        }
        val eligibleCount = turns.sumOf { it.size }

        return BuiltContext(
            messages = listOf(systemMessage) + historyMessages + currentMessage,
            estimatedPromptTokens = budget - remaining,
            includedHistoryCount = includedHistory.size,
            droppedHistoryCount = eligibleCount - includedHistory.size,
            oldestIncludedId = includedHistory.firstOrNull()?.id,
            newestDroppedId = newestDroppedId,
            usedSummary = summaryText != null,
            usedMemoryCount = memoryLines.size,
            inputBudget = budget
        )
    }

    /**
     * Groups history into complete user→assistant turns, oldest first.
     * - A user message with no assistant reply (failed turn) is dropped, so the model never sees two
     *   consecutive user turns from history.
     * - Assistant messages without a preceding user message (e.g. legacy data) are dropped.
     */
    internal fun groupIntoTurns(history: List<HistoryMessage>): List<List<HistoryMessage>> {
        val turns = mutableListOf<List<HistoryMessage>>()
        var pendingUser: HistoryMessage? = null
        val replies = mutableListOf<HistoryMessage>()

        fun closeTurn() {
            val user = pendingUser
            if (user != null && replies.isNotEmpty()) {
                // Keep only the last reply of a turn: older duplicates come from legacy regenerations.
                turns += listOf(user, replies.last())
            }
            pendingUser = null
            replies.clear()
        }

        for (msg in history) {
            when (msg.role) {
                ApiRole.USER -> {
                    closeTurn()
                    pendingUser = msg
                }
                ApiRole.ASSISTANT -> if (pendingUser != null && msg.content.isNotBlank()) replies += msg
            }
        }
        closeTurn()
        return turns
    }

    private fun historyText(msg: HistoryMessage): String {
        if (msg.attachments.isNotEmpty()) return withFileText(msg.content.ifBlank { "[see attachments]" }, msg.attachments, Int.MAX_VALUE)
        val notes = listOfNotNull(
            if (msg.imageCount > 0) "[${msg.imageCount} image${if (msg.imageCount > 1) "s" else ""} attached earlier]" else null,
            if (msg.fileNames.isNotEmpty()) "[attached earlier: ${msg.fileNames.joinToString()}]" else null
        ).joinToString("\n")
        return when {
            msg.content.isBlank() -> notes.ifEmpty { "[empty]" }
            notes.isEmpty() -> msg.content
            else -> "$notes\n${msg.content}"
        }
    }

    /** Text files travel inside the message, before the question, cut to [maxTokens] altogether. */
    private fun withFileText(text: String, attachments: List<Attachment>, maxTokens: Int): String = buildString {
        var left = maxTokens
        attachments.filterIsInstance<Attachment.Text>().forEach { file ->
            val content = truncateToTokens(file.text, left)
            left -= TokenEstimator.estimate(content)
            append("<file name=\"").append(file.name).append("\">\n").append(content)
            if (content.length < file.text.length) append("\n[This file was too long: the rest was not sent.]")
            append("\n</file>\n\n")
        }
        append(text)
    }

    private fun parts(attachments: List<Attachment>): List<ApiContentPart> = attachments.mapNotNull {
        when (it) {
            is Attachment.Image -> ApiContentPart(type = "image_url", imageUrl = ApiImageUrl(it.dataUrl))
            is Attachment.Pdf -> ApiContentPart(type = "file", file = ApiFile(it.name, it.dataUrl))
            is Attachment.Text -> null
        }
    }

    private fun uploadTokens(attachments: List<Attachment>): Int = attachments.sumOf {
        when (it) {
            is Attachment.Image -> TokenEstimator.IMAGE_TOKENS
            is Attachment.Pdf -> it.pages * TokenEstimator.PDF_PAGE_TOKENS
            is Attachment.Text -> 0 // counted as part of the message text
        }
    }

    /** Cuts [text] so its estimate fits [maxTokens], keeping the start (summaries are ordered by importance). */
    internal fun truncateToTokens(text: String, maxTokens: Int): String {
        if (maxTokens <= 0) return ""
        if (TokenEstimator.estimate(text) <= maxTokens) return text
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (TokenEstimator.estimate(text.substring(0, mid)) <= maxTokens - 2) low = mid else high = mid - 1
        }
        return text.substring(0, low).trimEnd() + " …"
    }
}
