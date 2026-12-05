package com.zafar.ichatai.network

import android.util.Log
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.zafar.ichatai.data.AIModel
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteConfigManager @Inject constructor() {
    private val remoteConfig: FirebaseRemoteConfig = FirebaseRemoteConfig.getInstance()

    init {
        val interval = if (com.zafar.ichatai.BuildConfig.DEBUG) 0L else 3600L
        val configSettings = FirebaseRemoteConfigSettings.Builder()
            .setMinimumFetchIntervalInSeconds(interval)
            .setFetchTimeoutInSeconds(FETCH_TIMEOUT_SECONDS)
            .build()
        remoteConfig.setConfigSettingsAsync(configSettings)
    }

    suspend fun fetchAndActivate(): Boolean {
        return try {
            val result = remoteConfig.fetchAndActivate().await()
            Log.d("RemoteConfig", "Fetch and activate result: $result")
            result
        } catch (e: Exception) {
            Log.e("RemoteConfig", "Fetch failed", e)
            false
        }
    }

    /**
     * True when the most recent fetch reached the server (or was served from the fetch cache inside the minimum
     * interval). `fetchAndActivate()` returning false only means nothing new was activated, so it can't be used.
     */
    fun lastFetchSucceeded(): Boolean =
        remoteConfig.info.lastFetchStatus == FirebaseRemoteConfig.LAST_FETCH_STATUS_SUCCESS

    fun getAIModels(): List<AIModel> {
        val json = remoteConfig.getString("ai_models")

        if (json.isBlank()) {
            return emptyList()
        }

        return try {
            val type = object : TypeToken<List<AIModel>>() {}.type
            Gson().fromJson<List<AIModel>>(json, type)
                ?: emptyList()

        } catch (e: Exception) {
            Log.e(
                "RemoteConfig",
                "Failed to parse AI models",
                e
            )
            emptyList()
        }
    }

    private companion object {
        /** Firebase's default is 60 s; startup waits for this fetch, so fail fast and keep the cached values. */
        const val FETCH_TIMEOUT_SECONDS = 10L
    }
}
