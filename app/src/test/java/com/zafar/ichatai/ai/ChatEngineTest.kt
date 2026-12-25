package com.zafar.ichatai.ai

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.MemoryRepository
import com.zafar.ichatai.data.repository.UsageRepository
import com.zafar.ichatai.network.OpenRouterClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * End-to-end memory behaviour: real Room database, real OpenRouterClient, fake OpenRouter server.
 * Asserts on the exact JSON the model receives.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ChatEngineTest {

    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private lateinit var chats: ChatRepository
    private lateinit var memoryRepo: MemoryRepository
    private val requests = CopyOnWriteArrayList<JsonObject>()
    private val replies = ArrayDeque<MockResponse>()

    private val settings = object : AiSettings {
        override val activeModelId = "test/model"
        override val samplingTemperature = 0.5f
        override val replyLanguage: String? = null
        override val responseLength = ResponseLength.BALANCED
        override val customInstructions: String? = null
        override var memoryEnabled = true
    }

    private val files = object : AttachmentReader {
        val content = mutableMapOf<Uri, Attachment>()
        override var limits = AttachmentLimits(images = true, files = true, maxBytes = 3_000_000)
        override suspend fun read(uri: Uri) = content[uri]
        override fun prune(inUse: Collection<Uri>) = Unit
    }
    private var vision = false

    private val modelProvider = object : ModelProvider {
        override fun resolve(modelId: String?) = ModelConfig(
            id = modelId ?: "test/model", displayName = "Test", description = "",
            contextLength = 32_000, maxOutputTokens = null, supportsVision = vision
        )
        override fun freeAlternatives(currentId: String) = emptyList<ModelConfig>()
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        chats = ChatRepository(db)
        memoryRepo = MemoryRepository(db.memoryDao())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += JsonParser.parseString(request.body.readUtf8()).asJsonObject
                return synchronized(replies) { replies.removeFirstOrNull() } ?: reply("ok")
            }
        }
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.shutdown()
        db.close()
    }

    private fun newEngine(): ChatEngine {
        val http = OkHttpClient.Builder().readTimeout(10, TimeUnit.SECONDS).build()
        val client = OpenRouterClient(http, baseUrl = server.url("/api/v1/").toString(), retryDelay = {})
        return ChatEngine(
            chats, memoryRepo, UsageRepository(db.usageDao()), client, modelProvider, settings,
            attachments = files, scope = scope
        )
    }

    private fun reply(text: String) = MockResponse()
        .setHeader("Content-Type", "text/event-stream")
        .setBody(
            "data: " + JsonObject().apply {
                add("choices", JsonArray().apply {
                    add(JsonObject().apply {
                        add("delta", JsonObject().apply { addProperty("content", text) })
                        addProperty("finish_reason", "stop")
                    })
                })
            } + "\n\ndata: [DONE]\n\n"
        )

    private fun queue(vararg texts: String) = synchronized(replies) { texts.forEach { replies.addLast(reply(it)) } }

    private suspend fun ChatEngine.say(sessionId: Long?, text: String, vararg attached: Uri): Long {
        val result = send(sessionId, text, attached.toList())
        assertTrue("send was $result", result is EngineResult.Started)
        awaitIdle()
        return (result as EngineResult.Started).sessionId
    }

    private fun JsonObject.messages(): List<Pair<String, String>> =
        getAsJsonArray("messages").map { el ->
            val o = el.asJsonObject
            val content = o.get("content")
            o.get("role").asString to (if (content.isJsonPrimitive) content.asString else content.toString())
        }

    @Test
    fun followUpQuestionReceivesPreviousTurn() = runBlocking {
        val engine = newEngine()
        queue("Nice to meet you, Sam!", "Your name is Sam.")
        val sid = engine.say(null, "Hi, my name is Sam.")
        engine.say(sid, "What is my name?")

        val sent = requests.last().messages()
        assertEquals("system", sent.first().first)
        assertEquals(
            listOf("user" to "Hi, my name is Sam.", "assistant" to "Nice to meet you, Sam!", "user" to "What is my name?"),
            sent.drop(1)
        )
        val rows = chats.getMessagesListBySessionId(sid)
        assertEquals(4, rows.size)
        assertTrue(rows.all { it.status == MessageStatus.COMPLETE })
        assertEquals("Your name is Sam.", rows.last().content)
    }

    @Test
    fun conversationsDoNotLeakIntoEachOther() = runBlocking {
        val engine = newEngine()
        val a = engine.say(null, "Project codename is BLUEFIN.")
        engine.say(null, "Tell me a joke.")
        val b = db.chatDao().getAllSessionsList().first { it.id != a }.id
        engine.say(b, "Another one.")
        val sent = requests.last().messages().joinToString { it.second }
        assertFalse(sent.contains("BLUEFIN"))
        assertTrue(sent.contains("Tell me a joke."))
    }

    @Test
    fun reopenedChatAfterRestartKeepsContext() = runBlocking {
        val sid = newEngine().say(null, "I am planning a trip to Skardu in May.")
        // New engine instance = app restart; same database.
        val engine = newEngine()
        engine.say(sid, "What should I pack?")
        val sent = requests.last().messages().map { it.second }
        assertTrue(sent.contains("I am planning a trip to Skardu in May."))
    }

    @Test
    fun failedTurnIsNotSentAgain() = runBlocking {
        val engine = newEngine()
        val sid = engine.say(null, "first question")
        synchronized(replies) { replies.addLast(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"bad"}}""")) }
        engine.say(sid, "broken question")
        val failed = chats.getMessagesListBySessionId(sid).last()
        assertEquals(MessageStatus.ERROR, failed.status)

        engine.say(sid, "third question")
        val sent = requests.last().messages().map { it.second }
        assertFalse(sent.contains("broken question"))
        assertTrue(sent.contains("first question"))
    }

    @Test
    fun regenerateReplacesReplyWithoutDuplicates() = runBlocking {
        val engine = newEngine()
        queue("draft answer", "better answer")
        val sid = engine.say(null, "Explain coroutines")
        val replyId = chats.getMessagesListBySessionId(sid).last().id
        assertTrue(engine.regenerate(replyId) is EngineResult.Started)
        engine.awaitIdle()
        val rows = chats.getMessagesListBySessionId(sid)
        assertEquals(2, rows.size)
        assertEquals("better answer", rows.last().content)
        // The regenerate request contains the question once and not the discarded draft.
        val sent = requests.last().messages().map { it.second }
        assertEquals(1, sent.count { it == "Explain coroutines" })
        assertFalse(sent.contains("draft answer"))
    }

    @Test
    fun explicitMemoryIsSavedAndUsedInOtherChats() = runBlocking {
        val engine = newEngine()
        engine.say(null, "Remember that I prefer metric units for distances.")
        assertEquals(1, memoryRepo.getAll().size)

        engine.say(null, "How far is the hike in distances?")
        val system = requests.last().messages().first().second
        assertTrue(system.contains("metric units"))
    }

    @Test
    fun disabledOrDeletedMemoryIsNeverSent() = runBlocking {
        val engine = newEngine()
        val id = memoryRepo.addManual("Works on the Orbit Android project", MemoryCategory.PROJECT)
        engine.say(null, "Any tips for my Orbit Android project?")
        assertTrue(requests.last().messages().first().second.contains("Orbit"))

        memoryRepo.setEnabled(id, false)
        engine.say(null, "More tips for the Orbit Android project?")
        assertFalse(requests.last().messages().first().second.contains("Works on the Orbit"))

        memoryRepo.setEnabled(id, true)
        memoryRepo.delete(id)
        engine.say(null, "Orbit Android project again")
        assertFalse(requests.last().messages().first().second.contains("Works on the Orbit"))
    }

    @Test
    fun globalMemorySwitchOffSendsNoMemories() = runBlocking {
        val engine = newEngine()
        memoryRepo.addManual("Works on the Orbit Android project", MemoryCategory.PROJECT)
        settings.memoryEnabled = false
        engine.say(null, "Tips for my Orbit Android project?")
        assertFalse(requests.last().messages().first().second.contains("Works on the Orbit"))
        // And explicit requests are not stored while memory is off.
        engine.say(null, "Remember that I like tea.")
        assertEquals(1, memoryRepo.getAll().size)
    }

    @Test
    fun usageIsRecordedForEveryRequest() = runBlocking {
        val engine = newEngine()
        engine.say(null, "hello")
        val totals = db.usageDao().observeTotalsSince(0).first()
        assertEquals(1, totals.requests)
    }

    private val photo = Uri.parse("file:///attachments/1_photo.png.jpg")
    private val pdf = Uri.parse("file:///attachments/2_plan.pdf.pdf")
    private val notes = Uri.parse("file:///attachments/3_notes.txt.txt")

    private fun attachAll() {
        vision = true
        files.content[photo] = Attachment.Image("data:image/jpeg;base64,AAAA")
        files.content[pdf] = Attachment.Pdf("plan.pdf", "data:application/pdf;base64,BBBB", pages = 2)
        files.content[notes] = Attachment.Text("notes.txt", "The code word is heron.")
    }

    private fun sentMessage(request: Int, message: Int) = requests[request].getAsJsonArray("messages")[message].toString()

    @Test
    fun followUpQuestionsStillSeeEarlierPhotosAndFiles() = runBlocking {
        attachAll()
        val engine = newEngine()
        val id = engine.say(null, "What is this?", photo, pdf, notes)
        engine.say(id, "And the code word?")

        for (request in 0..1) {
            val message = sentMessage(request, 1)
            assertTrue(message, message.contains(""""image_url":{"url":"data:image/jpeg;base64,AAAA"}"""))
            assertTrue(message, message.contains(""""file":{"filename":"plan.pdf","file_data":"data:application/pdf;base64,BBBB"}"""))
            assertTrue(message, message.contains("The code word is heron.") && message.contains("What is this?"))
        }
        assertEquals("And the code word?", requests[1].getAsJsonArray("messages").last().asJsonObject["content"].asString)
    }

    @Test
    fun earlierPhotosAreOnlyMentionedWhenTheyCannotBeSent() = runBlocking {
        attachAll()
        val engine = newEngine()
        val id = engine.say(null, "What is this?", photo)

        files.limits = files.limits.copy(images = false) // turned off on the server
        engine.say(id, "Second")
        files.limits = files.limits.copy(images = true, maxBytes = 1) // no room left
        engine.say(id, "Third")
        files.content.clear() // deleted from the phone
        engine.say(id, "Fourth")

        for (request in 1..3) {
            val message = sentMessage(request, 1)
            assertFalse(message, message.contains("image_url"))
            assertTrue(message, message.contains("1 image attached earlier"))
        }
    }

    @Test
    fun anUnreadableAttachmentIsReportedInsteadOfDropped() = runBlocking {
        vision = true
        val engine = newEngine()
        val id = engine.say(null, "What is this?", photo)
        val reply = chats.getMessagesListBySessionId(id).last()
        assertEquals(MessageStatus.ERROR, reply.status)
        assertEquals(ChatErrorCode.ATTACHMENT_UNREADABLE.name, reply.errorMessage)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun filesDoNotNeedAVisionModelButPhotosDo() = runBlocking {
        attachAll()
        vision = false
        val engine = newEngine()
        assertEquals(EngineResult.Rejected(ChatErrorCode.VISION_NOT_SUPPORTED), engine.send(null, "", listOf(photo)))
        val id = engine.say(null, "", notes)
        assertTrue(sentMessage(0, 1).contains("Summarize the attached files."))
        assertEquals("Notes.txt", chats.getSessionById(id)!!.title)
    }
}
