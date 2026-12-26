package com.zafar.ichatai.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.services.drive.DriveScopes
import com.zafar.ichatai.R
import com.zafar.ichatai.data.backup.RestoreStats
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.repository.BackupConflictException
import com.zafar.ichatai.data.repository.BackupMode
import com.zafar.ichatai.data.repository.CloudBackupInfo
import com.zafar.ichatai.data.repository.CloudStage
import com.zafar.ichatai.data.repository.CloudSyncRepository
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.network.FirebaseIdentity
import com.zafar.ichatai.service.SyncWorker
import com.zafar.ichatai.utils.NotificationHelper
import com.zafar.ichatai.utils.VibrationHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

enum class CloudOperation { BACKUP, RESTORE, DELETE }

enum class CloudFailure { NETWORK, PERMISSION, NO_BACKUP, INTEGRITY, OTHER }

/** A newer backup from another device is waiting for the user's decision. */
data class BackupConflict(val deviceInfo: String, val backedUpAt: Long)

data class CloudSyncUiState(
    val accountName: String? = null,
    val accountEmail: String? = null,
    val accountPhotoUrl: String? = null,
    val isDriveAuthorized: Boolean = false,
    val operation: CloudOperation? = null,
    val stage: CloudStage? = null,
    val backupInfo: CloudBackupInfo? = null,
    val isLoadingInfo: Boolean = false,
    val infoUnavailable: Boolean = false,
    val lastSyncTime: Long = 0L,
    val isAutoSyncEnabled: Boolean = false,
    val isSyncOverWifiOnly: Boolean = true,
    val syncIntervalHours: Int = 24,
    val isSyncHistoryEnabled: Boolean = true,
    val isSyncSettingsEnabled: Boolean = true,
    val isSyncPromptsEnabled: Boolean = true,
    val conflict: BackupConflict? = null,
    val errorLog: String = ""
) {
    val isSignedIn: Boolean get() = accountEmail != null
    val isBusy: Boolean get() = operation != null
    val nothingSelected: Boolean get() = !isSyncHistoryEnabled && !isSyncSettingsEnabled && !isSyncPromptsEnabled
}

sealed interface CloudEvent {
    data object BackupDone : CloudEvent
    data class RestoreDone(val stats: RestoreStats) : CloudEvent
    data object Deleted : CloudEvent
    data class Failed(val operation: CloudOperation?, val reason: CloudFailure) : CloudEvent
    data class SignInFailed(val statusCode: Int) : CloudEvent
    /** Google needs the user to (re)grant Drive access: launch this intent, then retry. */
    data class NeedsConsent(val intent: Intent) : CloudEvent
    data object SignedOut : CloudEvent
}

/**
 * Google Drive backup (app-private appDataFolder). Every operation is explicit and reports progress;
 * automatic backups run in [SyncWorker] and never overwrite another device's newer backup.
 */
