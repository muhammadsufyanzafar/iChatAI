package com.zafar.ichatai.data.backup

import android.net.Uri
import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import com.zafar.ichatai.ai.MemoryExtractor
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.entity.ChatMessageEntity
import com.zafar.ichatai.data.local.entity.ChatSessionEntity
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.local.entity.PromptFolderEntity
import com.zafar.ichatai.data.local.entity.SavedPromptEntity

/** Message as stored in a backup. URIs are plain strings (Gson cannot rebuild android.net.Uri). */
data class BackupMessage(
    @SerializedName("id") val id: Long,
    @SerializedName("sessionId") val sessionId: Long,
    @SerializedName("role") val role: String,
    @SerializedName("content") val content: String,
    @SerializedName("imageUris") val imageUris: List<String> = emptyList(),
    @SerializedName("timestamp") val timestamp: Long,
    @SerializedName("status") val status: String = MessageStatus.COMPLETE,
    @SerializedName("modelId") val modelId: String? = null
)

data class BackupMemory(
    @SerializedName("content") val content: String,
    @SerializedName("category") val category: String,
    @SerializedName("importance") val importance: Int,
    @SerializedName("createdAt") val createdAt: Long,
    @SerializedName("isUserConfirmed") val isUserConfirmed: Boolean,
    @SerializedName("isEnabled") val isEnabled: Boolean
)

data class RestoreStats(
    val sessionsAdded: Int = 0,
    val sessionsSkippedAsDuplicate: Int = 0,
    val messagesAdded: Int = 0,
    val foldersAdded: Int = 0,
    val promptsAdded: Int = 0,
    val memoriesAdded: Int = 0
)

/**
 * Encodes local data into the backup payload and merges a payload back into the database.
 *
 * Restore never overwrites or deletes local conversations: remote chats get new local ids, and a
 * remote chat already present locally (same first message and creation time) is skipped, so restoring
 * the same backup twice creates no duplicates. Old v2 backups (entity-shaped messages, URI objects)
 * are still accepted.
 */
class BackupCodec(private val database: AppDatabase, private val gson: Gson = Gson()) {

    // ------------------------------------------------------------------ encode

    suspend fun encodeChats(): Map<String, Any> {
        val sessions = database.chatDao().getAllSessionsList()
        val messages = database.chatDao().getAllMessagesList()
            // In-flight or failed replies are not conversation content.
            .filter { it.status == MessageStatus.COMPLETE || (it.status == MessageStatus.STOPPED && it.content.isNotEmpty()) }
            .map {
                BackupMessage(it.id, it.sessionId, it.role, it.content, it.imageUris.map(Uri::toString), it.timestamp, it.status, it.modelId)
            }
        return mapOf("sessions" to sessions, "messages" to messages)
    }

    suspend fun encodeMemories(): List<BackupMemory> =
        database.memoryDao().getAll().map {
            BackupMemory(it.content, it.category, it.importance, it.createdAt, it.isUserConfirmed, it.isEnabled)
        }

    // ------------------------------------------------------------------ restore

    suspend fun restore(payload: Map<String, Any?>): RestoreStats = database.withTransaction {
        var stats = restoreChats(payload["sessions"] as? List<*>, payload["messages"] as? List<*>)
        stats = restorePrompts(payload["folders"] as? List<*>, payload["prompts"] as? List<*>, stats)
        restoreMemories(payload["memories"] as? List<*>, stats)
    }

    private suspend fun restoreChats(rawSessions: List<*>?, rawMessages: List<*>?): RestoreStats {
        if (rawSessions.isNullOrEmpty()) return RestoreStats()
        val dao = database.chatDao()

        val remoteMessages = rawMessages.orEmpty().mapNotNull { parseMessage(tree(it)) }.groupBy { it.sessionId }

        // Fingerprints of local conversations: (creation-ish time of first message, first message text).
        val localFingerprints = dao.getAllSessionsList().mapNotNull { s ->
            dao.getMessagesListBySessionId(s.id).firstOrNull()?.let { fingerprint(it.timestamp, it.content) }
        }.toMutableSet()

        var added = 0
        var skipped = 0
        var messagesAdded = 0
        for (raw in rawSessions) {
            val obj = tree(raw) as? JsonObject ?: continue
            val remoteId = obj.long("id") ?: continue
            val messages = remoteMessages[remoteId].orEmpty().sortedWith(compareBy({ it.timestamp }, { it.id }))
            if (messages.isEmpty()) continue // nothing worth restoring
            val fp = fingerprint(messages.first().timestamp, messages.first().content)
            if (fp in localFingerprints) {
                skipped++
                continue
            }
            val updatedAt = obj.long("timestamp") ?: messages.last().timestamp
            val newId = dao.insertSession(
                ChatSessionEntity(
                    title = obj.string("title")?.takeIf { it.isNotBlank() } ?: "Restored chat",
                    timestamp = updatedAt,
                    isPinned = obj.bool("isPinned") ?: false,
                    isTopPinned = obj.bool("isTopPinned") ?: false,
                    createdAt = obj.long("createdAt")?.takeIf { it > 0 } ?: messages.first().timestamp,
                    isArchived = obj.bool("isArchived") ?: false,
                    modelId = obj.string("modelId"),
                    systemPrompt = obj.string("systemPrompt"),
                    summary = null, // rebuilt from real messages with the new ids
                    memoryEnabled = obj.bool("memoryEnabled") ?: true,
                    titleIsCustom = obj.bool("titleIsCustom") ?: false
                )
            )
            dao.insertMessages(messages.map {
                ChatMessageEntity(
                    sessionId = newId, role = it.role, content = it.content,
                    imageUris = it.imageUris.map(Uri::parse), timestamp = it.timestamp,
                    status = it.status, modelId = it.modelId, updatedAt = it.timestamp
                )
            })
            localFingerprints += fp
            added++
            messagesAdded += messages.size
        }
        return RestoreStats(sessionsAdded = added, sessionsSkippedAsDuplicate = skipped, messagesAdded = messagesAdded)
    }

