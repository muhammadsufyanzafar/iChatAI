package com.zafar.ichatai.network

/**
 * Typed failures of an AI request. Each type carries whether an automatic retry makes sense and
 * whether offering another (free) model could help, so callers never need to parse messages.
 */
sealed class AiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    open val isRetryable: Boolean = false
    open val suggestsModelSwitch: Boolean = false

    /** No server address was built into the app. */
    class MissingApiKey : AiException("The server is not configured")

    class Unauthorized(detail: String?) : AiException("Unauthorized: ${detail.orEmpty()}")

    class RateLimited(val retryAfterSeconds: Long?, detail: String?) :
        AiException("Rate limited: ${detail.orEmpty()}") {
        override val isRetryable = true
        override val suggestsModelSwitch = true
    }

    /**
     * The user has used today's messages, or everyone together has used the AI provider's daily allowance.
     * Retrying or switching to another model cannot help until [resetAtMillis].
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

    /** The user's own credits don't cover this model. */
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

    /** The server refused this install: blocked by the owner, or not the genuine app. */
    class NotAllowed(detail: String?) : AiException("Not allowed: ${detail.orEmpty()}")

    class FeatureOff(detail: String?) : AiException("Turned off: ${detail.orEmpty()}")

    class Maintenance(detail: String?) : AiException("Maintenance: ${detail.orEmpty()}")

    class AttachmentTooLarge(detail: String? = null) : AiException("Attachments are too large: ${detail.orEmpty()}")

    class AttachmentUnreadable(detail: String? = null) : AiException("An attachment could not be read: ${detail.orEmpty()}")

    class AttachmentUnsupported(detail: String?) : AiException("Unsupported attachment: ${detail.orEmpty()}")

    class VisionNotSupported(val modelName: String) : AiException("$modelName cannot read images")
}
