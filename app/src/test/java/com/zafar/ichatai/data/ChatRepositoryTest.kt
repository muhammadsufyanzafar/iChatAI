package com.zafar.ichatai.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.network.ApiRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ChatRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: ChatRepository
    private var now = 1_700_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = ChatRepository(db) { now++ }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun completeTurn(sessionId: Long?, text: String, reply: String): Long {
        val ids = repo.appendUserTurn(sessionId, text, emptyList(), "New Chat", "m")
        repo.finalizeAssistant(ids.assistantMessageId, reply, MessageStatus.COMPLETE, "m", 10, 5, false, null)
        return ids.sessionId
    }

    @Test
    fun everyTurnIsPersisted() = runBlocking {
        val sid = completeTurn(null, "first", "one")
        completeTurn(sid, "second", "two")
        completeTurn(sid, "third", "three")
        val rows = repo.getMessagesListBySessionId(sid)
        assertEquals(listOf("first", "one", "second", "two", "third", "three"), rows.map { it.content })
        assertTrue(rows.all { it.status == MessageStatus.COMPLETE })
    }

    /** Regression: the old REPLACE-based session update deleted every message through ON DELETE CASCADE. */
    @Test
    fun updatingSessionNeverDeletesMessages() = runBlocking {
        val sid = completeTurn(null, "hello", "hi")
        val session = repo.getSessionById(sid)!!
        repo.updateSession(session.copy(title = "Renamed"))
        db.chatDao().upsertSession(session.copy(isPinned = true))
        repo.rename(sid, "Again")
        repo.updatePinnedStatus(sid, true)
        repo.setArchived(sid, true)
        assertEquals(2, repo.getMessagesListBySessionId(sid).size)
        assertEquals("Again", repo.getSessionById(sid)!!.title)
    }

    @Test
    fun contextExcludesFailedAndInFlightReplies() = runBlocking {
        val sid = completeTurn(null, "q1", "a1")
        val failed = repo.appendUserTurn(sid, "q2", emptyList(), "", "m")
        repo.finalizeAssistant(failed.assistantMessageId, "", MessageStatus.ERROR, "m", null, null, true, "NETWORK")
        val current = repo.appendUserTurn(sid, "q3", emptyList(), "", "m")

        val context = repo.getContextMessages(sid, current.userMessageId, 50)
        assertEquals(listOf("q1", "a1", "q2"), context.map { it.content })
        // The failed turn's user message is present but its error reply is not; ContextBuilder drops the orphan.
        assertTrue(context.none { it.role == ApiRole.ASSISTANT && it.content.isEmpty() })
    }

    @Test
    fun conversationsAreIsolated() = runBlocking {
        val a = completeTurn(null, "secret plan A", "ok A")
        val b = completeTurn(null, "plan B", "ok B")
        val current = repo.appendUserTurn(b, "next", emptyList(), "", "m")
        val context = repo.getContextMessages(b, current.userMessageId, 50)
        assertTrue(context.none { it.sessionId == a })
        assertTrue(context.none { it.content.contains("secret") })
    }

    @Test
    fun checkpointNeverOverwritesFinalReply() = runBlocking {
        val ids = repo.appendUserTurn(null, "q", emptyList(), "New Chat", "m")
        repo.checkpointStreaming(ids.assistantMessageId, "partial")
        repo.finalizeAssistant(ids.assistantMessageId, "final", MessageStatus.COMPLETE, "m", null, null, true, null)
        repo.checkpointStreaming(ids.assistantMessageId, "late partial")
        assertEquals("final", repo.getMessage(ids.assistantMessageId)!!.content)
    }

    @Test
    fun interruptedRepliesAreRecovered() = runBlocking {
        val ids = repo.appendUserTurn(null, "q", emptyList(), "New Chat", "m")
        repo.checkpointStreaming(ids.assistantMessageId, "half an ans")
        repo.recoverInterrupted("INTERRUPTED")
        val msg = repo.getMessage(ids.assistantMessageId)!!
        assertTrue(msg.status != MessageStatus.STREAMING)
        assertEquals("half an ans", msg.content)
    }

    @Test
    fun regenerateDropsLaterMessagesAndStaleSummary() = runBlocking {
        val sid = completeTurn(null, "q1", "a1")
        completeTurn(sid, "q2", "a2")
        val firstReply = repo.getMessagesListBySessionId(sid)[1]
        repo.saveSummary(sid, "summary", firstReply.id + 2)
        repo.resetAssistantMessage(firstReply.id, "m2")
        val rows = repo.getMessagesListBySessionId(sid)
        assertEquals(2, rows.size)
        assertEquals(MessageStatus.STREAMING, rows[1].status)
        assertEquals(null, repo.getSessionById(sid)!!.summary)
    }

    @Test
    fun editAndResendReplacesBranch() = runBlocking {
        val sid = completeTurn(null, "q1", "a1")
        completeTurn(sid, "q2", "a2")
        val q1 = repo.getMessagesListBySessionId(sid).first()
        val ids = repo.editUserMessage(q1.id, "q1 edited", "m")!!
        val rows = repo.getMessagesListBySessionId(sid)
        assertEquals(listOf("q1 edited", ""), rows.map { it.content })
        assertEquals(ids.assistantMessageId, rows[1].id)
    }

    @Test
    fun fullTextSearchFindsMessageContent() = runBlocking {
        completeTurn(null, "How do I configure Gradle caching?", "Use the configuration cache.")
        completeTurn(null, "Best pasta recipe", "Carbonara.")
        val results = repo.searchSessions("gradle").first()
        assertEquals(1, results.size)
        val inReply = repo.searchSessions("carbonara").first()
        assertEquals(1, inReply.size)
    }

    @Test
    fun deletingSessionRemovesItsMessagesOnly() = runBlocking {
        val a = completeTurn(null, "a", "a")
        val b = completeTurn(null, "b", "b")
        repo.deleteSession(a)
        assertTrue(repo.getMessagesListBySessionId(a).isEmpty())
        assertEquals(2, repo.getMessagesListBySessionId(b).size)
    }
}
