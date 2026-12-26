package com.zafar.ichatai.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.network.ServerAccount
import com.zafar.ichatai.network.ServerApi
import com.zafar.ichatai.viewmodel.Streak
import com.zafar.ichatai.viewmodel.streakAt
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class CreditRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun repository() = CreditRepository(
        context,
        Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(ServerApi::class.java),
        db.creditDao()
    )

    private fun answer(json: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(json))
    private fun next() = server.takeRequest().let { "${it.method} ${it.path} ${it.body.readUtf8()}".trim() }

    @Test
    fun oldBalanceIsBroughtOverOnceAndKeptForTheNextStart() = runBlocking {
        db.openHelper.writableDatabase.execSQL("INSERT INTO credit_transactions (type, amount, timestamp) VALUES ('Ad Watched', 20, 1), ('Daily Check In', 10, 2)")
        answer("""{"credits":0,"imported":false}""")
        answer("""{"credits":30,"imported":true}""")
        repository().refresh()
        assertEquals("GET /v1/me", next())
        assertEquals("""POST /v1/me/import {"credits":30}""", next())

        // Next start: the balance is there before the server answers, and nothing is imported again.
        val restarted = repository()
        assertEquals(30, restarted.account.value.credits)
        answer("""{"credits":25,"imported":true}""")
        restarted.refresh()
        assertEquals(25, restarted.account.value.credits)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun interruptedMergeIsFinishedLater() = runBlocking {
        val repository = repository()
        answer("", 503)
        repository.mergeFrom("old-token")
        assertEquals("""POST /v1/me/merge {"idToken":"old-token"}""", next())

        answer("{}")
        answer("""{"credits":50,"imported":true}""")
        repository.refresh()
        assertEquals("""POST /v1/me/merge {"idToken":"old-token"}""", next())
        assertEquals("GET /v1/me", next())
        assertEquals(50, repository.account.value.credits)

        // A refusal is final, so it can't block the balance forever.
        answer("", 409)
        answer("""{"credits":50,"imported":true}""")
        repository.mergeFrom("expired-token")
        answer("""{"credits":51,"imported":true}""")
        repository.refresh()
        assertEquals(51, repository.account.value.credits)
    }

    @Test
    fun failedDeletionKeepsTheAccount() = runBlocking {
        val repository = repository()
        answer("""{"credits":9,"imported":true}""")
        repository.refresh()
        answer("", 500)
        assertTrue(runCatching { repository.deleteAccount() }.isFailure)
        assertEquals(9, repository.account.value.credits)
        answer("""{"ok":true}""")
        repository.deleteAccount()
        assertEquals(0, repository().account.value.credits)
    }

    @Test
    fun streakFollowsTheCalendarDay() {
        val zone = TimeZone.getTimeZone("Asia/Karachi") // UTC+5
        val hour = 3_600_000L
        val midnight = 20_000 * 24 * hour - 5 * hour
        fun at(streak: Int, last: Long, now: Long) = ServerAccount(streak = streak, lastCheckInAt = last).streakAt(now, 7, zone)

        assertEquals(Streak(0, true), at(0, 0, midnight))
        assertEquals(Streak(3, false), at(3, midnight + hour, midnight + 23 * hour))
        assertEquals(Streak(3, true), at(3, midnight - hour, midnight + hour))      // yesterday
        assertEquals(Streak(0, true), at(3, midnight - 25 * hour, midnight + hour)) // a day was missed
        assertEquals(Streak(7, false), at(7, midnight, midnight + hour))
        assertEquals(Streak(0, true), at(7, midnight - hour, midnight + hour))      // after day 7 it starts over
    }
}
