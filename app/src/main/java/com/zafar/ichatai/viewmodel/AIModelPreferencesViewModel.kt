package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.ai.ModelCatalog
import com.zafar.ichatai.ai.ModelConfig
import com.zafar.ichatai.ai.ResponseLength
import com.zafar.ichatai.data.local.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AIModelPreferencesViewModel @Inject constructor(
    private val userPreferences: UserPreferences,
    modelCatalog: ModelCatalog
) : ViewModel() {

    val models: StateFlow<List<ModelConfig>> = modelCatalog.models

    private val _selectedModelId = MutableStateFlow(modelCatalog.resolve(userPreferences.getSelectedModelId()).id)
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
        viewModelScope.launch {
            _isLoading.value = true
            modelCatalog.refresh()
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
