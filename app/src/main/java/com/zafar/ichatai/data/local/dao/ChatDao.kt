package com.zafar.ichatai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.zafar.ichatai.data.local.entity.ChatMessageEntity
import com.zafar.ichatai.data.local.entity.ChatSessionEntity
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.data.local.entity.MessageStatus
import kotlinx.coroutines.flow.Flow

/**
 * Conversations and messages.
 *
 * IMPORTANT: never use `OnConflictStrategy.REPLACE` on `chat_sessions`. SQLite implements REPLACE as
 * DELETE + INSERT, which fires `ON DELETE CASCADE` and wipes every message of the session. Use
 * [updateSession] / [upsertSession] instead (both are real UPDATEs for existing rows).
 */
@Dao
interface ChatDao {

    // ------------------------------------------------------------------ sessions

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(session: ChatSessionEntity): Long

    @Update
    suspend fun updateSession(session: ChatSessionEntity)

    /** Insert-or-update without DELETE (safe for parents with cascading children). */
    @Upsert
    suspend fun upsertSession(session: ChatSessionEntity): Long

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: Long): ChatSessionEntity?

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId")
    fun observeSession(sessionId: Long): Flow<ChatSessionEntity?>

    @Query("SELECT * FROM chat_sessions ORDER BY isPinned DESC, timestamp DESC")
    fun getAllSessions(): Flow<List<ChatSessionEntity>>

    @Query("UPDATE chat_sessions SET timestamp = :now WHERE id = :sessionId")
    suspend fun touchSession(sessionId: Long, now: Long)

    @Query("UPDATE chat_sessions SET title = :title, titleIsCustom = :isCustom WHERE id = :sessionId")
    suspend fun updateTitle(sessionId: Long, title: String, isCustom: Boolean)

    @Query("UPDATE chat_sessions SET title = :title WHERE id = :sessionId AND titleIsCustom = 0")
    suspend fun updateTitleIfNotCustom(sessionId: Long, title: String)

    @Query("UPDATE chat_sessions SET isPinned = :isPinned WHERE id = :sessionId")
    suspend fun updatePinnedStatus(sessionId: Long, isPinned: Boolean)

    @Query("UPDATE chat_sessions SET isTopPinned = :isTopPinned WHERE id = :sessionId")
    suspend fun updateTopPinnedStatus(sessionId: Long, isTopPinned: Boolean)

    @Query("UPDATE chat_sessions SET isArchived = :archived WHERE id = :sessionId")
    suspend fun updateArchived(sessionId: Long, archived: Boolean)

    @Query("UPDATE chat_sessions SET modelId = :modelId WHERE id = :sessionId")
    suspend fun updateModel(sessionId: Long, modelId: String?)

    @Query("UPDATE chat_sessions SET systemPrompt = :prompt WHERE id = :sessionId")
    suspend fun updateSystemPrompt(sessionId: Long, prompt: String?)

    @Query("UPDATE chat_sessions SET memoryEnabled = :enabled WHERE id = :sessionId")
    suspend fun updateMemoryEnabled(sessionId: Long, enabled: Boolean)

    @Query("UPDATE chat_sessions SET summary = :summary, summarizedUpToId = :upToId, summaryUpdatedAt = :now WHERE id = :sessionId")
    suspend fun updateSummary(sessionId: Long, summary: String?, upToId: Long, now: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAllSessions()

    @Query("SELECT * FROM chat_sessions")
    suspend fun getAllSessionsList(): List<ChatSessionEntity>

    @Query("SELECT COUNT(*) FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun countMessages(sessionId: Long): Int

    // ------------------------------------------------------------------ session lists (history, drawer)

    @Query(
        """
        SELECT s.*, (SELECT COUNT(*) FROM chat_messages m WHERE m.sessionId = s.id) AS messageCount
        FROM chat_sessions s
        WHERE s.isArchived = :archived
        ORDER BY s.isTopPinned DESC, s.isPinned DESC, s.timestamp DESC
        """
    )
    fun observeSessionsWithCount(archived: Boolean = false): Flow<List<ChatSessionWithCount>>

    /** Title (LIKE) or message content (FTS prefix match). [ftsQuery] must already be sanitized. */
    @Query(
        """
        SELECT s.*, (SELECT COUNT(*) FROM chat_messages m WHERE m.sessionId = s.id) AS messageCount
        FROM chat_sessions s
        WHERE s.isArchived = :archived AND (
            s.title LIKE '%' || :query || '%'
            OR s.id IN (
                SELECT m.sessionId FROM chat_messages m
                JOIN chat_messages_fts f ON f.docid = m.id
                WHERE chat_messages_fts MATCH :ftsQuery
            )
        )
        ORDER BY s.isTopPinned DESC, s.isPinned DESC, s.timestamp DESC
        """
    )
    fun searchSessionsWithCount(query: String, ftsQuery: String, archived: Boolean = false): Flow<List<ChatSessionWithCount>>

    @Query(
        """
        SELECT s.*, (SELECT COUNT(*) FROM chat_messages m WHERE m.sessionId = s.id) AS messageCount
        FROM chat_sessions s
        WHERE s.isPinned = 1 AND (
            :query = '' OR s.title LIKE '%' || :query || '%'
            OR s.id IN (
                SELECT m.sessionId FROM chat_messages m
                JOIN chat_messages_fts f ON f.docid = m.id
                WHERE chat_messages_fts MATCH :ftsQuery
            )
        )
        ORDER BY s.isTopPinned DESC, s.timestamp DESC
        """
    )
    fun searchFavoriteSessions(query: String, ftsQuery: String): Flow<List<ChatSessionWithCount>>

    // ------------------------------------------------------------------ messages

    @Insert
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Insert
    suspend fun insertMessages(messages: List<ChatMessageEntity>)

    @Update
    suspend fun updateMessage(message: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages WHERE id = :id")
    suspend fun getMessage(id: Long): ChatMessageEntity?

    /** Newest [limit] messages of a session, returned oldest → newest. */
    @Query(
        """
        SELECT * FROM (
            SELECT * FROM chat_messages WHERE sessionId = :sessionId
            ORDER BY timestamp DESC, id DESC LIMIT :limit
        ) ORDER BY timestamp ASC, id ASC
        """
    )
    fun observeRecentMessages(sessionId: Long, limit: Int): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    fun getMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessagesListBySessionId(sessionId: Long): List<ChatMessageEntity>

    /**
     * Context candidates: completed (or stopped, non-empty) messages of ONE session strictly before
     * [beforeId], newest [limit], returned oldest → newest.
     */
    @Query(
        """
        SELECT * FROM (
            SELECT * FROM chat_messages
            WHERE sessionId = :sessionId AND id < :beforeId
              AND (status = 'COMPLETE' OR (status = 'STOPPED' AND content != ''))
            ORDER BY timestamp DESC, id DESC LIMIT :limit
        ) ORDER BY timestamp ASC, id ASC
        """
    )
    suspend fun getContextMessages(sessionId: Long, beforeId: Long, limit: Int): List<ChatMessageEntity>

    /** Streaming checkpoint. Only applies while the row is still STREAMING, so it can never overwrite a final reply. */
    @Query("UPDATE chat_messages SET content = :content, updatedAt = :now WHERE id = :id AND status = 'STREAMING'")
    suspend fun updateMessageContent(id: Long, content: String, now: Long)

    @Query(
        """
        UPDATE chat_messages SET content = :content, status = :status, modelId = :modelId,
            promptTokens = :promptTokens, completionTokens = :completionTokens,
            usageEstimated = :usageEstimated, errorMessage = :errorMessage, updatedAt = :now
        WHERE id = :id
        """
    )
    suspend fun finalizeMessage(
        id: Long,
        content: String,
        status: String,
        modelId: String?,
        promptTokens: Int?,
        completionTokens: Int?,
        usageEstimated: Boolean,
        errorMessage: String?,
        now: Long
    )

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND id > :afterId")
    suspend fun deleteMessagesAfter(sessionId: Long, afterId: Long)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: Long)

    @Query("DELETE FROM chat_messages")
    suspend fun deleteAllMessages()

    @Query("SELECT * FROM chat_messages ORDER BY sessionId ASC, timestamp ASC, id ASC")
    suspend fun getAllMessagesList(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE imageUris != ''")
    suspend fun getMessagesWithAttachments(): List<ChatMessageEntity>

    /** Messages left STREAMING by a process death: keep partial text as STOPPED, otherwise mark ERROR. */
    @Query("UPDATE chat_messages SET status = 'STOPPED' WHERE status = 'STREAMING' AND content != ''")
    suspend fun recoverInterruptedWithContent(): Int

    @Query("UPDATE chat_messages SET status = 'ERROR', errorMessage = :reason WHERE status = 'STREAMING' AND content = ''")
    suspend fun recoverInterruptedEmpty(reason: String): Int

    @Transaction
    suspend fun recoverInterrupted(reason: String) {
        recoverInterruptedWithContent()
        recoverInterruptedEmpty(reason)
    }

    @Query("SELECT COUNT(*) FROM chat_messages WHERE status = '${MessageStatus.STREAMING}'")
    suspend fun countStreaming(): Int
}
