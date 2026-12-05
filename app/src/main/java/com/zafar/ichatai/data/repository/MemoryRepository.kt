package com.zafar.ichatai.data.repository

import com.zafar.ichatai.ai.AiConfig
import com.zafar.ichatai.ai.MemoryCandidate
import com.zafar.ichatai.ai.MemoryCategory
import com.zafar.ichatai.ai.MemoryExtractor
import com.zafar.ichatai.ai.MemoryItem
import com.zafar.ichatai.ai.MemoryRetriever
import com.zafar.ichatai.data.local.dao.MemoryDao
import com.zafar.ichatai.data.local.dao.UsageDao
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.local.entity.ModelUsageTotals
import com.zafar.ichatai.data.local.entity.UsageRecordEntity
import com.zafar.ichatai.data.local.entity.UsageTotals
import kotlinx.coroutines.flow.Flow

/** Long-term memory storage and retrieval. Reads the table on every request, so deletions take effect immediately. */
class MemoryRepository(
    private val dao: MemoryDao,
    private val clock: () -> Long = System::currentTimeMillis
) {
    fun observeAll(): Flow<List<MemoryEntity>> = dao.observeAll()

    suspend fun getAll(): List<MemoryEntity> = dao.getAll()

    /** Relevant, enabled, non-expired memories for [query]. */
    suspend fun retrieve(query: String): List<MemoryEntity> {
        val active = dao.getActive(clock())
        if (active.isEmpty()) return emptyList()
        val byId = active.associateBy { it.id }
        return MemoryRetriever.rank(
            memories = active.map { MemoryItem(it.id, it.content, it.category, it.importance, it.updatedAt) },
            query = query,
            now = clock()
        ).mapNotNull { byId[it.id] }
    }

    /** Stores an explicit "remember …" request. Returns the new id, or null if it duplicated an existing memory. */
    suspend fun addExplicit(content: String, sourceSessionId: Long?): Long? {
        val existing = dao.getAll()
        if (existing.any { MemoryExtractor.isDuplicate(it.content, content) }) return null
        return insert(content, MemoryCategory.NOTE, importance = 4, confidence = 1f, sourceSessionId, confirmed = true)
    }

    /** Stores summarizer candidates after on-device filtering (sensitive data, duplicates). */
    suspend fun addCandidates(candidates: List<MemoryCandidate>, sourceSessionId: Long?): Int {
        val accepted = MemoryExtractor.filterCandidates(candidates, dao.getAll().map { it.content })
        accepted.forEach { insert(it.content, it.category, it.importance, confidence = 0.7f, sourceSessionId, confirmed = false) }
        if (accepted.isNotEmpty()) dao.trimTo(AiConfig.MAX_STORED_MEMORIES)
        return accepted.size
    }

    suspend fun addManual(content: String, category: String): Long =
        insert(content.trim().take(AiConfig.MEMORY_MAX_LENGTH), MemoryCategory.normalize(category), 4, 1f, null, confirmed = true)

    suspend fun update(memory: MemoryEntity, content: String, category: String) = dao.update(
        memory.copy(
            content = content.trim().take(AiConfig.MEMORY_MAX_LENGTH),
            category = MemoryCategory.normalize(category),
            isUserConfirmed = true,
            confidence = 1f,
            updatedAt = clock()
        )
    )

    suspend fun setEnabled(id: Long, enabled: Boolean) = dao.setEnabled(id, enabled, clock())

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun deleteAll() = dao.deleteAll()

    suspend fun purgeExpired() = dao.deleteExpired(clock())

    private suspend fun insert(
        content: String,
        category: String,
        importance: Int,
        confidence: Float,
        sourceSessionId: Long?,
        confirmed: Boolean
    ): Long {
        val now = clock()
        return dao.insert(
            MemoryEntity(
                content = content, category = category, sourceSessionId = sourceSessionId,
                importance = importance, confidence = confidence, createdAt = now, updatedAt = now,
                isUserConfirmed = confirmed, isEnabled = true
            )
        )
    }
}

/** Token usage records (provider-reported or estimated). */
class UsageRepository(
    private val dao: UsageDao,
    private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun record(
        sessionId: Long?,
        modelId: String,
        kind: String,
        promptTokens: Int,
        completionTokens: Int,
        isEstimated: Boolean,
        status: String
    ) = dao.insert(
        UsageRecordEntity(
            sessionId = sessionId, modelId = modelId, kind = kind, promptTokens = promptTokens,
            completionTokens = completionTokens, totalTokens = promptTokens + completionTokens,
            isEstimated = isEstimated, status = status, timestamp = clock()
        )
    )

    fun observeTotalsSince(since: Long): Flow<UsageTotals> = dao.observeTotalsSince(since)

    fun observeByModelSince(since: Long): Flow<List<ModelUsageTotals>> = dao.observeByModelSince(since)

    fun observeErrorsSince(since: Long): Flow<Int> = dao.observeErrorsSince(since)

    suspend fun prune() = dao.deleteOlderThan(clock() - AiConfig.USAGE_RETENTION_DAYS * 86_400_000L)

    suspend fun deleteAll() = dao.deleteAll()

    companion object {
        const val KIND_CHAT = "CHAT"
        const val KIND_SUMMARY = "SUMMARY"
        const val STATUS_SUCCESS = "SUCCESS"
        const val STATUS_ERROR = "ERROR"
        const val STATUS_CANCELLED = "CANCELLED"
    }
}
