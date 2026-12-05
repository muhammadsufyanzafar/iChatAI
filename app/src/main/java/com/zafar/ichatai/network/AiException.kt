package com.zafar.ichatai.network

/**
 * Typed failures of an AI request. Each type carries whether an automatic retry makes sense and
 * whether offering another (free) model could help, so callers never need to parse messages.
 */
sealed class AiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    open val isRetryable: Boolean = false
    open val suggestsModelSwitch: Boolean = false

    class MissingApiKey : AiException("API key is not configured")

    class Unauthorized(detail: String?) : AiException("Unauthorized: ${detail.orEmpty()}")

    class RateLimited(val retryAfterSeconds: Long?, detail: String?) :
        AiException("Rate limited: ${detail.orEmpty()}") {
        override val isRetryable = true
        override val suggestsModelSwitch = true
    }

    /**
     * The account behind the API key has used its daily allowance (OpenRouter free tier: 50 free-model
     * requests/day, shared by every free model). Retrying or switching to another free model cannot help
     * until [resetAtMillis].
     */
    class DailyLimitReached(val resetAtMillis: Long?, detail: String?) :
        AiException("Daily limit reached: ${detail.orEmpty()}")

    class ProviderUnavailable(val httpCode: Int, detail: String?) :
        AiException("Provider unavailable ($httpCode): ${detail.orEmpty()}") {
        override val isRetryable = true
        override val suggestsModelSwitch = true
    }

    class ModelUnavailable(detail: String?) : AiException("Model unavailable: ${detail.orEmpty()}") {
        override val suggestsModelSwitch = true
    }

    class ContextTooLong(detail: String?) : AiException("Context too long: ${detail.orEmpty()}")

    class ContentRejected(detail: String?) : AiException("Content rejected: ${detail.orEmpty()}")

    class InsufficientCredits(detail: String?) : AiException("Insufficient credits: ${detail.orEmpty()}") {
        override val suggestsModelSwitch = true
    }

    class BadRequest(detail: String?) : AiException("Bad request: ${detail.orEmpty()}")

    class EmptyResponse : AiException("The model returned an empty response") {
        override val isRetryable = true
        override val suggestsModelSwitch = true
    }

    class BadResponse(detail: String?, cause: Throwable? = null) :
        AiException("Unexpected response: ${detail.orEmpty()}", cause)

    class Timeout(cause: Throwable? = null) : AiException("Timed out", cause) {
        override val isRetryable = true
    }

    class Network(cause: Throwable? = null) : AiException("Network error", cause)

    class VisionNotSupported(val modelName: String) : AiException("$modelName cannot read images")
}
