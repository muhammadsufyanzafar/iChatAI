package com.zafar.ichatai.service

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.zafar.ichatai.data.repository.CloudSyncRepository
import com.zafar.ichatai.network.ServerConfigStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.zafar.ichatai.data.repository.BackupConflictException
import com.zafar.ichatai.data.repository.BackupMode

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: CloudSyncRepository,
    private val server: ServerConfigStore
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (runAttemptCount > MAX_ATTEMPTS) return Result.failure()
        if (!server.config.value.features.cloudBackup) return Result.success()

        val account = GoogleSignIn.getLastSignedInAccount(applicationContext) ?: return Result.failure()

        // SAFE: a newer backup from another device is never overwritten in the background.
        val syncResult = repository.backupToCloud(account, BackupMode.SAFE)
        if (syncResult.isSuccess) return Result.success()

        val error = syncResult.exceptionOrNull()
        val root = error?.cause ?: error
        return when {
            error is BackupConflictException -> Result.failure() // needs the user's decision in Cloud Backup
            root is UserRecoverableAuthIOException -> Result.failure() // consent must be given in the app
            root is GoogleJsonResponseException && root.statusCode in NON_RETRYABLE_HTTP -> Result.failure()
            else -> Result.retry() // transient (network, 5xx): WorkManager backs off exponentially
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        val NON_RETRYABLE_HTTP = setOf(400, 401, 403, 404)
    }
}
