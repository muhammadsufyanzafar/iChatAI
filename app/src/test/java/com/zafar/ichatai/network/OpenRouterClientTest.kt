package com.zafar.ichatai.network

import com.google.gson.JsonParser
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

class OpenRouterClientTest {

    private lateinit var server: MockWebServer
    private val waits = CopyOnWriteArrayList<Long>()
    private lateinit var client: OpenRouterClient

    private val request = ChatCompletionRequest(
        model = "openrouter/free",
        messages = listOf(ApiChatMessage.text(ApiRole.USER, "hi"))
    )

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val http = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()
        client = OpenRouterClient(http, baseUrl = server.url("/api/v1/").toString(), retryDelay = { waits += it })
    }

    @After
    fun tearDown() = server.shutdown()

    private fun sse(vararg chunks: String) = MockResponse()
        .setHeader("Content-Type", "text/event-stream")
        .setBody(chunks.joinToString("") { "data: $it\n\n" } + ": keep-alive\n\ndata: [DONE]\n\n")

    private fun delta(text: String) = """{"model":"m/x","choices":[{"delta":{"content":${JsonParser.parseString("\"$text\"")}}}]}"""

    @Test
    fun streamsDeltasAndReportsUsage() = runBlocking {
        server.enqueue(
            sse(
                delta("Hel"), delta("lo"),
                """{"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":2,"total_tokens":14}}"""
            )
        )
        val parts = mutableListOf<String>()
        val result = client.streamChat(request) { parts += it }

        assertEquals(listOf("Hel", "lo"), parts)
        assertEquals("Hello", result.content)
        assertEquals("stop", result.finishReason)
        assertEquals(12, result.usage?.promptTokens)
        assertEquals("m/x", result.model)

        val recorded = server.takeRequest()
        assertEquals("/api/v1/chat/completions", recorded.path)
        assertEquals("chat", recorded.getHeader("X-Request-Kind"))
        val body = JsonParser.parseString(recorded.body.readUtf8()).asJsonObject
        assertTrue(body["stream"].asBoolean)
        assertTrue(body["usage"].asJsonObject["include"].asBoolean)
    }

    @Test
    fun rateLimitIsRetriedHonouringRetryAfterThenSucceeds() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "3").setBody("""{"error":{"code":429,"message":"slow down"}}"""))
        server.enqueue(sse(delta("ok")))
        val result = client.streamChat(request) {}
        assertEquals("ok", result.content)
        assertEquals(listOf(3_000L), waits)
        assertEquals(2, server.requestCount)
    }

    /** Shape of OpenRouter's real free-tier response (captured 2026-12-05). */
    @Test
    fun dailyFreeQuotaIsNotRetriedAndCarriesResetTime() = runBlocking {
        repeat(3) {
            server.enqueue(
                MockResponse().setResponseCode(429)
                    .setHeader("X-RateLimit-Limit", "50")
                    .setHeader("X-RateLimit-Remaining", "0")
                    .setHeader("X-RateLimit-Reset", "1796515200000")
                    .setBody("""{"error":{"message":"Rate limit exceeded: free-models-per-day. Add 10 credits to unlock 1000 free model requests per day","code":429,"metadata":{"limit_source":"openrouter_free_tier_daily"}}}""")
            )
        }
        try {
            client.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.DailyLimitReached) {
            assertEquals(1_796_515_200_000L, e.resetAtMillis)
            assertFalse(e.isRetryable)
            assertFalse(e.suggestsModelSwitch)
        }
        assertEquals(1, server.requestCount) // no quota wasted on retries
        assertTrue(waits.isEmpty())
    }

    @Test
    fun dailyLimitInsideStreamIsRecognisedByMessage() {
        val e = client.mapApiError(ApiError(code = 429, message = "Rate limit exceeded: free-models-per-day."), 200)
        assertTrue(e is AiException.DailyLimitReached)
        val shortTerm = client.mapApiError(ApiError(code = 429, message = "Provider returned 429, retry shortly"), 200)
        assertTrue(shortTerm is AiException.RateLimited)
    }

    @Test
    fun retriesAreLimited() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"code":503,"message":"down"}}""")) }
        try {
            client.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.ProviderUnavailable) {
            assertEquals(503, e.httpCode)
        }
        assertEquals(3, server.requestCount) // 1 + maxRetries(2)
        assertEquals(2, waits.size)
    }

    @Test
    fun retryAfterIsCapped() {
        assertEquals(20_000L, client.backoffMillis(0, 600))
        assertTrue(client.backoffMillis(1, null) in 3_000L..3_500L)
    }

    @Test
    fun nonRetryableErrorsAreMappedWithoutRetry() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":401,"message":"No auth credentials found"}}"""))
        try {
            client.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.Unauthorized) {
            assertFalse(e.isRetryable)
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun errorInsideStreamIsSurfaced() = runBlocking {
        server.enqueue(sse("""{"error":{"code":402,"message":"Insufficient credits"}}"""))
        try {
            client.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.InsufficientCredits) {
            // expected
        }
    }

    @Test
    fun noRetryAfterTokensWereShown() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: ${delta("partial")}\n\n")
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        server.enqueue(sse(delta("should not be used")))
        val parts = mutableListOf<String>()
        try {
            val result = client.streamChat(request) { parts += it }
            // The connection may close cleanly after the partial chunk: then the partial text is the result.
            assertEquals("partial", result.content)
        } catch (e: AiException) {
            // Or the read fails mid-body: it must not be retried after a token was delivered.
        }
        assertEquals(1, server.requestCount)
        assertTrue(waits.isEmpty())
    }

    @Test
    fun emptyStreamIsAnError() = runBlocking {
        repeat(3) { server.enqueue(sse("""{"choices":[{"delta":{},"finish_reason":"stop"}]}""")) }
        try {
            client.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.EmptyResponse) {
            // EmptyResponse is retryable; all attempts return the same empty stream.
        } catch (e: AiException) {
            fail("unexpected ${e::class.simpleName}")
        }
    }

    @Test
    fun contextLengthMessageMapsToContextTooLong() {
        val e = client.mapApiError(ApiError(code = 400, message = "This endpoint's maximum context length is 8192 tokens"), 400)
        assertTrue(e is AiException.ContextTooLong)
    }

    @Test
    fun missingServerAddressFailsWithoutNetwork() = runBlocking {
        try {
            OpenRouterClient(OkHttpClient(), baseUrl = "").streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.MissingApiKey) {
            // expected
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cancellationClosesTheCall() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: ${delta("a")}\n\n")
                .setBodyDelay(30, TimeUnit.SECONDS)
        )
        val job = async { client.streamChat(request) {} }
        Thread.sleep(300)
        job.cancel()
        withTimeout(3_000) { runCatching { job.await() } }
        assertTrue(job.isCancelled)
    }

    @Test
    fun summariesAreMarkedSoTheServerDoesNotChargeForThem() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"sum"}}]}"""))
        assertEquals("sum", client.complete(request).content)
        assertEquals("summary", server.takeRequest().getHeader("X-Request-Kind"))
    }

    /** The server's own refusals must not be confused with the AI provider's errors of the same status. */
    @Test
    fun serverReasonsDecideTheError() {
        val expected = mapOf(
            (402 to "out_of_credits") to AiException.InsufficientCredits::class,
            (402 to "provider_credits") to AiException.ProviderUnavailable::class,
            (429 to "daily_limit") to AiException.DailyLimitReached::class,
            (429 to "shared_daily_limit") to AiException.DailyLimitReached::class,
            (429 to "too_fast") to AiException.RateLimited::class,
            (403 to "blocked") to AiException.NotAllowed::class,
            (403 to "app_check") to AiException.NotAllowed::class,
            (403 to "feature_off") to AiException.FeatureOff::class,
            (403 to "provider_403") to AiException.ContentRejected::class,
            (413 to "too_large") to AiException.AttachmentTooLarge::class,
            (503 to "maintenance") to AiException.Maintenance::class,
            (401 to "unauthorized") to AiException.Unauthorized::class
        )
        expected.forEach { (failure, type) ->
            val (status, reason) = failure
            val e = client.mapApiError(ApiError(status, "message", mapOf("reason" to reason)), status)
            assertEquals(reason, type, e::class)
        }
    }

    @Test
    fun rejectedTokenIsRenewedOnce() = runBlocking {
        val refreshes = CopyOnWriteArrayList<Boolean>()
        val identity = object : Identity {
            override suspend fun token(forceRefresh: Boolean): String { refreshes += forceRefresh; return "token-${refreshes.size}" }
            override suspend fun appCheckToken(): String? = null
        }
        val signed = OpenRouterClient(
            OkHttpClient.Builder().addInterceptor(ServerAuthInterceptor(identity)).build(),
            baseUrl = server.url("/v1/").toString(), retryDelay = {}
        )
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(sse(delta("ok")))
        assertEquals("ok", signed.streamChat(request) {}.content)
        assertEquals("Bearer token-1", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer token-2", server.takeRequest().getHeader("Authorization"))

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        try {
            signed.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.Unauthorized) {
            assertEquals(listOf(false, true, false, true), refreshes.toList())
        }
    }

    @Test
    fun failedSignInIsReportedAsSuch() = runBlocking {
        val identity = object : Identity {
            override suspend fun token(forceRefresh: Boolean): String = throw SignInFailedException(IllegalStateException())
            override suspend fun appCheckToken(): String? = null
        }
        val signed = OpenRouterClient(
            OkHttpClient.Builder().addInterceptor(ServerAuthInterceptor(identity)).build(),
            baseUrl = server.url("/v1/").toString(), retryDelay = {}
        )
        try {
            signed.streamChat(request) {}
            fail("expected failure")
        } catch (e: AiException.Unauthorized) {
            assertEquals(0, server.requestCount)
        }
    }
}
