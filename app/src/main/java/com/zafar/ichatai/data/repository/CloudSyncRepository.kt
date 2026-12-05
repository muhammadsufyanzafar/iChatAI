package com.zafar.ichatai.data.repository

import android.content.Context
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.zafar.ichatai.data.BackupPackage
import com.zafar.ichatai.data.SyncManifest
import com.zafar.ichatai.data.backup.BackupCodec
import com.zafar.ichatai.data.backup.RestoreStats
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.local.entity.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/** Progress of a cloud operation, reported to the UI as it happens. */
enum class CloudStage { CHECKING, MERGING, PREPARING, UPLOADING, DOWNLOADING, VERIFYING, RESTORING }

/** How a backup treats an existing cloud backup made on another device. */
enum class BackupMode {
    /** Refuse if another device uploaded a newer backup (default; never loses the other device's data). */
    SAFE,
    /** Merge the cloud backup into this device first, then upload the combined data. */
    MERGE_FIRST,
    /** Replace the cloud backup with this device's data. */
    OVERWRITE
}

/** A newer backup from another device exists; the user decides between merge and overwrite. */
class BackupConflictException(val deviceInfo: String, val backedUpAt: Long) :
    IOException("A newer backup from $deviceInfo exists")

/** What is currently stored in Drive (read from file metadata; no download needed). */
data class CloudBackupInfo(
    val sizeBytes: Long,
    val modifiedAt: Long,
    val deviceInfo: String?,
    val isFromThisDevice: Boolean,
    val chatCount: Int?,
    val messageCount: Int?
)

