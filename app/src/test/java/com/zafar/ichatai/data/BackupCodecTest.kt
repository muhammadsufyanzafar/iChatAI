package com.zafar.ichatai.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.zafar.ichatai.data.backup.BackupCodec
import com.zafar.ichatai.data.backup.RestoreStats
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.local.entity.PromptFolderEntity
import com.zafar.ichatai.data.local.entity.SavedPromptEntity
import com.zafar.ichatai.data.repository.ChatRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        // Same as CloudSyncRepository: prompts and folders go in as entities.
        payload["prompts"] = source.promptDao().getAllSavedPromptsList()
        payload["folders"] = source.promptDao().getAllFoldersList()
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

    @Test
    fun sessionSettingsSurviveTheRoundTrip() = runBlocking {
        val repo = ChatRepository(source)
        val ids = repo.appendUserTurn(null, "Plan my week", emptyList(), "Week plan", "m")
        repo.finalizeAssistant(ids.assistantMessageId, "Sure.", MessageStatus.COMPLETE, "m", null, null, true, null)
        val dao = source.chatDao()
        dao.updatePinnedStatus(ids.sessionId, true)
        dao.updateArchived(ids.sessionId, true)
        dao.updateTitle(ids.sessionId, "My custom title", isCustom = true)
        dao.updateSystemPrompt(ids.sessionId, "Be brief")
        dao.updateMemoryEnabled(ids.sessionId, false)

        BackupCodec(target, gson).restore(roundTrip())

        val restored = target.chatDao().getAllSessionsList().single()
        assertEquals("My custom title", restored.title)
        assertTrue(restored.titleIsCustom)
        assertTrue(restored.isPinned)
        assertTrue(restored.isArchived)
        assertEquals("Be brief", restored.systemPrompt)
        assertFalse(restored.memoryEnabled)
    }

    @Test
    fun promptsAndFoldersMergeByNameAndContent() = runBlocking {
        val prompts = source.promptDao()
        val work = prompts.insertFolder(PromptFolderEntity(name = "Work"))
        prompts.insertPrompt(SavedPromptEntity(folderId = work, title = "Standup", content = "Summarise my standup notes"))
        prompts.insertPrompt(SavedPromptEntity(title = "Shared", content = "Explain like I'm five"))

        // The target already has a "work" folder (different case) and one of the prompts.
        val localWork = target.promptDao().insertFolder(PromptFolderEntity(name = "work"))
        target.promptDao().insertPrompt(SavedPromptEntity(title = "Mine", content = "Explain like I'm five"))

        val stats = BackupCodec(target, gson).restore(roundTrip())
        assertEquals(0, stats.foldersAdded)
        assertEquals(1, stats.promptsAdded)
        assertEquals(1, target.promptDao().getAllFoldersList().size)
        val standup = target.promptDao().getAllSavedPromptsList().single { it.title == "Standup" }
        assertEquals(localWork, standup.folderId)
    }

    @Test
    fun emptyOrDamagedBackupsChangeNothingAndDoNotCrash() = runBlocking {
        val repo = ChatRepository(target)
        val local = repo.appendUserTurn(null, "keep me", emptyList(), "Local", "m")
        repo.finalizeAssistant(local.assistantMessageId, "ok", MessageStatus.COMPLETE, "m", null, null, true, null)
        val codec = BackupCodec(target, gson)

        assertEquals(RestoreStats(), codec.restore(emptyMap()))

        val damaged: Map<String, Any?> = gson.fromJson(
            """
            {"sessions":["not an object", {"title":"no id"}, {"id":"x"}, {"id":3,"title":"no messages"}],
             "messages":[42, {"role":"user","content":"no session"}, {"sessionId":3,"content":"no role"}],
             "prompts":[{"title":"empty","content":"  "}],
             "folders":[{"id":1}],
             "memories":["text", {"content":""}]}
            """.trimIndent(),
            object : TypeToken<Map<String, Any?>>() {}.type
        )
        assertEquals(RestoreStats(), codec.restore(damaged))

        val sessions = target.chatDao().getAllSessionsList()
        assertEquals(1, sessions.size)
        assertEquals(2, repo.getMessagesListBySessionId(local.sessionId).size)
    }
}
