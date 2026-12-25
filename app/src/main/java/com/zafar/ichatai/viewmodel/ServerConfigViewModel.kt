package com.zafar.ichatai.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.network.ServerConfigStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the owner has set in the control panel, for screens that show or hide something because of it. */
@HiltViewModel
class ServerConfigViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val store: ServerConfigStore
) : ViewModel() {
    private val prefs = context.getSharedPreferences("notices", Context.MODE_PRIVATE)

    val config: StateFlow<ServerConfig> = store.config

    private val _dismissedAnnouncement = MutableStateFlow(prefs.getString(KEY_DISMISSED, null))
    /** The announcement the user has closed; a changed one is shown again. */
    val dismissedAnnouncement: StateFlow<String?> = _dismissedAnnouncement.asStateFlow()

    fun refresh() {
        viewModelScope.launch { store.refresh() }
    }

    fun dismiss(announcement: ServerConfig.Announcement) {
        prefs.edit().putString(KEY_DISMISSED, announcement.toString()).apply()
        _dismissedAnnouncement.value = announcement.toString()
    }

    private companion object {
        const val KEY_DISMISSED = "dismissed_announcement"
    }
}