@Singleton
class CloudSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val userPreferences: UserPreferences
) {
    private val gson = Gson()
    private val codec = BackupCodec(database, gson)
    private val BACKUP_FILE_NAME = "ichatai_backup_v2.json"
    private val FILE_FIELDS = "files(id,name,size,modifiedTime,appProperties)"

    suspend fun backupToCloud(
        account: GoogleSignInAccount,
        mode: BackupMode = BackupMode.SAFE,
        onStage: (CloudStage) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val driveService = getDriveService(account)

            // 1. Conflict check against the existing cloud backup.
            onStage(CloudStage.CHECKING)
            val remoteFile = findRemoteBackup(driveService)
            if (remoteFile != null && mode != BackupMode.OVERWRITE) {
                val props = remoteFile.appProperties.orEmpty()
                val remoteDevice = props[PROP_DEVICE_ID]
                val remoteTime = props[PROP_UPDATED]?.toLongOrNull()
                val remoteInfo = props[PROP_DEVICE_INFO]
                // Backups made before metadata existed: read the manifest instead.
                val manifest = if (remoteDevice == null) downloadBackup(driveService, remoteFile.id)?.manifest else null
                val deviceId = remoteDevice ?: manifest?.deviceId
                val updated = remoteTime ?: manifest?.lastUpdated ?: 0L
                val fromOtherDevice = deviceId != null && deviceId != userPreferences.getDeviceId()
                val newerThanOurLastSync = updated > userPreferences.getLastSyncTime()

                if (fromOtherDevice && newerThanOurLastSync) {
                    if (mode == BackupMode.SAFE) {
                        return@withContext Result.failure(
                            BackupConflictException(remoteInfo ?: manifest?.deviceInfo ?: "another device", updated)
                        )
                    }
                    // MERGE_FIRST: bring the other device's chats, prompts and memories in, then upload everything.
                    onStage(CloudStage.MERGING)
                    val remote = downloadBackup(driveService, remoteFile.id)
                        ?: throw IOException("Could not read the cloud backup to merge it")
                    verifyChecksum(remote)
                    database.withTransaction { codec.restore(remote.payload) }
                }
            }

            // 2. Payload.
            onStage(CloudStage.PREPARING)
            val payload = mutableMapOf<String, Any>()
            var chatCount = 0
            var messageCount = 0
            if (userPreferences.isSyncHistoryEnabled()) {
                val chats = codec.encodeChats()
                payload.putAll(chats)
                payload["memories"] = codec.encodeMemories()
                chatCount = (chats["sessions"] as? List<*>)?.size ?: 0
                messageCount = (chats["messages"] as? List<*>)?.size ?: 0
            }
            if (userPreferences.isSyncPromptsEnabled()) {
                payload["prompts"] = database.promptDao().getAllSavedPromptsList()
                payload["folders"] = database.promptDao().getAllFoldersList()
            }
            if (userPreferences.isSyncSettingsEnabled()) {
                database.userDao().getUserSync()?.let { payload["user_profile"] = it }
                database.notificationPreferencesDao().getPreferencesSync()?.let { payload["notification_prefs"] = it }
                payload["app_preferences"] = userPreferences.getAllPreferences()
                // Must run before the checksum: it adds "has_custom_avatar" to the payload.
                uploadAvatarIfAny(driveService, payload)
            }

            // 3. Manifest with SHA-256 integrity checksum.
            val stableJson = toStableJson(payload)
            val manifest = SyncManifest(
                version = 2,
                schemaVersion = AppDatabase.VERSION,
                deviceId = userPreferences.getDeviceId(),
                lastUpdated = System.currentTimeMillis(),
                checksum = calculateSha256(stableJson)
            )
            val fullJson = gson.toJson(BackupPackage(manifest, payload))
            val contentStream = ByteArrayContent.fromString("application/json", fullJson)

            // 4. Upload (metadata lets the app show what is in the cloud without downloading it).
            onStage(CloudStage.UPLOADING)
            val metadata = File()
                .setName(BACKUP_FILE_NAME)
                .setMimeType("application/json")
                .setAppProperties(
                    mapOf(
                        PROP_DEVICE_ID to manifest.deviceId,
                        PROP_DEVICE_INFO to manifest.deviceInfo,
                        PROP_UPDATED to manifest.lastUpdated.toString(),
                        PROP_CHATS to chatCount.toString(),
                        PROP_MESSAGES to messageCount.toString(),
                        PROP_SCHEMA to AppDatabase.VERSION.toString()
                    )
                )
            if (remoteFile != null) {
                driveService.files().update(remoteFile.id, metadata, contentStream).execute()
            } else {
                metadata.parents = Collections.singletonList("appDataFolder")
                driveService.files().create(metadata, contentStream).execute()
            }

            userPreferences.setLastSyncTime(manifest.lastUpdated)
            Result.success(Unit)
        } catch (e: Exception) {
            val diagnostic = formatDriveException("Backup failed", e)
            userPreferences.appendSyncError(diagnostic)
            Result.failure(IOException(diagnostic, e))
        }
    }

    suspend fun restoreFromCloud(
        account: GoogleSignInAccount,
        onStage: (CloudStage) -> Unit = {}
    ): Result<RestoreStats> = withContext(Dispatchers.IO) {
        try {
            val driveService = getDriveService(account)
            onStage(CloudStage.DOWNLOADING)
            val remoteFile = findRemoteBackup(driveService) ?: throw NoBackupException()
            val backupPackage = downloadBackup(driveService, remoteFile.id) ?: throw IOException("Could not parse backup file")

            onStage(CloudStage.VERIFYING)
            verifyChecksum(backupPackage)

            onStage(CloudStage.RESTORING)
            val stats = performRestore(driveService, backupPackage.payload)
            userPreferences.setLastSyncTime(backupPackage.manifest.lastUpdated)
            Result.success(stats)
        } catch (e: NoBackupException) {
            Result.failure(e)
        } catch (e: Exception) {
            val diagnostic = formatDriveException("Restore failed", e)
            userPreferences.appendSyncError(diagnostic)
            Result.failure(IOException(diagnostic, e))
        }
    }

    /** No backup exists in this Google account yet. */
    class NoBackupException : IOException("No backup found in this Google account")

    private fun verifyChecksum(backupPackage: BackupPackage) {
        val expected = backupPackage.manifest.checksum
        if (expected.isNullOrBlank()) return
        val stableJson = toStableJson(backupPackage.payload)
        val computed = if (expected.length == 64) calculateSha256(stableJson) else calculateMD5(stableJson) // MD5: legacy backups
        if (!expected.equals(computed, ignoreCase = true)) {
            throw IOException("Backup integrity verification failed. Restore aborted to protect local data.")
        }
    }

    private fun findRemoteBackup(driveService: Drive): File? {
        val files = driveService.files().list()
            .setSpaces("appDataFolder")
            .setQ("name = '$BACKUP_FILE_NAME' and trashed = false")
            .setFields(FILE_FIELDS)
            .execute()
        return files.files.firstOrNull()
    }

    private fun downloadBackup(driveService: Drive, fileId: String): BackupPackage? {
        val outputStream = ByteArrayOutputStream()
        driveService.files().get(fileId).executeMediaAndDownloadTo(outputStream)
        val json = outputStream.toString(Charsets.UTF_8.name())
        val type = object : TypeToken<BackupPackage>() {}.type
        return gson.fromJson(json, type)
    }

    private suspend fun performRestore(driveService: Drive, payload: Map<String, Any>): RestoreStats = withContext(Dispatchers.IO) {
        // 1. App preferences (theme, model, language …) from an allow-list.
        (payload["app_preferences"] as? Map<*, *>)?.let {
            @Suppress("UNCHECKED_CAST")
            userPreferences.importPreferences(it as Map<String, *>)
        }

        // 2. Database in one transaction. Chats, prompts and memories are MERGED (new local ids,
        //    duplicates skipped); local conversations are never overwritten or deleted.
        val stats = database.withTransaction {
            payload["user_profile"]?.let {
                val user = gson.fromJson(gson.toJson(it), UserEntity::class.java)
                database.userDao().insertUser(user)
            }
            payload["notification_prefs"]?.let {
                val prefs = gson.fromJson(gson.toJson(it), NotificationPreferencesEntity::class.java)
                database.notificationPreferencesDao().updatePreferences(prefs)
            }
            codec.restore(payload)
        }

        // 3. Profile photo.
        if (payload["has_custom_avatar"] == true) {
            try {
                val bytes = downloadAuxiliaryFile(driveService, "profile_avatar.jpg")
                if (bytes != null) {
                    val file = java.io.File(context.filesDir, "restored_avatar.jpg")
                    file.writeBytes(bytes)
                    userPreferences.saveAvatarUri(file.toUri().toString())
                }
            } catch (e: Exception) {
                userPreferences.appendSyncError("Avatar restore failed: ${e.message}")
            }
        }
        stats
    }

    private fun uploadAvatarIfAny(driveService: Drive, payload: MutableMap<String, Any>) {
        val avatarUri = userPreferences.getAvatarUri() ?: return
        if (!avatarUri.startsWith("file")) return
        try {
            context.contentResolver.openInputStream(avatarUri.toUri())?.use { input ->
                uploadAuxiliaryFile(driveService, "profile_avatar.jpg", "image/jpeg", input.readBytes())
                payload["has_custom_avatar"] = true
            }
        } catch (e: Exception) {
            userPreferences.appendSyncError("Avatar upload skipped: ${e.message}")
        }
    }

    suspend fun deleteAllCloudData(account: GoogleSignInAccount): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val driveService = getDriveService(account)
            val files = driveService.files().list()
                .setSpaces("appDataFolder")
                .setQ("trashed = false")
                .execute()
            for (file in files.files) {
                driveService.files().delete(file.id).execute()
            }
            userPreferences.setLastSyncTime(0L)
            Result.success(Unit)
        } catch (e: Exception) {
            val diagnostic = formatDriveException("Cloud deletion failed", e)
            userPreferences.appendSyncError(diagnostic)
            Result.failure(IOException(diagnostic, e))
        }
    }

    /** Current cloud backup, or null when there is none. */
    suspend fun getBackupInfo(account: GoogleSignInAccount): Result<CloudBackupInfo?> = withContext(Dispatchers.IO) {
        try {
            val file = findRemoteBackup(getDriveService(account)) ?: return@withContext Result.success(null)
            val props = file.appProperties.orEmpty()
            Result.success(
                CloudBackupInfo(
                    sizeBytes = file.getSize() ?: 0L,
                    modifiedAt = props[PROP_UPDATED]?.toLongOrNull() ?: file.modifiedTime?.value ?: 0L,
                    deviceInfo = props[PROP_DEVICE_INFO],
                    isFromThisDevice = props[PROP_DEVICE_ID] == userPreferences.getDeviceId(),
                    chatCount = props[PROP_CHATS]?.toIntOrNull(),
                    messageCount = props[PROP_MESSAGES]?.toIntOrNull()
                )
            )
        } catch (e: Exception) {
            Result.failure(IOException(formatDriveException("Could not read backup info", e), e))
        }
    }

    private fun downloadAuxiliaryFile(driveService: Drive, fileName: String): ByteArray? {
        val files = driveService.files().list()
            .setSpaces("appDataFolder")
            .setQ("name = '$fileName' and trashed = false")
            .execute()
        if (files.files.isEmpty()) return null
        val outputStream = ByteArrayOutputStream()
        driveService.files().get(files.files[0].id).executeMediaAndDownloadTo(outputStream)
        return outputStream.toByteArray()
    }

    private fun uploadAuxiliaryFile(driveService: Drive, fileName: String, mimeType: String, data: ByteArray) {
        val content = ByteArrayContent(mimeType, data)
        val existing = findRemoteFile(driveService, fileName)
        if (existing != null) {
            driveService.files().update(existing.id, null, content).execute()
        } else {
            val metadata = File().setName(fileName).setMimeType(mimeType)
                .setParents(Collections.singletonList("appDataFolder"))
            driveService.files().create(metadata, content).execute()
        }
    }

    private fun findRemoteFile(driveService: Drive, fileName: String): File? {
        return driveService.files().list()
            .setSpaces("appDataFolder")
            .setQ("name = '$fileName' and trashed = false")
            .execute().files.firstOrNull()
    }

    private fun getDriveService(account: GoogleSignInAccount): Drive {
        val androidAccount = account.account ?: throw IOException("Google Account details missing.")
        val credential = GoogleAccountCredential.usingOAuth2(context, Collections.singleton(DriveScopes.DRIVE_APPDATA))
        credential.selectedAccount = androidAccount
        return Drive.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance(), credential).setApplicationName("iChatAI").build()
    }

    private fun calculateSha256(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun calculateMD5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun toStableJson(obj: Any): String {
        // Sort keys to ensure deterministic JSON for checksums
        val element = gson.toJsonTree(obj)
        return sortJsonElement(element).toString()
    }

    private fun sortJsonElement(element: com.google.gson.JsonElement): com.google.gson.JsonElement {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            val sortedMap = java.util.TreeMap<String, com.google.gson.JsonElement>()
            for (entry in obj.entrySet()) {
                sortedMap[entry.key] = sortJsonElement(entry.value)
            }
            val sortedObj = com.google.gson.JsonObject()
            for (entry in sortedMap.entries) {
                sortedObj.add(entry.key, entry.value)
            }
            return sortedObj
        } else if (element.isJsonArray) {
            val array = element.asJsonArray
            val sortedArray = com.google.gson.JsonArray()
            for (i in 0 until array.size()) {
                sortedArray.add(sortJsonElement(array.get(i)))
            }
            return sortedArray
        }
        return element
    }

    private fun formatDriveException(operation: String, exception: Exception): String {
        val responseCode = (exception as? GoogleJsonResponseException)?.statusCode
        val responseMessage = (exception as? GoogleJsonResponseException)?.details?.message
        return buildString {
            append(operation)
            if (responseCode != null) append(" | http=$responseCode")
            append(" | type=${exception::class.java.simpleName}")
            val message = responseMessage ?: exception.message
            if (!message.isNullOrBlank()) append(" | message=$message")
        }
    }

    private companion object {
        const val PROP_DEVICE_ID = "deviceId"
        const val PROP_DEVICE_INFO = "deviceInfo"
        const val PROP_UPDATED = "updatedAt"
        const val PROP_CHATS = "chats"
        const val PROP_MESSAGES = "messages"
        const val PROP_SCHEMA = "schema"
    }
}
