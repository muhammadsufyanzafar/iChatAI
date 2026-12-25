package com.zafar.ichatai.ai

import com.zafar.ichatai.di.ApplicationScope
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.network.ServerConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    /** Credits one reply costs the user; 0 = free. */
    val credits: Int = 0,
    val isRecommended: Boolean = false
) {
    val effectiveContextLength: Int get() = contextLength ?: AiConfig.DEFAULT_CONTEXT_TOKENS

    fun outputTokens(preference: ResponseLength): Int =
        maxOutputTokens?.let { minOf(it, preference.maxTokens) } ?: preference.maxTokens
}

/** The models the owner offers in the control panel, or the built-in one until the server has been reached. */
@Singleton
class ModelCatalog @Inject constructor(
    private val store: ServerConfigStore,
    @ApplicationScope scope: CoroutineScope
) : ModelProvider {

    val models: StateFlow<List<ModelConfig>> =
        store.config.map { it.toModels() }.stateIn(scope, SharingStarted.Eagerly, store.config.value.toModels())

    /** Returns whether the models are up to date (false = the last saved ones are used). */
    suspend fun refresh(force: Boolean = false): Boolean = store.refresh(force)

    override fun resolve(modelId: String?): ModelConfig {
        val all = store.config.value.toModels()
        return all.firstOrNull { it.id == modelId } ?: all.firstOrNull { it.isRecommended } ?: all.first()
    }

    override fun freeAlternatives(currentId: String): List<ModelConfig> =
        store.config.value.toModels().filter { it.id != currentId && it.credits == 0 }

    private fun ServerConfig.toModels(): List<ModelConfig> = models.map {
        ModelConfig(
            id = it.id,
            displayName = it.name,
            description = it.description,
            contextLength = it.contextLength,
            maxOutputTokens = it.maxOutputTokens,
            supportsVision = it.supportsVision,
            credits = it.credits,
            isRecommended = it.recommended
        )
    }.ifEmpty { listOf(BUILT_IN) }

    private companion object {
        val BUILT_IN = ModelConfig(
            id = AiConfig.DEFAULT_MODEL_ID,
            displayName = "Model A - Standard",
            description = "Fast, balanced performance",
            contextLength = null,
            maxOutputTokens = null,
            supportsVision = null,
            isRecommended = true
        )
    }
}
