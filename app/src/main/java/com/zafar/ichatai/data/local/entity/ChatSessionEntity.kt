package com.zafar.ichatai.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A conversation. Columns added in schema v12 have SQL defaults so Migration 11→12 is purely additive.
 * `timestamp` keeps its historic name and means "last updated".
 */
@Entity(
    tableName = "chat_sessions",
    indices = [Index(value = ["isArchived", "isTopPinned", "isPinned", "timestamp"])]
)
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val timestamp: Long,
    val isPinned: Boolean = false,
    val isTopPinned: Boolean = false,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = timestamp,
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false,
    val modelId: String? = null,
    val systemPrompt: String? = null,
    val summary: String? = null,
    @ColumnInfo(defaultValue = "0") val summarizedUpToId: Long = 0,
    @ColumnInfo(defaultValue = "0") val summaryUpdatedAt: Long = 0,
    @ColumnInfo(defaultValue = "1") val memoryEnabled: Boolean = true,
    @ColumnInfo(defaultValue = "0") val titleIsCustom: Boolean = false
)