    private suspend fun restorePrompts(rawFolders: List<*>?, rawPrompts: List<*>?, stats: RestoreStats): RestoreStats {
        val dao = database.promptDao()
        val folderIdMap = mutableMapOf<Long, Long>()
        val localFolders = dao.getAllFoldersList().associateBy { it.name.trim().lowercase() }
        var foldersAdded = 0
        rawFolders.orEmpty().forEach { raw ->
            val obj = tree(raw) as? JsonObject ?: return@forEach
            val remoteId = obj.long("id") ?: return@forEach
            val name = obj.string("name")?.takeIf { it.isNotBlank() } ?: return@forEach
            val existing = localFolders[name.trim().lowercase()]
            folderIdMap[remoteId] = existing?.id ?: dao.insertFolder(
                PromptFolderEntity(name = name, colorHex = obj.string("colorHex") ?: "#4285F4", timestamp = obj.long("timestamp") ?: System.currentTimeMillis())
            ).also { foldersAdded++ }
        }

        val localContents = dao.getAllSavedPromptsList().map { it.content.trim() }.toMutableSet()
        var promptsAdded = 0
        rawPrompts.orEmpty().forEach { raw ->
            val obj = tree(raw) as? JsonObject ?: return@forEach
            val content = obj.string("content")?.takeIf { it.isNotBlank() } ?: return@forEach
            if (content.trim() in localContents) return@forEach
            dao.insertPrompt(
                SavedPromptEntity(
                    folderId = obj.long("folderId")?.let { folderIdMap[it] },
                    title = obj.string("title") ?: content.take(30),
                    content = content,
                    tag = obj.string("tag"),
                    lastUsed = obj.long("lastUsed") ?: System.currentTimeMillis(),
                    usageCount = obj.long("usageCount")?.toInt() ?: 0,
                    timestamp = obj.long("timestamp") ?: System.currentTimeMillis()
                )
            )
            localContents += content.trim()
            promptsAdded++
        }
        return stats.copy(foldersAdded = foldersAdded, promptsAdded = promptsAdded)
    }

    private suspend fun restoreMemories(raw: List<*>?, stats: RestoreStats): RestoreStats {
        if (raw.isNullOrEmpty()) return stats
        val dao = database.memoryDao()
        val existing = dao.getAll().map { it.content }.toMutableList()
        var added = 0
        raw.forEach { item ->
            val obj = tree(item) as? JsonObject ?: return@forEach
            val content = obj.string("content")?.takeIf { it.isNotBlank() } ?: return@forEach
            if (existing.any { MemoryExtractor.isDuplicate(it, content) } || MemoryExtractor.isSensitive(content)) return@forEach
            val created = obj.long("createdAt") ?: System.currentTimeMillis()
            dao.insert(
                MemoryEntity(
                    content = content, category = obj.string("category") ?: "fact",
                    importance = obj.long("importance")?.toInt()?.coerceIn(1, 5) ?: 3,
                    createdAt = created, updatedAt = created,
                    isUserConfirmed = obj.bool("isUserConfirmed") ?: false,
                    isEnabled = obj.bool("isEnabled") ?: true
                )
            )
            existing += content
            added++
        }
        return stats.copy(memoriesAdded = added)
    }

    // ------------------------------------------------------------------ parsing helpers

    private fun parseMessage(el: JsonElement?): BackupMessage? {
        val o = el as? JsonObject ?: return null
        val role = o.string("role") ?: return null
        val status = o.string("status") ?: MessageStatus.COMPLETE
        if (status == MessageStatus.ERROR || status == MessageStatus.STREAMING) return null
        return BackupMessage(
            id = o.long("id") ?: 0,
            sessionId = o.long("sessionId") ?: return null,
            role = role,
            content = o.string("content").orEmpty(),
            imageUris = parseUris(o.get("imageUris")),
            timestamp = o.long("timestamp") ?: 0,
            status = status,
            modelId = o.string("modelId")
        )
    }

    /** Accepts `["content://…"]` (v12) and Gson-dumped Uri objects `[{"uriString":"…"}]` (older backups). */
    private fun parseUris(el: JsonElement?): List<String> {
        if (el == null || !el.isJsonArray) return emptyList()
        return el.asJsonArray.mapNotNull { item ->
            when {
                item.isJsonPrimitive -> item.asString
                item.isJsonObject -> item.asJsonObject.string("uriString")
                else -> null
            }
        }.filter { it.isNotBlank() }
    }

    private fun tree(any: Any?): JsonElement? = any?.let { if (it is JsonElement) it else gson.toJsonTree(it) }

    private fun fingerprint(timestamp: Long, content: String) = "$timestamp|${content.trim().take(80)}"

    private fun JsonObject.string(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.long(key: String): Long? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble.toLong() }.getOrNull() }

    private fun JsonObject.bool(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { p -> runCatching { p.asBoolean }.getOrNull() }
}
