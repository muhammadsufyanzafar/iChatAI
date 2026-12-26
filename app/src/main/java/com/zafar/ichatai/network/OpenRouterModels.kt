package com.zafar.ichatai.network

import com.google.gson.annotations.SerializedName

/*
 * Wire models for the OpenRouter (OpenAI-compatible) chat completions API, which our server also speaks.
 * Kept separate from Room entities and UI models so each layer can evolve independently.
 * All classes are kept by R8 (see proguard-rules.pro) because Gson reflects on them.
 */

/** Roles accepted by OpenRouter. */
object ApiRole {
    const val SYSTEM = "system"
    const val USER = "user"
    const val ASSISTANT = "assistant"
}

data class ChatCompletionRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<ApiChatMessage>,
    @SerializedName("temperature") val temperature: Float? = null,
    @SerializedName("max_tokens") val maxTokens: Int? = null,
    @SerializedName("stream") val stream: Boolean = false,
    /** Asks OpenRouter to include token usage in the (final) response. */
    @SerializedName("usage") val usage: UsageOption? = UsageOption(include = true)
)

data class UsageOption(@SerializedName("include") val include: Boolean)

/**
 * A chat message. [content] is either a plain [String] (text only: the most widely supported form)
 * or a list of [ApiContentPart] when photos or files are attached.
 */
data class ApiChatMessage(
    @SerializedName("role") val role: String,
    @SerializedName("content") val content: Any
) {
    companion object {
        fun text(role: String, text: String) = ApiChatMessage(role, text)

        fun withParts(role: String, text: String, parts: List<ApiContentPart>): ApiChatMessage =
            if (parts.isEmpty()) text(role, text) else ApiChatMessage(role, listOf(ApiContentPart(type = "text", text = text)) + parts)
    }

    /** Plain text of this message, used for token estimation and tests. */
    val textContent: String
        get() = when (content) {
            is String -> content
            is List<*> -> content.filterIsInstance<ApiContentPart>().mapNotNull { it.text }.joinToString("\n")
            else -> content.toString()
        }

    val imageCount: Int
        get() = (content as? List<*>)?.count { (it as? ApiContentPart)?.type == "image_url" } ?: 0
}

data class ApiContentPart(
    @SerializedName("type") val type: String,
    @SerializedName("text") val text: String? = null,
    @SerializedName("image_url") val imageUrl: ApiImageUrl? = null,
    @SerializedName("file") val file: ApiFile? = null
)

data class ApiImageUrl(@SerializedName("url") val url: String)

data class ApiFile(@SerializedName("filename") val filename: String, @SerializedName("file_data") val fileData: String)

data class ChatCompletionResponse(
    @SerializedName("id") val id: String? = null,
    @SerializedName("model") val model: String? = null,
    @SerializedName("choices") val choices: List<ApiChoice>? = null,
    @SerializedName("usage") val usage: ApiUsage? = null,
    @SerializedName("error") val error: ApiError? = null
)

data class ApiChoice(
    @SerializedName("message") val message: ApiResponseMessage? = null,
    @SerializedName("delta") val delta: ApiResponseMessage? = null,
    @SerializedName("finish_reason") val finishReason: String? = null,
    @SerializedName("error") val error: ApiError? = null
)

data class ApiResponseMessage(
    @SerializedName("role") val role: String? = null,
    @SerializedName("content") val content: String? = null
)

data class ApiUsage(
    @SerializedName("prompt_tokens") val promptTokens: Int? = null,
    @SerializedName("completion_tokens") val completionTokens: Int? = null,
    @SerializedName("total_tokens") val totalTokens: Int? = null
)

data class ApiError(
    @SerializedName("code") val code: Any? = null,
    @SerializedName("message") val message: String? = null,
    @SerializedName("metadata") val metadata: Map<String, Any?>? = null
) {
    /** Set by our server on every error it raises itself, e.g. `out_of_credits`. */
    val reason: String? get() = metadata?.get("reason") as? String
}

data class ApiErrorEnvelope(@SerializedName("error") val error: ApiError? = null)

/** Result of one completed (or stopped) completion. */
data class CompletionResult(
    val content: String,
    val finishReason: String?,
    val usage: ApiUsage?,
    val model: String?
)
