package com.zafar.ichatai.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.dao.ChatDao
import com.zafar.ichatai.data.local.entity.ChatMessageEntity
import com.zafar.ichatai.data.local.entity.ChatSessionEntity
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.network.ApiRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Ids produced by appending a user turn. */
data class TurnIds(val sessionId: Long, val userMessageId: Long, val assistantMessageId: Long)

/**
 * Conversations and messages. Every multi-statement change runs in a transaction so a crash can never
 * leave a half-written turn.
 */
class ChatRepository(
    private val database: AppDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val deleteFiles: (List<Uri>) -> Unit = {}
) {
    private val dao: ChatDao = database.chatDao()

    // ------------------------------------------------------------------ observation

    fun observeSession(sessionId: Long): Flow<ChatSessionEntity?> = dao.observeSession(sessionId)

    fun observeRecentMessages(sessionId: Long, limit: Int): Flow<List<ChatMessageEntity>> =
        dao.observeRecentMessages(sessionId, limit)

    fun observeSessions(archived: Boolean = false): Flow<List<ChatSessionWithCount>> =
        dao.observeSessionsWithCount(archived)

    fun searchSessions(query: String, archived: Boolean = false): Flow<List<ChatSessionWithCount>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return dao.observeSessionsWithCount(archived)
        return dao.searchSessionsWithCount(trimmed, toFtsQuery(trimmed), archived)
    }

    fun searchFavoriteSessions(query: String): Flow<List<ChatSessionWithCount>> {
        val trimmed = query.trim()
        return dao.searchFavoriteSessions(trimmed, toFtsQuery(trimmed))
    }

    fun getAllSessions(): Flow<List<ChatSessionEntity>> = dao.getAllSessions()

    fun getMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>> = dao.getMessagesForSession(sessionId)

    suspend fun getSessionById(sessionId: Long): ChatSessionEntity? = dao.getSessionById(sessionId)

    suspend fun getMessage(id: Long): ChatMessageEntity? = dao.getMessage(id)

    suspend fun getMessagesListBySessionId(sessionId: Long): List<ChatMessageEntity> =
        dao.getMessagesListBySessionId(sessionId)

    /** Completed history of one session before [beforeId] (exclusive), newest [limit], oldest → newest. */
    suspend fun getContextMessages(sessionId: Long, beforeId: Long, limit: Int): List<ChatMessageEntity> =
        dao.getContextMessages(sessionId, beforeId, limit)

    // ------------------------------------------------------------------ turns

    /**
     * Atomically: creates the session if needed, stores the user's message, and inserts an assistant
     * placeholder (STREAMING). The user message is therefore persisted *before* any network call.
     */
    suspend fun appendUserTurn(
        sessionId: Long?,
        text: String,
        imageUris: List<Uri>,
        newSessionTitle: String,
        modelId: String
    ): TurnIds = database.withTransaction {
        val now = clock()
        val sid = sessionId ?: dao.insertSession(
            ChatSessionEntity(title = newSessionTitle, timestamp = now, createdAt = now)
        )
        val userId = dao.insertMessage(
            ChatMessageEntity(
                sessionId = sid, role = ApiRole.USER, content = text, imageUris = imageUris,
                timestamp = now, status = MessageStatus.COMPLETE, updatedAt = now
            )
        )
        val assistantId = dao.insertMessage(
            ChatMessageEntity(
                sessionId = sid, role = ApiRole.ASSISTANT, content = "", timestamp = now + 1,
                status = MessageStatus.STREAMING, modelId = modelId, updatedAt = now + 1
            )
        )
        dao.touchSession(sid, now)
        TurnIds(sid, userId, assistantId)
    }

    /** Re-opens an existing assistant message (regenerate / retry) as an empty STREAMING placeholder. */
    suspend fun resetAssistantMessage(messageId: Long, modelId: String) = database.withTransaction {
        val msg = dao.getMessage(messageId) ?: return@withTransaction
        dao.updateMessage(
            msg.copy(
                content = "", status = MessageStatus.STREAMING, modelId = modelId, promptTokens = null,
                completionTokens = null, usageEstimated = false, errorMessage = null, updatedAt = clock()
            )
        )
        // Anything after this reply belongs to an obsolete branch of the conversation.
        dao.deleteMessagesAfter(msg.sessionId, msg.id)
        invalidateSummaryFrom(msg.sessionId, msg.id)
        dao.touchSession(msg.sessionId, clock())
    }

    /**
     * Edit-and-resend: replaces the user message text, deletes everything after it and appends a new
     * assistant placeholder. Returns the placeholder id.
     */
    suspend fun editUserMessage(userMessageId: Long, newText: String, modelId: String): TurnIds? =
        database.withTransaction {
            val msg = dao.getMessage(userMessageId) ?: return@withTransaction null
            if (msg.role != ApiRole.USER) return@withTransaction null
            val now = clock()
            dao.deleteMessagesAfter(msg.sessionId, msg.id)
            dao.updateMessage(msg.copy(content = newText, updatedAt = now))
            val assistantId = dao.insertMessage(
                ChatMessageEntity(
                    sessionId = msg.sessionId, role = ApiRole.ASSISTANT, content = "",
                    timestamp = maxOf(now, msg.timestamp + 1), status = MessageStatus.STREAMING,
                    modelId = modelId, updatedAt = now
                )
            )
            invalidateSummaryFrom(msg.sessionId, msg.id)
            dao.touchSession(msg.sessionId, now)
            TurnIds(msg.sessionId, msg.id, assistantId)
        }

    suspend fun checkpointStreaming(messageId: Long, content: String) =
        dao.updateMessageContent(messageId, content, clock())

    suspend fun finalizeAssistant(
        messageId: Long,
        content: String,
        status: String,
        modelId: String?,
        promptTokens: Int?,
        completionTokens: Int?,
        usageEstimated: Boolean,
        errorMessage: String?
    ) = database.withTransaction {
        dao.finalizeMessage(messageId, content, status, modelId, promptTokens, completionTokens, usageEstimated, errorMessage, clock())
        dao.getMessage(messageId)?.let { dao.touchSession(it.sessionId, clock()) }
    }

    /** Marks replies left STREAMING by a process death. Called once at start-up. */
    suspend fun recoverInterrupted(reason: String) = dao.recoverInterrupted(reason)

    /** A summary covering deleted/edited messages is stale: drop it so it is rebuilt from real messages. */
    private suspend fun invalidateSummaryFrom(sessionId: Long, messageId: Long) {
        val session = dao.getSessionById(sessionId) ?: return
        if (session.summarizedUpToId >= messageId) {
            dao.updateSummary(sessionId, null, 0, clock())
        }
    }

    // ------------------------------------------------------------------ session management

    suspend fun createNewSession(title: String): Long {
        val now = clock()
        return dao.insertSession(ChatSessionEntity(title = title, timestamp = now, createdAt = now))
    }

    /** Safe update (never REPLACE: see ChatDao). */
    suspend fun updateSession(session: ChatSessionEntity) = dao.updateSession(session)

    suspend fun saveSummary(sessionId: Long, summary: String, upToId: Long) =
        dao.updateSummary(sessionId, summary, upToId, clock())

    suspend fun rename(sessionId: Long, title: String) = dao.updateTitle(sessionId, title.trim(), isCustom = true)

    suspend fun setGeneratedTitle(sessionId: Long, title: String) = dao.updateTitleIfNotCustom(sessionId, title)

    suspend fun updatePinnedStatus(sessionId: Long, isPinned: Boolean) = dao.updatePinnedStatus(sessionId, isPinned)

    suspend fun updateTopPinnedStatus(sessionId: Long, isTopPinned: Boolean) =
        dao.updateTopPinnedStatus(sessionId, isTopPinned)

    suspend fun setArchived(sessionId: Long, archived: Boolean) = dao.updateArchived(sessionId, archived)

    suspend fun setModel(sessionId: Long, modelId: String?) = dao.updateModel(sessionId, modelId)

    suspend fun setSystemPrompt(sessionId: Long, prompt: String?) =
        dao.updateSystemPrompt(sessionId, prompt?.trim()?.takeIf { it.isNotEmpty() })

    suspend fun setMemoryEnabled(sessionId: Long, enabled: Boolean) = dao.updateMemoryEnabled(sessionId, enabled)

    /** Deletes the conversation, its messages (cascade), their FTS rows (triggers) and attached files. */
    suspend fun deleteSession(sessionId: Long) {
        val files = dao.getMessagesListBySessionId(sessionId).flatMap { it.imageUris }
        dao.deleteSession(sessionId)
        withContext(Dispatchers.IO) { deleteFiles(files) }
    }

    /** Every photo and file some message still shows. */
    suspend fun attachmentsInUse(): List<Uri> = dao.getMessagesWithAttachments().flatMap { it.imageUris }

    suspend fun deleteAll() = database.withTransaction {
        dao.deleteAllMessages()
        dao.deleteAllSessions()
    }

    // ------------------------------------------------------------------ legacy helpers (kept for callers)

    suspend fun saveMessages(messages: List<ChatMessageEntity>) = dao.insertMessages(messages)

    suspend fun clearMessagesForSession(sessionId: Long) = dao.deleteMessagesForSession(sessionId)

    companion object {
        /** Turns free text into a safe FTS4 prefix query ("foo bar" → "foo* bar*"). */
        fun toFtsQuery(query: String): String {
            val terms = query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.take(8)
            return if (terms.isEmpty()) "\"\"" else terms.joinToString(" ") { "$it*" }
        }
    }
}
