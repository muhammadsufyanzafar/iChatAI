package com.zafar.ichatai.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.local.entity.UserEntity
import com.zafar.ichatai.data.repository.AttachmentStore
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.network.FirebaseIdentity
import com.zafar.ichatai.network.ServerApi
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class UserViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val database: AppDatabase,
    private val attachments: AttachmentStore,
    private val credits: CreditRepository,
    private val identity: FirebaseIdentity
) : ViewModel() {

    private val userDao = database.userDao()

    // Using Flow from Room for better persistence
    val userProfile: StateFlow<UserEntity?> = userDao.getUser()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Bridge for components using old flows
    val userName: StateFlow<String> = userProfile.map { it?.name ?: userPreferences.getUserName() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userPreferences.getUserName())
        
    val userEmail: StateFlow<String> = userProfile.map { it?.email ?: userPreferences.getUserEmail() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userPreferences.getUserEmail())
        
    val gender: StateFlow<String> = userProfile.map { it?.gender ?: userPreferences.getGender() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userPreferences.getGender())

    val dateOfBirth: StateFlow<String?> = userProfile.map { it?.dateOfBirth ?: userPreferences.getDateOfBirth() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userPreferences.getDateOfBirth())
        
    val avatarUri: StateFlow<String?> = userProfile.map { it?.avatarPath ?: userPreferences.getAvatarUri() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userPreferences.getAvatarUri())

    init {
        // Migrate initial data from SharedPreferences to Room if Room is empty
        viewModelScope.launch {
            userDao.getUser().collect { user ->
                if (user == null) {
                    val initialUser = UserEntity(
                        name = userPreferences.getUserName(),
                        email = userPreferences.getUserEmail(),
                        gender = userPreferences.getGender(),
                        dateOfBirth = userPreferences.getDateOfBirth(),
                        avatarPath = userPreferences.getAvatarUri()
                    )
                    userDao.insertUser(initialUser)
                }
            }
        }
    }

    fun updateUserName(name: String) {
        viewModelScope.launch {
            val current = userProfile.value ?: createDefaultUser()
            userDao.insertUser(current.copy(name = name))
            userPreferences.saveUserName(name)
        }
    }

    fun updateUserEmail(email: String) {
        viewModelScope.launch {
            val current = userProfile.value ?: createDefaultUser()
            userDao.insertUser(current.copy(email = email))
            userPreferences.saveUserEmail(email)
        }
    }

    fun updateGender(gender: String) {
        viewModelScope.launch {
            val current = userProfile.value ?: createDefaultUser()
            userDao.insertUser(current.copy(gender = gender))
            userPreferences.saveGender(gender)
        }
    }

    fun updateDateOfBirth(dob: String?) {
        viewModelScope.launch {
            val current = userProfile.value ?: createDefaultUser()
            userDao.insertUser(current.copy(dateOfBirth = dob))
            userPreferences.saveDateOfBirth(dob)
        }
    }

    fun updateAvatarUri(uriString: String?) {
        viewModelScope.launch {
            val finalUri = if (uriString != null && !uriString.startsWith("res:")) {
                // If the image can't be read, keep the current avatar instead of silently clearing it.
                saveImageToInternalStorage(uriString) ?: return@launch
            } else {
                uriString
            }

            val current = userProfile.value ?: createDefaultUser()
            userDao.insertUser(current.copy(avatarPath = finalUri))
            userPreferences.saveAvatarUri(finalUri)
        }
    }

    private suspend fun saveImageToInternalStorage(uriString: String): String? = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val maxDim = 512
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sampleSize })
            } ?: return@withContext null

            val scaledBitmap = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== bitmap) bitmap.recycle() }
            } else {
                bitmap
            }

            val fileName = "user_avatar_${UUID.randomUUID()}.jpg"
            val file = File(context.filesDir, fileName)

            // Delete old avatar files if they exist to save space
            context.filesDir.listFiles { _, name -> name.startsWith("user_avatar_") }?.forEach { it.delete() }

            try {
                FileOutputStream(file).use { outputStream ->
                    scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 88, outputStream)
                    outputStream.flush()
                }
            } finally {
                if (!scaledBitmap.isRecycled) scaledBitmap.recycle()
            }

            Uri.fromFile(file).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun createDefaultUser(): UserEntity {
        return UserEntity(
            name = "User${Random.nextInt(1000, 9999)}",
            email = "",
            gender = "Prefer not to say",
            dateOfBirth = null,
            avatarPath = null
        )
    }

    /** Erases everything, on the server and on the phone. Nothing is erased when the server can't be reached. */
    fun deleteAccount(onFailed: () -> Unit, onComplete: () -> Unit) {
        viewModelScope.launch {
            if (ServerApi.BASE_URL.isNotEmpty()) {
                try {
                    credits.deleteAccount()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onFailed()
                    return@launch
                }
                runCatching { identity.delete() }.onFailure { Log.w("Account", "Firebase account not deleted", it) }
            }
            userPreferences.clearAllData()
            withContext(Dispatchers.IO) {
                database.clearAllTables()
                attachments.deleteAll()
                // Clear internal files
                context.filesDir.listFiles { _, name -> name.startsWith("user_avatar_") }?.forEach { it.delete() }
            }
            onComplete()
        }
    }

    fun isFirstRun() = userPreferences.isFirstRun()

    fun setFirstRunComplete() = userPreferences.setFirstRunComplete()

    fun shouldShowOnboarding() = userPreferences.shouldShowOnboarding()

    fun completeOnboarding() = userPreferences.setOnboardingComplete()
}
