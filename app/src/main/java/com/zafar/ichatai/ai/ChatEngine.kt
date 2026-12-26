package com.zafar.ichatai.ai

import android.net.Uri
import com.zafar.ichatai.data.local.entity.ChatMessageEntity
import com.zafar.ichatai.data.local.entity.MessageStatus
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.MemoryRepository
import com.zafar.ichatai.data.repository.UsageRepository
import com.zafar.ichatai.network.AiException
import com.zafar.ichatai.network.ApiRole
import com.zafar.ichatai.network.ChatCompletionRequest
import com.zafar.ichatai.network.OpenRouterClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** User-level settings the engine needs. Implemented by UserPreferences; faked in tests. */
interface AiSettings {
    val activeModelId: String
    val samplingTemperature: Float
    /** Language the model must reply in, or null/"en" for the default. */
    val replyLanguage: String?
    val responseLength: ResponseLength
    val customInstructions: String?
    val memoryEnabled: Boolean
}

/** Model lookup used by the engine. Implemented by ModelCatalog; faked in tests. */
interface ModelProvider {
    fun resolve(modelId: String?): ModelConfig
    fun freeAlternatives(currentId: String): List<ModelConfig>
}

/** Stable, localizable error codes stored on failed assistant messages. */
enum class ChatErrorCode(val suggestsModelSwitch: Boolean = false, val canRetry: Boolean = true) {
    MISSING_API_KEY(canRetry = false),
    UNAUTHORIZED(canRetry = false),
    RATE_LIMITED(suggestsModelSwitch = true),
    DAILY_LIMIT,
    PROVIDER_UNAVAILABLE(suggestsModelSwitch = true),
    MODEL_UNAVAILABLE(suggestsModelSwitch = true),
    CONTEXT_TOO_LONG,
    CONTENT_REJECTED,
    INSUFFICIENT_CREDITS(suggestsModelSwitch = true),
    EMPTY_RESPONSE(suggestsModelSwitch = true),
    TIMEOUT,
    NETWORK,
    VISION_NOT_SUPPORTED(suggestsModelSwitch = true),
    INTERRUPTED,
    NOT_ALLOWED(canRetry = false),
    FEATURE_OFF(canRetry = false),
    MAINTENANCE,
    ATTACHMENT_TOO_LARGE(canRetry = false),
    ATTACHMENT_UNREADABLE(canRetry = false),
    ATTACHMENT_UNSUPPORTED(canRetry = false),
    UNKNOWN;

    companion object {
        fun from(code: String?): ChatErrorCode = entries.firstOrNull { it.name == code } ?: UNKNOWN

        fun from(e: Throwable): ChatErrorCode = when (e) {
            is AiException.MissingApiKey -> MISSING_API_KEY
            is AiException.Unauthorized -> UNAUTHORIZED
            is AiException.RateLimited -> RATE_LIMITED
            is AiException.DailyLimitReached -> DAILY_LIMIT
            is AiException.ProviderUnavailable -> PROVIDER_UNAVAILABLE
            is AiException.ModelUnavailable -> MODEL_UNAVAILABLE
            is AiException.ContextTooLong -> CONTEXT_TOO_LONG
            is AiException.ContentRejected -> CONTENT_REJECTED
            is AiException.InsufficientCredits -> INSUFFICIENT_CREDITS
            is AiException.EmptyResponse -> EMPTY_RESPONSE
            is AiException.Timeout -> TIMEOUT
            is AiException.Network -> NETWORK
            is AiException.VisionNotSupported -> VISION_NOT_SUPPORTED
            is AiException.NotAllowed -> NOT_ALLOWED
            is AiException.FeatureOff -> FEATURE_OFF
            is AiException.Maintenance -> MAINTENANCE
            is AiException.AttachmentTooLarge -> ATTACHMENT_TOO_LARGE
            is AiException.AttachmentUnreadable -> ATTACHMENT_UNREADABLE
            is AiException.AttachmentUnsupported -> ATTACHMENT_UNSUPPORTED
            is AiException.BadRequest -> PROVIDER_UNAVAILABLE
            is AiException.BadResponse -> EMPTY_RESPONSE
            else -> UNKNOWN
        }
    }
}

