package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.repository.MemoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Settings → Memory: list, add, edit, enable/disable and delete long-term memories. */
@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val repository: MemoryRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    val memories: StateFlow<List<MemoryEntity>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _memoryEnabled = MutableStateFlow(userPreferences.memoryEnabled)
    val memoryEnabled: StateFlow<Boolean> = _memoryEnabled.asStateFlow()

    init {
        viewModelScope.launch { repository.purgeExpired() }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        userPreferences.setMemoryEnabled(enabled)
        _memoryEnabled.value = enabled
    }

    fun add(content: String, category: String) {
        val text = content.trim()
        if (text.isEmpty()) return
        viewModelScope.launch { repository.addManual(text.take(MAX_LENGTH), category) }
    }

    fun update(memory: MemoryEntity, content: String, category: String) {
        val text = content.trim()
        if (text.isEmpty()) return
        viewModelScope.launch { repository.update(memory, text.take(MAX_LENGTH), category) }
    }

    fun setEnabled(id: Long, enabled: Boolean) = viewModelScope.launch { repository.setEnabled(id, enabled) }

    fun delete(id: Long) = viewModelScope.launch { repository.delete(id) }

    fun deleteAll() = viewModelScope.launch { repository.deleteAll() }

    private companion object {
        const val MAX_LENGTH = 500
    }
}
