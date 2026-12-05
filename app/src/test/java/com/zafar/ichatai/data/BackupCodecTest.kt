package com.zafar.ichatai.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.zafar.ichatai.data.backup.BackupCodec
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.repository.ChatRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupCodecTest {

    private lateinit var source: AppDatabase
    private lateinit var target: AppDatabase
    private val gson = Gson()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        source.close(); target.close()
    }

    /** Same path as Drive: encode -> JSON text -> generic Map (Gson LinkedTreeMap) -> restore. */
    private suspend fun roundTrip(): Map<String, Any?> {
        val codec = BackupCodec(source, gson)
        val payload = HashMap<String, Any?>()
        payload.putAll(codec.encodeChats())
        payload["memories"] = codec.encodeMemories()
        val json = gson.toJson(payload)
        return gson.fromJson(json, object : TypeToken<Map<String, Any?>>() {}.type)
    }

    @Test
    fun restoreMergesWithoutOverwritingOrDuplicating() = runBlocking {
        val repo = ChatRepository(source)
        val ids = repo.appendUserTurn(null, "What's in this photo?", listOf(Uri.parse("content://media/1")), "Photo", "m")
        repo.finalizeAssistant(ids.assistantMessageId, "A mountain.", MessageStatus.COMPLETE, "m", null, null, true, null)
        val failed = repo.appendUserTurn(ids.sessionId, "and now?", emptyList(), "", "m")
        repo.finalizeAssistant(failed.assistantMessageId, "", MessageStatus.ERROR, "m", null, null, true, "NETWORK")
        source.memoryDao().insert(MemoryEntity(content = "Prefers metric units", category = "preference"))

        // Target already has its own conversation, which must survive the restore.
        val targetRepo = ChatRepository(target)
        val local = targetRepo.appendUserTurn(null, "local only", emptyList(), "Local", "m")
        targetRepo.finalizeAssistant(local.assistantMessageId, "kept", MessageStatus.COMPLETE, "m", null, null, true, null)

        val payload = roundTrip()
        val codec = BackupCodec(target, gson)
        val stats = codec.restore(payload)
        assertEquals(1, stats.sessionsAdded)
        assertEquals(3, stats.messagesAdded) // failed reply is not restored
        assertEquals(1, stats.memoriesAdded)

        val sessions = target.chatDao().getAllSessionsList()
        assertEquals(2, sessions.size)
        assertEquals(2, targetRepo.getMessagesListBySessionId(local.sessionId).size)
        val restored = sessions.first { it.id != local.sessionId }
        val restoredMessages = targetRepo.getMessagesListBySessionId(restored.id)
        assertEquals("content://media/1", restoredMessages.first().imageUris.single().toString())

        // Restoring the same backup again adds nothing.
        val again = codec.restore(payload)
        assertEquals(0, again.sessionsAdded)
        assertEquals(1, again.sessionsSkippedAsDuplicate)
        assertEquals(0, again.memoriesAdded)
        assertEquals(2, target.chatDao().getAllSessionsList().size)
    }

    @Test
    fun legacyUriObjectsAreAccepted() = runBlocking {
        val legacy: Map<String, Any?> = gson.fromJson(
            """
            {"sessions":[{"id":7,"title":"Old","timestamp":5,"isPinned":false,"isTopPinned":false}],
             "messages":[{"id":1,"sessionId":7,"role":"user","content":"hi","imageUris":[{"uriString":"content://x/1"}],"timestamp":1},
                         {"id":2,"sessionId":7,"role":"assistant","content":"hello","imageUris":[],"timestamp":2}]}
            """.trimIndent(),
            object : TypeToken<Map<String, Any?>>() {}.type
        )
        val stats = BackupCodec(target, gson).restore(legacy)
        assertEquals(1, stats.sessionsAdded)
        val sid = target.chatDao().getAllSessionsList().single().id
        val msgs = ChatRepository(target).getMessagesListBySessionId(sid)
        assertEquals("content://x/1", msgs.first().imageUris.single().toString())
        assertEquals(MessageStatus.COMPLETE, msgs.last().status)
    }
}
