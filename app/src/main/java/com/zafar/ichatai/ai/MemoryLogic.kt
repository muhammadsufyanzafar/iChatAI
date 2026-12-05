package com.zafar.ichatai.ai

import kotlin.math.ln
import kotlin.math.sqrt

/** Memory categories. Stored as strings so new categories never need a migration. */
object MemoryCategory {
    const val PREFERENCE = "preference"
    const val INSTRUCTION = "instruction"
    const val PROJECT = "project"
    const val FACT = "fact"
    const val NOTE = "note"

    val ALL = listOf(PREFERENCE, INSTRUCTION, PROJECT, FACT, NOTE)

    fun normalize(raw: String?): String = raw?.trim()?.lowercase()?.takeIf { it in ALL } ?: FACT
}

/** A memory as seen by the pure retrieval logic. */
data class MemoryItem(
    val id: Long,
    val content: String,
    val category: String,
    val importance: Int,
    val updatedAt: Long
)

data class MemoryCandidate(val content: String, val category: String, val importance: Int)

/**
 * Detects explicit "remember …" requests and filters/deduplicates memory candidates. All on-device;
 * no AI call is ever made just to extract memories.
 */
object MemoryExtractor {

    private val explicitPattern = Regex(
        "^\\s*(?:please\\s+)?(?:remember|don'?t forget|do not forget|keep in mind|note)\\s*(?:that|:|,|-)?\\s+(.{3,})",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /** Words that indicate sensitive personal data we must not store as memory. */
    private val sensitiveTerms = listOf(
        "password", "passcode", "pin code", "otp", "cvv", "credit card", "debit card", "card number",
        "bank account", "iban", "routing number", "social security", "ssn", "passport number",
        "national id", "cnic", "api key", "secret key", "private key", "seed phrase",
        "diagnos", "disease", "hiv", "cancer", "depress", "medication", "pregnan", "therapy",
        "religio", "sexual orientation", "gay", "lesbian", "bisexual", "transgender",
        "political party", "ethnicity", "race:", "criminal record", "home address"
    )
    /** Terms must start at a word boundary ("hiv" must not match "archive", "otp" not "hotpot"). */
    private val sensitivePattern = Regex(
        sensitiveTerms.joinToString("|", prefix = "(?<![\\p{L}\\p{N}])(?:", postfix = ")") { Regex.escape(it) },
        RegexOption.IGNORE_CASE
    )
    private val longDigits = Regex("\\d[\\d\\s-]{7,}\\d")
    private val email = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+")

    /** Returns the text the user asked to remember, or null if this is not an explicit request. */
    fun explicitRequest(message: String): String? {
        val match = explicitPattern.find(message) ?: return null
        val content = match.groupValues[1].trim().trimEnd('.', '!').take(AiConfig.MEMORY_MAX_LENGTH)
        return content.takeIf { it.length >= 3 && !isSensitive(it) }
    }

    fun isSensitive(text: String): Boolean {
        return sensitivePattern.containsMatchIn(text) || longDigits.containsMatchIn(text) || email.containsMatchIn(text)
    }

    /** Validates model-proposed candidates: sane length, not sensitive, not duplicates of existing memories. */
    fun filterCandidates(candidates: List<MemoryCandidate>, existing: List<String>): List<MemoryCandidate> {
        val accepted = mutableListOf<MemoryCandidate>()
        for (c in candidates) {
            val content = c.content.trim().take(AiConfig.MEMORY_MAX_LENGTH)
            if (content.length < 8) continue
            if (isSensitive(content)) continue
            if ((existing + accepted.map { it.content }).any { isDuplicate(it, content) }) continue
            accepted += c.copy(content = content, category = MemoryCategory.normalize(c.category), importance = c.importance.coerceIn(1, 5))
        }
        return accepted.take(5)
    }

    fun isDuplicate(a: String, b: String): Boolean {
        val ta = TextTerms.terms(a)
        val tb = TextTerms.terms(b)
        if (ta.isEmpty() || tb.isEmpty()) return a.trim().equals(b.trim(), ignoreCase = true)
        val intersection = ta.intersect(tb).size.toDouble()
        val union = ta.union(tb).size.toDouble()
        return intersection / union >= 0.7
    }
}

/**
 * Ranks memories by lexical relevance to the current message. Standing preferences/instructions with
 * high importance are always included. No embeddings: see AI_MEMORY_DESIGN.md for the trade-off.
 */
object MemoryRetriever {

    fun rank(memories: List<MemoryItem>, query: String, limit: Int = AiConfig.MAX_MEMORIES_PER_REQUEST, now: Long = System.currentTimeMillis()): List<MemoryItem> {
        if (memories.isEmpty()) return emptyList()
        val queryTerms = TextTerms.terms(query)

        val alwaysOn = memories.filter {
            it.importance >= 4 && (it.category == MemoryCategory.PREFERENCE || it.category == MemoryCategory.INSTRUCTION)
        }

        val scored = memories.asSequence()
            .filterNot { it in alwaysOn }
            .map { it to score(it, queryTerms, now) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .toList()

        return (alwaysOn.sortedByDescending { it.importance } + scored).distinctBy { it.id }.take(limit)
    }

    internal fun score(memory: MemoryItem, queryTerms: Set<String>, now: Long): Double {
        if (queryTerms.isEmpty()) return 0.0
        val memoryTerms = TextTerms.terms(memory.content)
        if (memoryTerms.isEmpty()) return 0.0
        val overlap = memoryTerms.count { term -> queryTerms.any { q -> q == term || (q.length > 4 && term.startsWith(q.take(5))) } }
        if (overlap == 0) return 0.0
        val relevance = overlap / sqrt(memoryTerms.size.toDouble())
        val importance = 1.0 + memory.importance / 5.0
        val ageDays = ((now - memory.updatedAt).coerceAtLeast(0) / 86_400_000.0)
        val recency = 1.0 / (1.0 + ln(1.0 + ageDays / 30.0))
        return relevance * importance * (0.8 + 0.2 * recency)
    }
}

/** Tiny tokenizer shared by retrieval and de-duplication. */
object TextTerms {
    private val stopWords = setOf(
        "the", "a", "an", "and", "or", "but", "is", "are", "was", "were", "be", "been", "to", "of", "in",
        "on", "at", "for", "with", "about", "as", "by", "it", "its", "this", "that", "these", "those",
        "i", "me", "my", "you", "your", "we", "our", "he", "she", "they", "them", "his", "her", "their",
        "what", "which", "who", "how", "why", "when", "where", "do", "does", "did", "can", "could",
        "would", "should", "will", "please", "user", "users", "likes", "like", "want", "wants", "have", "has"
    )

    fun terms(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 1 && it !in stopWords }
            .map { stem(it) }
            .toSet()

    private fun stem(word: String): String = when {
        word.length > 5 && word.endsWith("ing") -> word.dropLast(3)
        word.length > 4 && word.endsWith("es") -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }
}
