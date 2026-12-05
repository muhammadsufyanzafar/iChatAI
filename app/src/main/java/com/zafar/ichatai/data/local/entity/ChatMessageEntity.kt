package com.zafar.ichatai.data.local.entity

import android.net.Uri
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

/** Lifecycle of a message row. Stored as text. */
object MessageStatus {
    /** Final, successfully generated (or user-written) message. The only status sent as context, with STOPPED. */
    const val COMPLETE = "COMPLETE"
    /** Assistant placeholder currently receiving a streamed reply. */
    const val STREAMING = "STREAMING"
    /** Generation failed; [ChatMessageEntity.errorMessage] holds a user-facing reason. Never sent as context. */
    const val ERROR = "ERROR"
    /** User stopped generation (or the app died mid-stream); partial content is kept. */
    const val STOPPED = "STOPPED"
}

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["sessionId", "timestamp", "id"])
    ]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val role: String,
    val content: String,
    val imageUris: List<Uri> = emptyList(),
    val timestamp: Long,
    @ColumnInfo(defaultValue = MessageStatus.COMPLETE) val status: String = MessageStatus.COMPLETE,
    val modelId: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    @ColumnInfo(defaultValue = "0") val usageEstimated: Boolean = false,
    val errorMessage: String? = null,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = timestamp
)

/** Full-text index over message content (external content table, kept in sync by Room triggers). */
@Fts4(contentEntity = ChatMessageEntity::class)
@Entity(tableName = "chat_messages_fts")
data class ChatMessageFts(
    val content: String
)
