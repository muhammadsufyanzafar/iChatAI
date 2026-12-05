package com.zafar.ichatai.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A long-term memory about the user. Created only by explicit request, by the user, or (filtered)
 * from summarization; never from every message. See docs/AI_MEMORY_DESIGN.md.
 */
@Entity(
    tableName = "memories",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceSessionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["sourceSessionId"]),
        Index(value = ["isEnabled", "importance"])
    ]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val category: String,
    val sourceSessionId: Long? = null,
    @ColumnInfo(defaultValue = "3") val importance: Int = 3,
    @ColumnInfo(defaultValue = "1.0") val confidence: Float = 1f,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val expiresAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val isUserConfirmed: Boolean = false,
    @ColumnInfo(defaultValue = "1") val isEnabled: Boolean = true
)

/** One AI request's token usage. Provider-reported when available, otherwise estimated. */
@Entity(
    tableName = "usage_records",
    indices = [Index(value = ["timestamp"])]
)
data class UsageRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long? = null,
    val modelId: String,
    /** CHAT or SUMMARY. */
    val kind: String,
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int,
    val isEstimated: Boolean,
    /** SUCCESS, ERROR or CANCELLED. */
    val status: String,
    val timestamp: Long = System.currentTimeMillis()
)

/** Aggregated usage row for the dashboard. */
data class UsageTotals(
    val requests: Int,
    val promptTokens: Long,
    val completionTokens: Long,
    val totalTokens: Long,
    val estimatedRequests: Int
)

data class ModelUsageTotals(
    val modelId: String,
    val requests: Int,
    val totalTokens: Long
)
