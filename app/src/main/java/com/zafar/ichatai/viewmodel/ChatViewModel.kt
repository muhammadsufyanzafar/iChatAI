package com.zafar.ichatai.viewmodel

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.ai.ActiveGeneration
import com.zafar.ichatai.ai.ChatEngine
import com.zafar.ichatai.ai.ChatErrorCode
import com.zafar.ichatai.ai.EngineResult
import com.zafar.ichatai.ai.ModelCatalog
import com.zafar.ichatai.ai.ModelConfig
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.local.entity.ChatMessageEntity
import com.zafar.ichatai.data.local.entity.ChatSessionEntity
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.PromptRepository
import com.zafar.ichatai.network.ApiRole
import com.zafar.ichatai.utils.NetworkObserver
import com.zafar.ichatai.utils.VibrationHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A message as the chat UI renders it. */
@Immutable
data class ChatMessageUi(
    val id: Long,
    val isUser: Boolean,
    val content: String,
    val imageUris: List<Uri>,
    val timestamp: Long,
    val status: String,
    val errorCode: ChatErrorCode?,
    val modelId: String?,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val usageEstimated: Boolean
) {
    val isStreaming: Boolean get() = status == MessageStatus.STREAMING
    val isError: Boolean get() = status == MessageStatus.ERROR
    val isStopped: Boolean get() = status == MessageStatus.STOPPED
}

@Immutable
data class ChatUiState(
    val sessionId: Long? = null,
    val title: String = "",
    val messages: List<ChatMessageUi> = emptyList(),
    /** A reply is being generated somewhere (sending is blocked until it finishes or is stopped). */
    val isGenerating: Boolean = false,
    /** The reply being generated belongs to this conversation. */
    val isGeneratingHere: Boolean = false,
    val canLoadEarlier: Boolean = false,
    val model: ModelConfig? = null,
    val models: List<ModelConfig> = emptyList(),
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val memoryEnabledForChat: Boolean = true,
    val globalMemoryEnabled: Boolean = true,
    val systemPrompt: String? = null,
    val hasSummary: Boolean = false
) {
    val isNewChat: Boolean get() = sessionId == null && messages.isEmpty()
}

sealed interface ChatEvent {
    data object Busy : ChatEvent
    data class Rejected(val code: ChatErrorCode) : ChatEvent
    data class SwitchedModel(val modelName: String) : ChatEvent
}