@HiltViewModel
class CloudSyncViewModel @Inject constructor(
    application: Application,
    private val repository: CloudSyncRepository,
    private val identity: FirebaseIdentity,
    private val credits: CreditRepository,
    private val userPreferences: UserPreferences,
    private val vibrationHelper: VibrationHelper
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(CloudSyncUiState())
    val uiState: StateFlow<CloudSyncUiState> = _uiState.asStateFlow()

    private val _events = Channel<CloudEvent>(Channel.BUFFERED)
    val events: Flow<CloudEvent> = _events.receiveAsFlow()

    private var account: GoogleSignInAccount? = null
    private var operationJob: Job? = null

    private val driveScope = Scope(DriveScopes.DRIVE_APPDATA)

    // Sign-in requests only the hidden app-data folder: the app cannot see the user's other Drive files.
    private val googleSignInOptions = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(application.getString(R.string.default_web_client_id))
        .requestEmail()
        .requestScopes(driveScope)
        .build()

    private val googleSignInClient = GoogleSignIn.getClient(application, googleSignInOptions)
    private val workManager = WorkManager.getInstance(application)

    init {
        loadPreferences()
        setAccount(GoogleSignIn.getLastSignedInAccount(application))
        refreshBackupInfo()
    }

    // ------------------------------------------------------------------ account

    fun getSignInIntent(): Intent = googleSignInClient.signInIntent

    fun handleSignInResult(signedIn: GoogleSignInAccount?, exception: ApiException? = null) {
        if (signedIn == null) {
            val statusCode = exception?.statusCode ?: -1
            if (statusCode != GoogleSignInStatusCodes.SIGN_IN_CANCELLED) {
                recordError(
                    "Sign-in failed (code $statusCode: ${GoogleSignInStatusCodes.getStatusCodeString(statusCode)}) " +
                        exception?.status?.statusMessage.orEmpty()
                )
                _events.trySend(CloudEvent.SignInFailed(statusCode))
            }
            return
        }
        signedIn.idToken?.let { token ->
            viewModelScope.launch {
                try {
                    val previous = identity.useGoogleAccount(token)
                    if (previous != null) credits.mergeFrom(previous) else credits.refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    recordError("Firebase Auth failed: ${e.message}")
                }
            }
        }
        setAccount(signedIn)
        vibrationHelper.vibrateSuccess()
        if (_uiState.value.isDriveAuthorized) {
            refreshBackupInfo()
            if (_uiState.value.isAutoSyncEnabled) scheduleSync()
        }
    }

    private fun setAccount(signedIn: GoogleSignInAccount?) {
        account = signedIn
        _uiState.update {
            it.copy(
                accountName = signedIn?.displayName,
                accountEmail = signedIn?.email,
                accountPhotoUrl = signedIn?.photoUrl?.toString(),
                isDriveAuthorized = signedIn != null && GoogleSignIn.hasPermissions(signedIn, driveScope)
            )
        }
    }

    fun signOut() {
        operationJob?.cancel()
        // Only Drive is disconnected: the credits stay with the Google account that is using this app.
        googleSignInClient.signOut()
        workManager.cancelUniqueWork(WORK_NAME)
        setAccount(null)
        _uiState.update { it.copy(backupInfo = null, infoUnavailable = false, operation = null, stage = null) }
        _events.trySend(CloudEvent.SignedOut)
    }

    // ------------------------------------------------------------------ backup info

    fun refreshBackupInfo() {
        val current = account ?: return
        if (!_uiState.value.isDriveAuthorized) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingInfo = true) }
            repository.getBackupInfo(current)
                .onSuccess { info -> _uiState.update { it.copy(backupInfo = info, infoUnavailable = false) } }
                .onFailure { _uiState.update { it.copy(infoUnavailable = true) } }
            _uiState.update { it.copy(isLoadingInfo = false, lastSyncTime = userPreferences.getLastSyncTime()) }
        }
    }

    // ------------------------------------------------------------------ operations

    fun backupNow(mode: BackupMode = BackupMode.SAFE) {
        val current = requireAccount(CloudOperation.BACKUP) ?: return
        runOperation(CloudOperation.BACKUP) {
            repository.backupToCloud(current, mode, ::onStage)
                .onSuccess {
                    vibrationHelper.vibrateSuccess()
                    _events.trySend(CloudEvent.BackupDone)
                }
                .onFailure { error ->
                    if (error is BackupConflictException) {
                        _uiState.update { it.copy(conflict = BackupConflict(error.deviceInfo, error.backedUpAt)) }
                    } else {
                        fail(CloudOperation.BACKUP, error)
                    }
                }
        }
    }

    /** Resolves a conflict: [merge] = combine both devices' data first; otherwise replace the cloud copy. */
    fun resolveConflict(merge: Boolean) {
        _uiState.update { it.copy(conflict = null) }
        backupNow(if (merge) BackupMode.MERGE_FIRST else BackupMode.OVERWRITE)
    }

    fun dismissConflict() = _uiState.update { it.copy(conflict = null) }

    fun restore() {
        val current = requireAccount(CloudOperation.RESTORE) ?: return
        runOperation(CloudOperation.RESTORE) {
            repository.restoreFromCloud(current, ::onStage)
                .onSuccess { stats ->
                    vibrationHelper.vibrateSuccess()
                    loadPreferences() // restored settings may change toggles shown here
                    if (_uiState.value.isAutoSyncEnabled) scheduleSync()
                    _events.trySend(CloudEvent.RestoreDone(stats))
                }
                .onFailure { fail(CloudOperation.RESTORE, it) }
        }
    }

    fun deleteCloudBackup() {
        val current = requireAccount(CloudOperation.DELETE) ?: return
        runOperation(CloudOperation.DELETE) {
            repository.deleteAllCloudData(current)
                .onSuccess {
                    vibrationHelper.vibrateSuccess()
                    _events.trySend(CloudEvent.Deleted)
                }
                .onFailure { fail(CloudOperation.DELETE, it) }
        }
    }

    private fun runOperation(operation: CloudOperation, block: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        operationJob = viewModelScope.launch {
            vibrationHelper.vibrateClick()
            _uiState.update { it.copy(operation = operation, stage = null) }
            try {
                block()
            } finally {
                _uiState.update {
                    it.copy(
                        operation = null,
                        stage = null,
                        lastSyncTime = userPreferences.getLastSyncTime(),
                        errorLog = userPreferences.getSyncErrorLog()
                    )
                }
                refreshBackupInfo()
            }
        }
    }

    private fun onStage(stage: CloudStage) = _uiState.update { it.copy(stage = stage) }

    private fun requireAccount(operation: CloudOperation): GoogleSignInAccount? {
        val current = account
        if (current == null || !_uiState.value.isDriveAuthorized) {
            vibrationHelper.vibrateError()
            _events.trySend(CloudEvent.Failed(operation, CloudFailure.PERMISSION))
            return null
        }
        return current
    }

    private fun fail(operation: CloudOperation, error: Throwable) {
        vibrationHelper.vibrateError()
        val root = error.cause ?: error
        if (root is UserRecoverableAuthIOException) {
            root.intent?.let { _events.trySend(CloudEvent.NeedsConsent(it)); return }
        }
        val reason = when {
            error is CloudSyncRepository.NoBackupException -> CloudFailure.NO_BACKUP
            root is UnknownHostException || root is java.net.SocketTimeoutException || root is java.net.ConnectException -> CloudFailure.NETWORK
            error.message.orEmpty().contains("integrity", ignoreCase = true) -> CloudFailure.INTEGRITY
            root is com.google.api.client.googleapis.json.GoogleJsonResponseException && root.statusCode in setOf(401, 403) -> CloudFailure.PERMISSION
            else -> CloudFailure.OTHER
        }
        _events.trySend(CloudEvent.Failed(operation, reason))
        if (reason == CloudFailure.OTHER) {
            NotificationHelper.showSyncErrorNotification(getApplication(), error.message.orEmpty().take(200))
        }
    }

    // ------------------------------------------------------------------ preferences

    private fun loadPreferences() {
        _uiState.update {
            it.copy(
                isAutoSyncEnabled = userPreferences.isCloudSyncEnabled(),
                isSyncOverWifiOnly = userPreferences.isSyncOverWifiOnly(),
                syncIntervalHours = userPreferences.getSyncIntervalHours(),
                lastSyncTime = userPreferences.getLastSyncTime(),
                isSyncHistoryEnabled = userPreferences.isSyncHistoryEnabled(),
                isSyncSettingsEnabled = userPreferences.isSyncSettingsEnabled(),
                isSyncPromptsEnabled = userPreferences.isSyncPromptsEnabled(),
                errorLog = userPreferences.getSyncErrorLog()
            )
        }
    }

    fun toggleAutoSync(enabled: Boolean) {
        userPreferences.setCloudSyncEnabled(enabled)
        _uiState.update { it.copy(isAutoSyncEnabled = enabled) }
        if (enabled && _uiState.value.isDriveAuthorized) scheduleSync() else workManager.cancelUniqueWork(WORK_NAME)
    }

    fun toggleSyncOverWifi(enabled: Boolean) {
        userPreferences.setSyncOverWifiOnly(enabled)
        _uiState.update { it.copy(isSyncOverWifiOnly = enabled) }
        if (_uiState.value.isAutoSyncEnabled && _uiState.value.isDriveAuthorized) scheduleSync()
    }

    fun setSyncInterval(hours: Int) {
        userPreferences.setSyncIntervalHours(hours)
        _uiState.update { it.copy(syncIntervalHours = hours) }
        if (_uiState.value.isAutoSyncEnabled && _uiState.value.isDriveAuthorized) scheduleSync()
    }

    fun toggleSyncHistory(enabled: Boolean) {
        userPreferences.setSyncHistoryEnabled(enabled)
        _uiState.update { it.copy(isSyncHistoryEnabled = enabled) }
    }

    fun toggleSyncSettings(enabled: Boolean) {
        userPreferences.setSyncSettingsEnabled(enabled)
        _uiState.update { it.copy(isSyncSettingsEnabled = enabled) }
    }

    fun toggleSyncPrompts(enabled: Boolean) {
        userPreferences.setSyncPromptsEnabled(enabled)
        _uiState.update { it.copy(isSyncPromptsEnabled = enabled) }
    }

    private fun scheduleSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (userPreferences.isSyncOverWifiOnly()) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<SyncWorker>(userPreferences.getSyncIntervalHours().toLong(), TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun recordError(message: String) {
        userPreferences.appendSyncError(message)
        _uiState.update { it.copy(errorLog = userPreferences.getSyncErrorLog()) }
    }

    fun clearErrorLog() {
        userPreferences.clearSyncErrorLog()
        _uiState.update { it.copy(errorLog = "") }
    }

    private companion object {
        const val WORK_NAME = "cloud_sync_work"
    }
}
