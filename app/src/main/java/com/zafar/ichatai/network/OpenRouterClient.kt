package com.zafar.ichatai.network

import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlin.random.Random

/**
 * OpenRouter chat-completions client.
 *
 * - Streaming (SSE) and non-streaming requests.
 * - Bounded automatic retries ([maxRetries]) for transient failures, *only before the first streamed
 *   token*, honouring `Retry-After` (capped), so a partially shown answer is never duplicated.
 * - Coroutine cancellation closes the HTTP call immediately (used by "Stop generating").
 * - Every failure is mapped to a typed [AiException]; the API key is never included in messages.
 */
class OpenRouterClient(
    private val httpClient: OkHttpClient,
    private val gson: Gson = Gson(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val maxRetries: Int = 2,
    private val retryDelay: suspend (Long) -> Unit = { delay(it) }
) {

    /**
     * Streams a completion. [onDelta] receives each text fragment as it arrives (on a background thread).
     * Returns the full content, finish reason and provider usage (if reported).
     */
    suspend fun streamChat(
        request: ChatCompletionRequest,
        apiKey: String,
        onDelta: (String) -> Unit
    ): CompletionResult = withRetries { attemptStarted ->
        executeStreaming(request.copy(stream = true), apiKey) { delta ->
            attemptStarted()
            onDelta(delta)
        }
    }

    /** Non-streaming completion: used for background tasks such as summarization. */
    suspend fun complete(request: ChatCompletionRequest, apiKey: String): CompletionResult =
        withRetries { _ -> executeBlocking(request.copy(stream = false), apiKey) }

    /** Public model catalogue (no auth, no tokens). Returns null on any failure. */
    suspend fun fetchModelCatalog(): List<OpenRouterModelInfo>? = withContext(Dispatchers.IO) {
        try {
            val call = httpClient.newCall(Request.Builder().url(baseUrl + "models").get().build())
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                gson.fromJson(body, OpenRouterModelList::class.java)?.data
            }
        } catch (e: IOException) {
            null
        } catch (e: JsonParseException) {
            null
        }
    }

    // ---------------------------------------------------------------- internals

    private suspend fun withRetries(
        block: suspend (markStreamStarted: () -> Unit) -> CompletionResult
    ): CompletionResult {
        var attempt = 0
        while (true) {
            var streamStarted = false
            try {
                return block { streamStarted = true }
            } catch (e: AiException) {
                val canRetry = e.isRetryable && !streamStarted && attempt < maxRetries
                if (!canRetry) throw e
                val waitMs = backoffMillis(attempt, (e as? AiException.RateLimited)?.retryAfterSeconds)
                attempt++
                retryDelay(waitMs)
            }
        }
    }

    internal fun backoffMillis(attempt: Int, retryAfterSeconds: Long?): Long {
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            return min(retryAfterSeconds * 1000, MAX_RETRY_WAIT_MS)
        }
        val base = 1_500L * (1L shl attempt) // 1.5 s, 3 s
        return min(base + Random.nextLong(0, 500), MAX_RETRY_WAIT_MS)
    }

    private suspend fun executeBlocking(request: ChatCompletionRequest, apiKey: String): CompletionResult =
        withContext(Dispatchers.IO) {
            val call = newCall(request, apiKey)
            runCancellable(call) {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw mapHttpError(response)
                    val body = response.body?.string() ?: throw AiException.EmptyResponse()
                    val parsed = parse(body)
                    parsed.error?.let { throw mapApiError(it, response.code) }
                    val choice = parsed.choices?.firstOrNull()
                    choice?.error?.let { throw mapApiError(it, response.code) }
                    val content = choice?.message?.content.orEmpty()
                    if (content.isBlank()) throw AiException.EmptyResponse()
                    CompletionResult(content, choice?.finishReason, parsed.usage, parsed.model)
                }
            }
        }

    private suspend fun executeStreaming(
        request: ChatCompletionRequest,
        apiKey: String,
        onDelta: (String) -> Unit
    ): CompletionResult = withContext(Dispatchers.IO) {
        val call = newCall(request, apiKey)
        runCancellable(call) {
            call.execute().use { response ->
                if (!response.isSuccessful) throw mapHttpError(response)
                val source = response.body?.source() ?: throw AiException.EmptyResponse()
                val parser = SseParser()
                val content = StringBuilder()
                var finishReason: String? = null
                var usage: ApiUsage? = null
                var model: String? = null

                fun handle(event: SseParser.Event?): Boolean {
                    when (event) {
                        null -> return false
                        SseParser.Event.Done -> return true
                        is SseParser.Event.Data -> {
                            val chunk = parse(event.payload)
                            chunk.error?.let { throw mapApiError(it, 200) }
                            chunk.usage?.let { usage = it }
                            chunk.model?.let { model = it }
                            chunk.choices?.firstOrNull()?.let { choice ->
                                choice.error?.let { throw mapApiError(it, 200) }
                                val delta = choice.delta?.content ?: choice.message?.content
                                if (!delta.isNullOrEmpty()) {
                                    content.append(delta)
                                    onDelta(delta)
                                }
                                if (choice.finishReason != null) finishReason = choice.finishReason
                            }
                        }
                    }
                    return false
                }

                while (true) {
                    coroutineContext.ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (handle(parser.feed(line))) break
                }
                handle(parser.flush())

                if (finishReason == "error") throw AiException.ProviderUnavailable(200, "stream ended with error")
                if (content.isBlank()) throw AiException.EmptyResponse()
                CompletionResult(content.toString(), finishReason, usage, model)
            }
        }
    }

    /** Runs [block] so that coroutine cancellation cancels the OkHttp [call] (unblocking any read). */
    private suspend fun <T> runCancellable(call: Call, block: suspend () -> T): T {
        val handle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            return block()
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: AiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AiException.Timeout(e)
        } catch (e: UnknownHostException) {
            throw AiException.Network(e)
        } catch (e: InterruptedIOException) {
            // Thrown when the call is cancelled mid-read; surface cancellation if that's what happened.
            currentCoroutineContext().ensureActive()
            throw AiException.Timeout(e)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            if (call.isCanceled()) throw CancellationException("Request cancelled")
            throw AiException.Network(e)
        } catch (e: JsonParseException) {
            throw AiException.BadResponse("malformed JSON", e)
        } finally {
            handle?.dispose()
        }
    }

    private fun newCall(request: ChatCompletionRequest, apiKey: String): Call {
        val key = apiKey.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
        if (key.isBlank()) throw AiException.MissingApiKey()
        val body = gson.toJson(request).toRequestBody(JSON)
        val httpRequest = Request.Builder()
            .url(baseUrl + "chat/completions")
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", REFERER)
            .header("X-Title", APP_TITLE)
            .header("Accept", if (request.stream) "text/event-stream" else "application/json")
            .post(body)
            .build()
        return httpClient.newCall(httpRequest)
    }

    private fun parse(json: String): ChatCompletionResponse =
        gson.fromJson(json, ChatCompletionResponse::class.java)
            ?: throw AiException.BadResponse("empty JSON")

    private fun mapHttpError(response: Response): AiException {
        val bodyText = runCatching { response.body?.string() }.getOrNull()
        val apiError = bodyText?.let {
            runCatching { gson.fromJson(it, ApiErrorEnvelope::class.java)?.error }.getOrNull()
        }
        val retryAfter = response.header("Retry-After")?.trim()?.toLongOrNull()
        val quotaExhausted = response.header("X-RateLimit-Remaining")?.trim() == "0"
        val resetAt = response.header("X-RateLimit-Reset")?.trim()?.toLongOrNull()
        return mapApiError(apiError ?: ApiError(message = bodyText?.take(200)), response.code, retryAfter, quotaExhausted, resetAt)
    }

    internal fun mapApiError(
        error: ApiError,
        httpCode: Int,
        retryAfter: Long? = null,
        quotaExhausted: Boolean = false,
        resetAtMillis: Long? = null
    ): AiException {
        val code = (error.code as? Number)?.toInt() ?: (error.code as? String)?.toIntOrNull() ?: httpCode
        val message = error.message?.take(300)
        val lower = message.orEmpty().lowercase()
        return when {
            lower.contains("context length") || lower.contains("maximum context") ||
                lower.contains("too many tokens") || lower.contains("context_length") ->
                AiException.ContextTooLong(message)
            code == 401 -> AiException.Unauthorized(message)
            code == 402 -> AiException.InsufficientCredits(message)
            code == 403 -> AiException.ContentRejected(message)
            code == 404 -> AiException.ModelUnavailable(message)
            code == 408 -> AiException.Timeout()
            code == 429 && (quotaExhausted || isDailyLimit(lower, error)) ->
                AiException.DailyLimitReached(resetAtMillis ?: metadataResetAt(error), message)
            code == 429 -> AiException.RateLimited(retryAfter, message)
            code in 500..599 -> AiException.ProviderUnavailable(code, message)
            code == 400 -> AiException.BadRequest(message)
            else -> AiException.ProviderUnavailable(code, message)
        }
    }

    /** OpenRouter reports account-wide quotas ("free-models-per-day") with a limit_source in the metadata. */
    private fun isDailyLimit(lowerMessage: String, error: ApiError): Boolean {
        val source = error.metadata?.get("limit_source")?.toString().orEmpty().lowercase()
        return lowerMessage.contains("per-day") || lowerMessage.contains("per day") || source.contains("daily")
    }

    private fun metadataResetAt(error: ApiError): Long? {
        val headers = error.metadata?.get("headers") as? Map<*, *> ?: return null
        return headers["X-RateLimit-Reset"]?.toString()?.trim()?.toDoubleOrNull()?.toLong()
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1/"
        /** Same attribution values the app has always sent (kept so OpenRouter app stats stay continuous). */
        private const val REFERER = "com.zafar.ichatai"
        private const val APP_TITLE = "iChatAI"
        private const val MAX_RETRY_WAIT_MS = 20_000L
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