/**
 * The chat screen. Thin by design: persistence, context building, streaming and summarization live
 * in [ChatEngine]; this class maps state for the UI and forwards user intents.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val engine: ChatEngine,
    private val repository: ChatRepository,
    private val promptRepository: PromptRepository,
    private val modelCatalog: ModelCatalog,
    private val userPreferences: UserPreferences,
    private val networkObserver: NetworkObserver,
    private val vibrationHelper: VibrationHelper,
    private val savedState: SavedStateHandle
) : ViewModel() {

    /** Survives process death, so the user returns to the same conversation. */
    private val currentSessionId: StateFlow<Long?> = savedState.getStateFlow(KEY_SESSION, null)
    private val messageLimit = MutableStateFlow(PAGE_SIZE)
    private val globalMemory = MutableStateFlow(userPreferences.memoryEnabled)

    val inputText: StateFlow<String> = savedState.getStateFlow(KEY_INPUT, "")

    private val _selectedAttachments = MutableStateFlow<List<Uri>>(emptyList())
    val selectedAttachments: StateFlow<List<Uri>> = _selectedAttachments.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _currentLanguage = MutableStateFlow(userPreferences.getSelectedLanguage())
    val currentLanguage: StateFlow<String> = _currentLanguage.asStateFlow()

    private val _events = Channel<ChatEvent>(Channel.BUFFERED)
    val events: Flow<ChatEvent> = _events.receiveAsFlow()

    private val sessionFlow: Flow<ChatSessionEntity?> = currentSessionId.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.observeSession(id)
    }

    private val messagesFlow: Flow<List<ChatMessageEntity>> =
        combine(currentSessionId, messageLimit) { id, limit -> id to limit }
            .distinctUntilChanged()
            .flatMapLatest { (id, limit) ->
                if (id == null) flowOf(emptyList()) else repository.observeRecentMessages(id, limit + 1)
            }

    val uiState: StateFlow<ChatUiState> = combine(
        combine(currentSessionId, sessionFlow, messagesFlow, ::Triple),
        engine.activeGeneration,
        modelCatalog.models,
        messageLimit,
        globalMemory
    ) { (sessionId, session, rows), active, models, limit, memoryOn ->
        val canLoadEarlier = rows.size > limit
        val visible = if (canLoadEarlier) rows.drop(rows.size - limit) else rows
        val model = models.firstOrNull { it.id == (session?.modelId ?: userPreferences.getSelectedModelId()) }
            ?: models.firstOrNull()
        ChatUiState(
            sessionId = sessionId,
            title = session?.title.orEmpty(),
            messages = visible.map { it.toUi(active) },
            isGenerating = active != null,
            isGeneratingHere = active != null && active.sessionId == sessionId,
            canLoadEarlier = canLoadEarlier,
            model = model,
            models = models,
            isPinned = session?.isPinned == true,
            isArchived = session?.isArchived == true,
            memoryEnabledForChat = session?.memoryEnabled != false,
            globalMemoryEnabled = memoryOn,
            systemPrompt = session?.systemPrompt,
            hasSummary = !session?.summary.isNullOrBlank()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    init {
        viewModelScope.launch {
            networkObserver.observe.collect { _isOnline.value = it == NetworkObserver.Status.Available }
        }
        viewModelScope.launch { runCatching { modelCatalog.refresh() } }
    }

    // ------------------------------------------------------------------ input

    fun onInputChange(value: String) { savedState[KEY_INPUT] = value }

    fun onImageSelected(uri: Uri?) {
        if (uri != null && _selectedAttachments.value.size < MAX_ATTACHMENTS) {
            _selectedAttachments.value = _selectedAttachments.value + uri
        }
    }

    fun removeSelectedImage(uri: Uri) { _selectedAttachments.value = _selectedAttachments.value - uri }

    fun updateLanguage(languageCode: String) { _currentLanguage.value = languageCode }

    // ------------------------------------------------------------------ sending

    fun send() {
        val text = inputText.value
        val attachments = _selectedAttachments.value
        if (text.isBlank() && attachments.isEmpty()) return
        if (engine.isGenerating) {
            _events.trySend(ChatEvent.Busy)
            return
        }
        // Optimistically clear the composer; restored if the engine refuses.
        savedState[KEY_INPUT] = ""
        _selectedAttachments.value = emptyList()
        vibrationHelper.vibrateClick()
        viewModelScope.launch {
            when (val result = engine.send(currentSessionId.value, text, attachments)) {
                is EngineResult.Started -> {
                    savedState[KEY_SESSION] = result.sessionId
                    if (text.isNotBlank()) runCatching { promptRepository.saveRecentPrompt(text.trim()) }
                }
                EngineResult.Busy -> restoreDraft(text, attachments, ChatEvent.Busy)
                is EngineResult.Rejected -> restoreDraft(text, attachments, ChatEvent.Rejected(result.code))
            }
        }
    }

    /** Sends a suggestion directly (home screen chips). */
    fun sendPrompt(prompt: String) {
        onInputChange(prompt)
        send()
    }

    private fun restoreDraft(text: String, attachments: List<Uri>, event: ChatEvent) {
        if (inputText.value.isEmpty()) savedState[KEY_INPUT] = text
        if (_selectedAttachments.value.isEmpty()) _selectedAttachments.value = attachments
        _events.trySend(event)
    }

    fun stopGeneration() = engine.stop()

    fun regenerate(messageId: Long) = launchEngine { engine.regenerate(messageId) }

    /** User-initiated fallback after a rate limit/outage: switch this chat to [modelId] and retry. */
    fun retryWithModel(messageId: Long, modelId: String) = launchEngine {
        engine.regenerate(messageId, switchToModelId = modelId).also {
            if (it is EngineResult.Started) {
                userPreferences.setSelectedModelId(modelId)
                _events.trySend(ChatEvent.SwitchedModel(modelCatalog.resolve(modelId).displayName))
            }
        }
    }

    fun editAndResend(messageId: Long, newText: String) = launchEngine { engine.editAndResend(messageId, newText) }

    private fun launchEngine(block: suspend () -> EngineResult) {
        viewModelScope.launch {
            when (val result = block()) {
                is EngineResult.Started -> vibrationHelper.vibrateClick()
                EngineResult.Busy -> _events.trySend(ChatEvent.Busy)
                is EngineResult.Rejected -> _events.trySend(ChatEvent.Rejected(result.code))
            }
        }
    }

    /** Alternatives offered for a failed reply (only models not known to be paid). */
    fun alternativeModels(): List<ModelConfig> =
        modelCatalog.freeAlternatives(uiState.value.model?.id.orEmpty())

    // ------------------------------------------------------------------ conversations

    fun createNewChat() {
        savedState[KEY_SESSION] = null
        messageLimit.value = PAGE_SIZE
        _selectedAttachments.value = emptyList()
    }

    fun loadChat(sessionId: Long) {
        if (sessionId == currentSessionId.value) return
        messageLimit.value = PAGE_SIZE
        savedState[KEY_SESSION] = sessionId
    }

    fun loadEarlier() { messageLimit.value += PAGE_SIZE }

    fun selectModel(modelId: String) {
        userPreferences.setSelectedModelId(modelId)
        currentSessionId.value?.let { id -> viewModelScope.launch { repository.setModel(id, modelId) } }
    }

    fun renameCurrent(title: String) {
        val id = currentSessionId.value ?: return
        if (title.isNotBlank()) viewModelScope.launch { repository.rename(id, title.take(80)) }
    }

    fun togglePinCurrent() {
        val id = currentSessionId.value ?: return
        viewModelScope.launch { repository.updatePinnedStatus(id, !uiState.value.isPinned) }
    }

    fun archiveCurrent() {
        val id = currentSessionId.value ?: return
        viewModelScope.launch {
            repository.setArchived(id, !uiState.value.isArchived)
            if (!uiState.value.isArchived) createNewChat()
        }
    }

    fun deleteCurrent() {
        val id = currentSessionId.value ?: return
        if (uiState.value.isGeneratingHere) engine.stop()
        createNewChat()
        viewModelScope.launch { repository.deleteSession(id) }
    }

    fun setChatMemoryEnabled(enabled: Boolean) {
        val id = currentSessionId.value ?: return
        viewModelScope.launch { repository.setMemoryEnabled(id, enabled) }
    }

    fun setChatInstructions(text: String?) {
        val id = currentSessionId.value ?: return
        viewModelScope.launch { repository.setSystemPrompt(id, text?.take(1_500)) }
    }

    fun refreshGlobalMemorySetting() { globalMemory.value = userPreferences.memoryEnabled }

    /** Conversation as Markdown, for sharing/export. */
    suspend fun exportCurrentAsMarkdown(): String? {
        val id = currentSessionId.value ?: return null
        val session = repository.getSessionById(id) ?: return null
        val rows = repository.getMessagesListBySessionId(id)
            .filter { it.status == MessageStatus.COMPLETE || (it.status == MessageStatus.STOPPED && it.content.isNotBlank()) }
        return buildString {
            append("# ").append(session.title).append("\n\n")
            rows.forEach { m ->
                append(if (m.role == ApiRole.USER) "**You:**\n\n" else "**iChatAI:**\n\n")
                if (m.imageUris.isNotEmpty()) append("_[${m.imageUris.size} image(s)]_\n\n")
                append(m.content.trim()).append("\n\n---\n\n")
            }
            append("_Exported from iChatAI_\n")
        }
    }

    private fun ChatMessageEntity.toUi(active: ActiveGeneration?): ChatMessageUi {
        val streamingText = if (active != null && active.messageId == id && status == MessageStatus.STREAMING) active.text else null
        return ChatMessageUi(
            id = id,
            isUser = role == ApiRole.USER,
            content = streamingText ?: content,
            imageUris = imageUris,
            timestamp = timestamp,
            status = status,
            errorCode = if (status == MessageStatus.ERROR) ChatErrorCode.from(errorMessage) else null,
            modelId = modelId,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            usageEstimated = usageEstimated
        )
    }

    private companion object {
        const val KEY_SESSION = "chat_session_id"
        const val KEY_INPUT = "chat_input"
        const val PAGE_SIZE = 60
        const val MAX_ATTACHMENTS = 3
    }
}
