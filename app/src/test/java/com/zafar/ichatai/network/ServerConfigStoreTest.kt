package com.zafar.ichatai.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.ai.ModelCatalog
import com.zafar.ichatai.viewmodel.newerThan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(AndroidJUnit4::class)
class ServerConfigStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer

    @Before
    fun setUp() { server = MockWebServer().apply { start() } }

    @After
    fun tearDown() = server.shutdown()

    private fun api() = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        .create(ServerApi::class.java)

    private fun store() = ServerConfigStore(context, api())
    private fun catalog(store: ServerConfigStore) = ModelCatalog(store, CoroutineScope(Dispatchers.Unconfined))

    private fun answer(json: String) = server.enqueue(MockResponse().setBody(json))

    @Test
    fun withoutAServerTheAppKeepsItsBuiltInContent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        val store = store()
        assertFalse(store.refresh())
        assertTrue(store.config.value.features.images)
        assertEquals(7, store.config.value.pricing.checkInRewards.size)
        assertEquals("openrouter/free", catalog(store).resolve("deleted/model").id)
    }

    @Test
    fun missingFieldsKeepTheirDefaults() = runBlocking {
        answer("""{"features":{"files":false},"pricing":{"adReward":7},"unknown":1}""")
        val store = store()
        assertTrue(store.refresh())
        val config = store.config.value
        assertFalse(config.features.files)
        assertTrue(config.features.images)
        assertEquals(7, config.pricing.adReward)
        assertEquals(2, config.pricing.plans.size)
        assertEquals("", config.terms)
    }

    @Test
    fun savedSettingsSurviveARestartWithoutNetwork() = runBlocking {
        answer("""{"models":[{"id":"a/paid","name":"Paid","credits":3},{"id":"b/free","name":"Free","recommended":true}]}""")
        assertTrue(store().refresh())

        server.enqueue(MockResponse().setResponseCode(503))
        val restarted = store()
        val catalog = catalog(restarted)
        assertFalse(restarted.refresh())
        assertEquals(listOf("a/paid", "b/free"), catalog.models.value.map { it.id })
        // A model the owner removed falls back to the recommended one, and only free ones are offered as a way out.
        assertEquals("b/free", catalog.resolve("gone/model").id)
        assertEquals(listOf("b/free"), catalog.freeAlternatives("a/paid").map { it.id })
    }

    @Test
    fun recentSettingsAreNotFetchedAgainUnlessForced() = runBlocking {
        repeat(2) { answer("{}") }
        val store = store()
        store.refresh()
        store.refresh()
        assertEquals(1, server.requestCount)
        store.refresh(force = true)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun updateIsOfferedOrForcedByVersion() {
        val update = ServerConfig.Update(versionCode = 5, versionName = "3.0", minVersionCode = 3)
        assertNull(update.newerThan(5))
        assertFalse(update.newerThan(3)!!.isForceUpdate)
        assertTrue(update.newerThan(2)!!.isForceUpdate)
        assertTrue(update.newerThan(2)!!.seeMoreUrl.startsWith("https://play.google.com/"))
        assertNull(ServerConfig.Update().newerThan(2))
    }

    @Test
    fun refusalReasonCanBeRead() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"code":409,"message":"x","metadata":{"reason":"already_checked_in"}}}"""))
        val e = runCatching { api().checkIn(ServerCheckIn(300)) }.exceptionOrNull()!!
        assertEquals("already_checked_in", e.serverReason())
        assertNull(java.io.IOException().serverReason())
    }
}
