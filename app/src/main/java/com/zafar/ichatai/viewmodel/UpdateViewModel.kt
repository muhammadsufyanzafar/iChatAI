package com.zafar.ichatai.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.BuildConfig
import com.zafar.ichatai.R
import com.zafar.ichatai.model.UpdateInfo
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.network.ServerConfigStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class UpdateUIState {
    object Idle : UpdateUIState()
    object Checking : UpdateUIState()
    data class UpdateAvailable(val updateInfo: UpdateInfo) : UpdateUIState()
    object UpToDate : UpdateUIState()
    data class Error(val message: String) : UpdateUIState()
}

@HiltViewModel
class UpdateViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: ServerConfigStore
) : ViewModel() {

    private val _uiState = MutableStateFlow<UpdateUIState>(UpdateUIState.Idle)
    val uiState = _uiState.asStateFlow()

    fun checkForUpdates() {
        viewModelScope.launch {
            _uiState.value = UpdateUIState.Checking
            val reached = store.refresh(force = true)
            val update = store.config.value.update.newerThan(BuildConfig.VERSION_CODE)
            _uiState.value = when {
                update != null -> UpdateUIState.UpdateAvailable(update)
                reached -> UpdateUIState.UpToDate
                else -> UpdateUIState.Error(context.getString(R.string.server_unreachable))
            }
        }
    }

    fun resetState() {
        _uiState.value = UpdateUIState.Idle
    }
}

/** The update to offer to version [current], or null when there is nothing newer. */
fun ServerConfig.Update.newerThan(current: Int): UpdateInfo? {
    if (current >= versionCode && current >= minVersionCode) return null
    return UpdateInfo(
        latestVersionCode = versionCode,
        latestVersionName = versionName,
        releaseDate = releaseDate,
        isForceUpdate = current < minVersionCode,
        changelog = changelog,
        platforms = emptyList(),
        seeMoreUrl = url.ifBlank { PLAY_PAGE }
    )
}

private const val PLAY_PAGE = "https://play.google.com/store/apps/details?id=com.zafar.ichatai"