/** The reply currently being generated (text is the in-memory overlay over the Room placeholder row). */
data class ActiveGeneration(
    val sessionId: Long,
    val messageId: Long,
    val text: String,
    val modelId: String
)

sealed interface EngineResult {
    data class Started(val sessionId: Long) : EngineResult
    /** Another reply is still being generated; nothing was sent (prevents duplicate submissions). */
    data object Busy : EngineResult
    data class Rejected(val code: ChatErrorCode) : EngineResult
}

/**
 * Orchestrates conversation turns. Room is the source of truth:
 *
 * 1. the user's message and an assistant placeholder are written in one transaction *before* the request;
 * 2. the context is rebuilt from Room for THIS session only (completed turns, summary, memories);
 * 3. the reply streams into [activeGeneration] and is checkpointed to Room;
 * 4. the placeholder is finalized as COMPLETE / STOPPED / ERROR, usage is recorded;
 * 5. older history is summarized in the background when needed.
 *
 * Runs on an application-scoped [scope] so leaving the chat screen does not lose a reply, while
 * [stop] cancels the request and closes the HTTP stream.
 */
class ChatEngine(
    private val chats: ChatRepository,
    private val memories: MemoryRepository,
    private val usage: UsageRepository,
    private val client: OpenRouterClient,
    private val models: ModelProvider,
    private val settings: AiSettings,
    private val attachments: AttachmentReader,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _activeGeneration = MutableStateFlow<ActiveGeneration?>(null)
    val activeGeneration: StateFlow<ActiveGeneration?> = _activeGeneration.asStateFlow()

    private val startMutex = Mutex()
    private val summaryMutex = Mutex()
    private var generationJob: Job? = null

    /** Start-up housekeeping; every entry point waits for it so recovery never touches a new placeholder. */
    private val ready = scope.async {
        runCatching {
            chats.recoverInterrupted(ChatErrorCode.INTERRUPTED.name)
            attachments.prune(chats.attachmentsInUse())
            memories.purgeExpired()
            usage.prune()
        }
    }

    val isGenerating: Boolean get() = generationJob?.isActive == true

    // ------------------------------------------------------------------ public API

    suspend fun send(sessionId: Long?, text: String, imageUris: List<Uri> = emptyList()): EngineResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && imageUris.isEmpty()) return EngineResult.Rejected(ChatErrorCode.UNKNOWN)
        ready.await()
        return startMutex.withLock {
            if (isGenerating) return@withLock EngineResult.Busy
            val session = sessionId?.let { chats.getSessionById(it) }
            val model = models.resolve(session?.modelId ?: settings.activeModelId)
            val hasImages = imageUris.any { it.attachmentKind == AttachmentKind.IMAGE }
            if (hasImages && model.supportsVision == false) {
                return@withLock EngineResult.Rejected(ChatErrorCode.VISION_NOT_SUPPORTED)
            }
            val ids = chats.appendUserTurn(
                sessionId = session?.id,
                text = trimmed,
                imageUris = imageUris,
                newSessionTitle = TitleGenerator.fromFirstMessage(
                    trimmed.ifEmpty { imageUris.firstOrNull { it.attachmentKind != AttachmentKind.IMAGE }?.attachmentName.orEmpty() },
                    hasImages
                ),
                modelId = model.id
            )
            if (settings.memoryEnabled && (session?.memoryEnabled != false)) {
                MemoryExtractor.explicitRequest(trimmed)?.let { memories.addExplicit(it, ids.sessionId) }
            }
            startGeneration(ids.sessionId, ids.assistantMessageId, model)
            EngineResult.Started(ids.sessionId)
        }
    }

    /**
     * Regenerates (or retries) an assistant message in place. With [switchToModelId] the conversation
     * is explicitly moved to that model first: this is the user-initiated fallback, never automatic.
     */
    suspend fun regenerate(assistantMessageId: Long, switchToModelId: String? = null): EngineResult {
        ready.await()
        return startMutex.withLock {
            if (isGenerating) return@withLock EngineResult.Busy
            val msg = chats.getMessage(assistantMessageId)
                ?.takeIf { it.role == ApiRole.ASSISTANT } ?: return@withLock EngineResult.Rejected(ChatErrorCode.UNKNOWN)
            val session = chats.getSessionById(msg.sessionId) ?: return@withLock EngineResult.Rejected(ChatErrorCode.UNKNOWN)
            if (switchToModelId != null) chats.setModel(session.id, switchToModelId)
            val model = models.resolve(switchToModelId ?: session.modelId ?: settings.activeModelId)
            chats.resetAssistantMessage(msg.id, model.id)
            startGeneration(session.id, msg.id, model)
            EngineResult.Started(session.id)
        }
    }

    /** Edits a user message, discards everything after it, and generates a new reply. */
    suspend fun editAndResend(userMessageId: Long, newText: String): EngineResult {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return EngineResult.Rejected(ChatErrorCode.UNKNOWN)
        ready.await()
        return startMutex.withLock {
            if (isGenerating) return@withLock EngineResult.Busy
            val original = chats.getMessage(userMessageId) ?: return@withLock EngineResult.Rejected(ChatErrorCode.UNKNOWN)
            val session = chats.getSessionById(original.sessionId) ?: return@withLock EngineResult.Rejected(ChatErrorCode.UNKNOWN)
            val model = models.resolve(session.modelId ?: settings.activeModelId)
            val ids = chats.editUserMessage(userMessageId, trimmed, model.id)
                ?: return@withLock EngineResult.Rejected(ChatErrorCode.UNKNOWN)
            startGeneration(ids.sessionId, ids.assistantMessageId, model)
            EngineResult.Started(ids.sessionId)
        }
    }

    /** Stops the current reply. The partial text is kept (status STOPPED). */
    fun stop() {
        generationJob?.cancel(CancellationException("Stopped by user"))
    }

    /** Waits until the current generation (if any) has fully finished. Used by tests and shutdown paths. */
    suspend fun awaitIdle() {
        generationJob?.join()
    }

    // ------------------------------------------------------------------ generation

    private fun startGeneration(sessionId: Long, messageId: Long, model: ModelConfig) {
        _activeGeneration.value = ActiveGeneration(sessionId, messageId, "", model.id)
        generationJob = scope.launch {
            val buffer = StringBuilder()
            var built: BuiltContext? = null
            try {
                val session = chats.getSessionById(sessionId) ?: return@launch
                val rows = chats.getContextMessages(sessionId, messageId, AiConfig.MAX_HISTORY_ROWS)
                val current = rows.lastOrNull()?.takeIf { it.role == ApiRole.USER }
                    ?: throw AiException.BadRequest("no user message precedes the reply")
                if (current.imageUris.any { it.attachmentKind == AttachmentKind.IMAGE } && model.supportsVision == false) {
                    throw AiException.VisionNotSupported(model.displayName)
                }
                val attached = current.imageUris.map {
                    attachments.read(it) ?: throw AiException.AttachmentUnreadable(it.attachmentName)
                }
                val room = attachments.limits.maxBytes - attached.sumOf { it.uploadBytes }
                if (room < 0) throw AiException.AttachmentTooLarge("$room bytes left")
                val history = historyWithAttachments(rows.dropLast(1), model, room)

                val useMemory = settings.memoryEnabled && session.memoryEnabled
                val memoryTexts = if (useMemory) {
                    val previousUser = history.lastOrNull { it.role == ApiRole.USER }?.content.orEmpty()
                    memories.retrieve(current.content + "\n" + previousUser).map { it.content }
                } else {
                    emptyList()
                }

                val length = settings.responseLength
                val maxOutput = model.outputTokens(length)
                val context = ContextBuilder.build(
                    ContextInput(
                        systemPrompt = SystemPromptFactory.build(
                            languageCode = settings.replyLanguage,
                            responseLength = length,
                            globalInstructions = settings.customInstructions,
                            conversationInstructions = session.systemPrompt
                        ),
                        summary = session.summary,
                        memories = memoryTexts,
                        history = history,
                        currentText = current.content.ifBlank { if (attached.all { it is Attachment.Image }) DESCRIBE_IMAGES else SUMMARIZE_FILES },
                        currentAttachments = attached,
                        contextLength = model.effectiveContextLength,
                        maxOutputTokens = maxOutput
                    )
                )
                built = context

                val request = ChatCompletionRequest(
                    model = model.id,
                    messages = context.messages,
                    temperature = settings.samplingTemperature.coerceIn(0f, 1.5f),
                    maxTokens = maxOutput,
                    stream = true
                )

                var lastUiUpdate = 0L
                var lastCheckpoint = clock()
                val result = client.streamChat(request) { delta ->
                    buffer.append(delta)
                    val now = clock()
                    if (now - lastUiUpdate >= UI_THROTTLE_MS) {
                        lastUiUpdate = now
                        _activeGeneration.value = ActiveGeneration(sessionId, messageId, buffer.toString(), model.id)
                    }
                    if (now - lastCheckpoint >= AiConfig.STREAM_CHECKPOINT_MS) {
                        lastCheckpoint = now
                        val snapshot = buffer.toString()
                        // Conditional UPDATE (status = STREAMING) so a late checkpoint can never overwrite the final text.
                        scope.launch { runCatching { chats.checkpointStreaming(messageId, snapshot) } }
                    }
                }

                val promptTokens = result.usage?.promptTokens
                val completionTokens = result.usage?.completionTokens
                val estimated = promptTokens == null || completionTokens == null
                val finalPrompt = promptTokens ?: context.estimatedPromptTokens
                val finalCompletion = completionTokens ?: TokenEstimator.estimate(result.content)
                withContext(NonCancellable) {
                    chats.finalizeAssistant(
                        messageId, result.content, MessageStatus.COMPLETE, model.id,
                        finalPrompt, finalCompletion, estimated, null
                    )
                    usage.record(sessionId, model.id, UsageRepository.KIND_CHAT, finalPrompt, finalCompletion, estimated, UsageRepository.STATUS_SUCCESS)
                }
                scheduleSummary(sessionId, model, context)
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    val partial = buffer.toString()
                    chats.finalizeAssistant(
                        messageId, partial, MessageStatus.STOPPED, model.id,
                        built?.estimatedPromptTokens, TokenEstimator.estimate(partial), true, null
                    )
                    if (partial.isNotEmpty()) {
                        usage.record(sessionId, model.id, UsageRepository.KIND_CHAT, built?.estimatedPromptTokens ?: 0,
                            TokenEstimator.estimate(partial), true, UsageRepository.STATUS_CANCELLED)
                    }
                }
                throw e
            } catch (e: Exception) {
                val code = ChatErrorCode.from(e)
                withContext(NonCancellable) {
                    chats.finalizeAssistant(
                        messageId, buffer.toString(), MessageStatus.ERROR, model.id,
                        null, null, true, code.name
                    )
                    usage.record(sessionId, model.id, UsageRepository.KIND_CHAT, built?.estimatedPromptTokens ?: 0, 0, true, UsageRepository.STATUS_ERROR)
                }
            } finally {
                if (_activeGeneration.value?.messageId == messageId) _activeGeneration.value = null
            }
        }
    }

    /** Adds the newest earlier photos and files while there is room, so the user can keep asking about them. */
    private suspend fun historyWithAttachments(rows: List<ChatMessageEntity>, model: ModelConfig, room: Long): List<HistoryMessage> {
        val limits = attachments.limits
        var bytesLeft = room
        var imagesLeft = if (limits.images && model.supportsVision != false) AiConfig.MAX_HISTORY_IMAGES else 0
        return rows.asReversed().map { row ->
            val history = row.toHistory()
            val images = row.imageUris.count { it.attachmentKind == AttachmentKind.IMAGE }
            val wanted = row.imageUris.isNotEmpty() && images <= imagesLeft && (images == row.imageUris.size || limits.files)
            val loaded = if (wanted) row.imageUris.mapNotNull { attachments.read(it) } else emptyList()
            val size = loaded.sumOf { it.uploadBytes }
            if (loaded.isEmpty() || loaded.size < row.imageUris.size || size > bytesLeft) {
                history
            } else {
                bytesLeft -= size
                imagesLeft -= images
                history.copy(attachments = loaded)
            }
        }.asReversed()
    }

    // ------------------------------------------------------------------ summarization

    private fun scheduleSummary(sessionId: Long, model: ModelConfig, context: BuiltContext) {
        scope.launch {
            runCatching { summarizeIfNeeded(sessionId, model, context.newestDroppedId) }
        }
    }

    /** Internal for tests. Returns true if a new summary was stored. */
    internal suspend fun summarizeIfNeeded(sessionId: Long, model: ModelConfig, newestDroppedId: Long?): Boolean =
        summaryMutex.withLock {
            val session = chats.getSessionById(sessionId) ?: return@withLock false
            val history = chats.getContextMessages(sessionId, Long.MAX_VALUE, SUMMARY_SCAN_ROWS)
                .filter { it.id > session.summarizedUpToId }
                .map { it.toHistory() }
            val truncated = newestDroppedId != null && newestDroppedId > session.summarizedUpToId
            val plan = SummaryLogic.plan(history, session.summarizedUpToId, model.effectiveContextLength, truncated)
                ?: return@withLock false

            val useMemory = settings.memoryEnabled && session.memoryEnabled
            val request = ChatCompletionRequest(
                model = model.id,
                messages = SummaryLogic.buildPrompt(session.summary, plan, useMemory),
                temperature = AiConfig.SUMMARY_TEMPERATURE,
                maxTokens = AiConfig.SUMMARY_MAX_OUTPUT_TOKENS,
                stream = false
            )
            val estimatedPrompt = request.messages.sumOf { TokenEstimator.estimateMessage(it.textContent) }
            val result = try {
                client.complete(request)
            } catch (e: AiException) {
                usage.record(sessionId, model.id, UsageRepository.KIND_SUMMARY, estimatedPrompt, 0, true, UsageRepository.STATUS_ERROR)
                return@withLock false
            }
            val p = result.usage?.promptTokens
            val c = result.usage?.completionTokens
            usage.record(
                sessionId, model.id, UsageRepository.KIND_SUMMARY, p ?: estimatedPrompt,
                c ?: TokenEstimator.estimate(result.content), p == null || c == null, UsageRepository.STATUS_SUCCESS
            )

            val parsed = SummaryLogic.parse(result.content) ?: return@withLock false
            // The conversation may have been edited/deleted while we waited: only apply to unchanged state.
            val latest = chats.getSessionById(sessionId) ?: return@withLock false
            if (latest.summarizedUpToId != session.summarizedUpToId) return@withLock false
            if (chats.getMessage(plan.coversUpToId) == null) return@withLock false

            chats.saveSummary(sessionId, parsed.summary, plan.coversUpToId)
            parsed.title?.let { chats.setGeneratedTitle(sessionId, it) }
            if (useMemory && parsed.memories.isNotEmpty()) memories.addCandidates(parsed.memories, sessionId)
            true
        }

    private fun ChatMessageEntity.toHistory(): HistoryMessage {
        val (images, files) = imageUris.partition { it.attachmentKind == AttachmentKind.IMAGE }
        return HistoryMessage(id, role, content, images.size, files.map { it.attachmentName })
    }

    private companion object {
        const val UI_THROTTLE_MS = 40L
        const val SUMMARY_SCAN_ROWS = 400
        const val DESCRIBE_IMAGES = "Describe these images."
        const val SUMMARIZE_FILES = "Summarize the attached files."
    }
}
