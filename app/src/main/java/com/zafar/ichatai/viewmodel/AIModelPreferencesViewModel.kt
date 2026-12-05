package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.data.AIModel
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.network.RemoteConfigManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.zafar.ichatai.ai.ResponseLength

@HiltViewModel
class AIModelPreferencesViewModel @Inject constructor(
    private val userPreferences: UserPreferences,
    private val remoteConfigManager: RemoteConfigManager
) : ViewModel() {

    private val defaultModel = AIModel(
        id = "openrouter/free",
        name = "Model A - Standard",
        description = "Fast, balanced performance",
        apiKey = com.zafar.ichatai.BuildConfig.OPENROUTER_API_KEY,
        isRecommended = true
    )

    private val _models = MutableStateFlow<List<AIModel>>(listOf(defaultModel))
    val models: StateFlow<List<AIModel>> = _models.asStateFlow()

    private val _selectedModelId = MutableStateFlow(userPreferences.getSelectedModelId())
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _temperature = MutableStateFlow(userPreferences.getTemperature())
    val temperature: StateFlow<Float> = _temperature.asStateFlow()

    private val _responseLength = MutableStateFlow(userPreferences.responseLength)
    val responseLength: StateFlow<ResponseLength> = _responseLength.asStateFlow()

    private val _customInstructions = MutableStateFlow(userPreferences.customInstructions.orEmpty())
    val customInstructions: StateFlow<String> = _customInstructions.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    init {
        fetchModels()
    }

    fun fetchModels() {
        viewModelScope.launch {
            _isLoading.value = true
            remoteConfigManager.fetchAndActivate()
            val remoteModels = remoteConfigManager.getAIModels()
            
            val allModels = mutableListOf(defaultModel)
            
            // Add or override models from Remote Config
            remoteModels.forEach { remote ->
                val existingIndex = allModels.indexOfFirst { it.id == remote.id }
                if (existingIndex != -1) {
                    allModels[existingIndex] = remote
                } else {
                    allModels.add(remote)
                }
            }
            
            _models.value = allModels
            _isLoading.value = false
        }
    }

    fun selectModel(modelId: String) {
        _selectedModelId.value = modelId
        userPreferences.setSelectedModelId(modelId)
    }

    fun setResponseLength(length: ResponseLength) {
        _responseLength.value = length
        userPreferences.setResponseLength(length)
    }

    fun setCustomInstructions(text: String) {
        val value = text.trim().take(MAX_INSTRUCTIONS)
        _customInstructions.value = value
        userPreferences.setCustomInstructions(value.ifBlank { null })
    }

    fun setTemperature(temp: Float) {
        _temperature.value = temp
        userPreferences.setTemperature(temp)
    }

    private companion object {
        const val MAX_INSTRUCTIONS = 1_500
    }
}
