package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.ai.ModelCatalog
import com.zafar.ichatai.di.ApplicationScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

enum class StartupStage {
    /** Fetching Remote Config (models, keys) and model metadata. */
    CONNECTING,

    /** Fresh configuration is active. */
    READY,

    /** Fetch failed or is slow; the last saved configuration is used and the fetch continues in the background. */
    OFFLINE
}

/**
 * Prepares the AI configuration while the splash is on screen: Remote Config (model list and any per-model
 * keys) is fetched and activated, then OpenRouter metadata is refreshed if stale.
 *
 * The work runs in the application scope, so leaving the splash never cancels it. The splash waits for it
 * between [MIN_SPLASH_MS] and [MAX_WAIT_MS]: a slow or missing network must not block launch, because Remote
 * Config keeps the last activated values and the built-in model always works.
 */
@HiltViewModel
class SplashViewModel @Inject constructor(
    modelCatalog: ModelCatalog,
    @ApplicationScope appScope: CoroutineScope
) : ViewModel() {

    private val _stage = MutableStateFlow(StartupStage.CONNECTING)
    val stage: StateFlow<StartupStage> = _stage.asStateFlow()

    private val _finished = MutableStateFlow(false)
    /** True when the splash may navigate on. */
    val finished: StateFlow<Boolean> = _finished.asStateFlow()

    init {
        val warmUp = appScope.async { runCatching { modelCatalog.refresh() }.isSuccess }
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val ok = withTimeoutOrNull(MAX_WAIT_MS) { warmUp.await() } == true && modelCatalog.remoteConfigActive()
            _stage.value = if (ok) StartupStage.READY else StartupStage.OFFLINE
            val elapsed = System.currentTimeMillis() - started
            // Let the status line be read and the entrance animation finish.
            delay((MIN_SPLASH_MS - elapsed).coerceAtLeast(STATUS_HOLD_MS))
            _finished.value = true
        }
    }

    private companion object {
        const val MIN_SPLASH_MS = 1_100L
        const val MAX_WAIT_MS = 4_000L
        const val STATUS_HOLD_MS = 250L
    }
}
