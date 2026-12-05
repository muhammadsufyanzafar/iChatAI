package com.zafar.ichatai.data

import com.google.gson.annotations.SerializedName

/**
 * A model entry from Firebase Remote Config key `ai_models` (JSON array).
 *
 * The first five fields are the original format and remain required/compatible. The optional fields let
 * the owner declare real limits per model; when omitted, iChatAI uses cached OpenRouter metadata, then
 * conservative defaults. Example:
 * ```json
 * [{"id":"meta-llama/llama-3.3-70b-instruct:free","name":"Model B","description":"Strong reasoning",
 *   "isRecommended":false,"contextLength":65536,"maxOutputTokens":4096,"supportsVision":false,"isFree":true}]
 * ```
 */
data class AIModel(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String,
    @SerializedName("apiKey") val apiKey: String? = null,
    @SerializedName("isRecommended") val isRecommended: Boolean = false,
    @SerializedName("contextLength") val contextLength: Int? = null,
    @SerializedName("maxOutputTokens") val maxOutputTokens: Int? = null,
    @SerializedName("supportsVision") val supportsVision: Boolean? = null,
    @SerializedName("isFree") val isFree: Boolean? = null
)
