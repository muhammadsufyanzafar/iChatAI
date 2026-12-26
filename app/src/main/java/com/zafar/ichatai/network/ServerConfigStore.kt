package com.zafar.ichatai.network

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the owner has set in the control panel: models, features, prices and content. The last copy is kept on the
 * phone, so the app starts with it when the server can't be reached.
 */
@Singleton
class ServerConfigStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ServerApi
) {
    private val prefs = context.getSharedPreferences("server_config", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val mutex = Mutex()
    private var fetchedAt = 0L

    private val _config = MutableStateFlow(
        runCatching { gson.fromJson(prefs.getString(KEY_CONFIG, null), ServerConfig::class.java) }.getOrNull() ?: ServerConfig()
    )
    val config: StateFlow<ServerConfig> = _config.asStateFlow()

    /** Language [config] was fetched in (its FAQs are in this language). */
    val language: String? get() = prefs.getString(KEY_LANGUAGE, null)

    /** Fetches the settings unless they are recent. Returns whether [config] is up to date. */
    suspend fun refresh(force: Boolean = false): Boolean = mutex.withLock {
        val wanted = context.resources.configuration.locales[0].language
        val recent = System.currentTimeMillis() - fetchedAt in 0 until MAX_AGE_MS
        if (!force && recent && wanted == language) return@withLock true
        try {
            val fresh = api.config(wanted)
            prefs.edit().putString(KEY_CONFIG, gson.toJson(fresh)).putString(KEY_LANGUAGE, wanted).apply()
            fetchedAt = System.currentTimeMillis()
            _config.value = fresh
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ServerConfig", "Keeping the saved settings", e)
            false
        }
    }

    private companion object {
        const val KEY_CONFIG = "config"
        const val KEY_LANGUAGE = "language"
        const val MAX_AGE_MS = 10 * 60_000L
    }
}
