package com.zafar.ichatai.ai

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.zafar.ichatai.BuildConfig
import com.zafar.ichatai.data.AIModel
import com.zafar.ichatai.network.OpenRouterClient
import com.zafar.ichatai.network.OpenRouterModelInfo
import com.zafar.ichatai.network.RemoteConfigManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the app knows about one selectable model. Unknown capabilities are null, never guessed. */
data class ModelConfig(
    val id: String,
    val displayName: String,
    val description: String,
    val contextLength: Int?,
    val maxOutputTokens: Int?,
    val supportsVision: Boolean?,
    val isFree: Boolean?,
    val isRecommended: Boolean = false,
    /** Legacy per-model key from Remote Config; falls back to the app key. Never logged or shown. */
    internal val apiKey: String? = null
) {
    val effectiveContextLength: Int get() = contextLength ?: AiConfig.DEFAULT_CONTEXT_TOKENS

    fun outputTokens(preference: ResponseLength): Int =
        maxOutputTokens?.let { minOf(it, preference.maxTokens) } ?: preference.maxTokens
}

/** Cached per-model facts from OpenRouter's public model list. */
data class ModelMetadata(
    val contextLength: Int?,
    val maxOutputTokens: Int?,
    val supportsVision: Boolean?,
    val isFree: Boolean?
)

/**
 * Source of truth for selectable models:
 * 1. the built-in model (unchanged from previous versions),
 * 2. Firebase Remote Config `ai_models` (same JSON as before, optional new fields),
 * 3. OpenRouter metadata (context length, vision, price), cached for 24 h.
 * Explicit Remote Config values win over fetched metadata.
 */
@Singleton
class ModelCatalog @Inject constructor(
    @ApplicationContext context: Context,
    private val remoteConfigManager: RemoteConfigManager,
    private val client: OpenRouterClient
) : ModelProvider {
    private val prefs = context.getSharedPreferences("model_metadata", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val refreshMutex = Mutex()

    private val _models = MutableStateFlow(merge(emptyList(), loadCachedMetadata()))
    val models: StateFlow<List<ModelConfig>> = _models.asStateFlow()

    /** Fetches Remote Config (at most once per app run) and refreshes metadata when stale. */
    suspend fun refresh(force: Boolean = false) = refreshMutex.withLock {
        if (!remoteFetched || force) {
            remoteConfigManager.fetchAndActivate()
            remoteFetched = true
        }
        val remote = remoteConfigManager.getAIModels()
        var metadata = loadCachedMetadata()
        val stale = System.currentTimeMillis() - prefs.getLong(KEY_FETCHED_AT, 0) > AiConfig.MODEL_METADATA_TTL_MS
        if (stale || force) {
            client.fetchModelCatalog()?.let { all ->
                val wanted = (remote.map { it.id } + AiConfig.DEFAULT_MODEL_ID).toSet()
                metadata = all.filter { it.id in wanted }.associate { it.id!! to it.toMetadata() }
                prefs.edit()
                    .putString(KEY_METADATA, gson.toJson(metadata))
                    .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                    .apply()
            }
        }
        _models.value = merge(remote, metadata)
    }

    /** Whether the latest Remote Config fetch succeeded, i.e. models and keys are current rather than cached. */
    fun remoteConfigActive(): Boolean = remoteConfigManager.lastFetchSucceeded()

    override fun resolve(modelId: String?): ModelConfig {
        val all = _models.value
        return all.firstOrNull { it.id == modelId } ?: all.first { it.id == AiConfig.DEFAULT_MODEL_ID }
    }

    /** Other models that are not known to be paid; used for the user-initiated "switch model" action. */
    override fun freeAlternatives(currentId: String): List<ModelConfig> =
        _models.value.filter { it.id != currentId && it.isFree != false }

    override fun apiKeyFor(model: ModelConfig): String =
        model.apiKey?.takeIf { it.isNotBlank() } ?: BuildConfig.OPENROUTER_API_KEY

    // ------------------------------------------------------------------ internals

    private fun merge(remote: List<AIModel>, metadata: Map<String, ModelMetadata>): List<ModelConfig> {
        val builtIn = ModelConfig(
            id = AiConfig.DEFAULT_MODEL_ID,
            displayName = "Model A - Standard",
            description = "Fast, balanced performance",
            contextLength = null,
            maxOutputTokens = null,
            supportsVision = null,
            isFree = true,
            isRecommended = true
        )
        val result = linkedMapOf(builtIn.id to builtIn)
        remote.forEach { r -> result[r.id] = r.toConfig() }
        return result.values.map { cfg ->
            val meta = metadata[cfg.id] ?: return@map cfg
            cfg.copy(
                contextLength = cfg.contextLength ?: meta.contextLength,
                maxOutputTokens = cfg.maxOutputTokens ?: meta.maxOutputTokens,
                supportsVision = cfg.supportsVision ?: meta.supportsVision,
                isFree = cfg.isFree ?: meta.isFree
            )
        }
    }

    private fun AIModel.toConfig() = ModelConfig(
        id = id,
        displayName = name,
        description = description,
        contextLength = contextLength?.takeIf { it > 0 },
        maxOutputTokens = maxOutputTokens?.takeIf { it > 0 },
        supportsVision = supportsVision,
        isFree = isFree ?: if (id.endsWith(":free") || id == AiConfig.DEFAULT_MODEL_ID) true else null,
        isRecommended = isRecommended,
        apiKey = apiKey
    )

    private fun loadCachedMetadata(): Map<String, ModelMetadata> {
        val json = prefs.getString(KEY_METADATA, null) ?: return emptyMap()
        return runCatching {
            gson.fromJson<Map<String, ModelMetadata>>(json, object : TypeToken<Map<String, ModelMetadata>>() {}.type)
        }.getOrNull().orEmpty()
    }

    private fun OpenRouterModelInfo.toMetadata(): ModelMetadata {
        val prompt = pricing?.prompt?.toDoubleOrNull()
        val completion = pricing?.completion?.toDoubleOrNull()
        return ModelMetadata(
            contextLength = (topProvider?.contextLength ?: contextLength)?.takeIf { it > 0 },
            maxOutputTokens = topProvider?.maxCompletionTokens?.takeIf { it > 0 },
            supportsVision = architecture?.inputModalities?.contains("image")
                ?: architecture?.modality?.substringBefore("->")?.contains("image"),
            isFree = if (prompt != null && completion != null) prompt == 0.0 && completion == 0.0 else null
        )
    }

    private var remoteFetched = false

    private companion object {
        const val KEY_METADATA = "metadata_json"
        const val KEY_FETCHED_AT = "fetched_at"
    }
}
