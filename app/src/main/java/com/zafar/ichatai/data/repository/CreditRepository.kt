package com.zafar.ichatai.data.repository

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.zafar.ichatai.data.local.dao.CreditDao
import com.zafar.ichatai.network.ServerAccount
import com.zafar.ichatai.network.ServerApi
import com.zafar.ichatai.network.ServerCheckIn
import com.zafar.ichatai.network.ServerImport
import com.zafar.ichatai.network.ServerMerge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.util.TimeZone

/** Credits live on the server. The last known balance is kept on the phone, so screens open with it. */
class CreditRepository(context: Context, private val api: ServerApi, private val creditDao: CreditDao) {
    private val prefs = context.getSharedPreferences("server_account", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val mutex = Mutex()

    private val _account = MutableStateFlow(
        runCatching { gson.fromJson(prefs.getString(KEY_ACCOUNT, null), ServerAccount::class.java) }.getOrNull() ?: ServerAccount()
    )
    val account: StateFlow<ServerAccount> = _account.asStateFlow()

    /** Fetches the balance, bringing over (once) what older app versions kept on the phone. Keeps the old value on failure. */
    suspend fun refresh() {
        try {
            update {
                finishMerge()
                val current = api.account()
                if (current.imported) current
                else api.importCredits(ServerImport((creditDao.getTotalCredits().first() ?: 0).coerceAtLeast(0)))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Credits", "Keeping the saved balance", e)
        }
    }

    suspend fun checkIn() = update {
        api.checkIn(ServerCheckIn(TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000))
    }

    suspend fun rewardAd() = update { api.rewardAd() }

    /** Moves the credits of the anonymous account behind [idToken] into the account now signed in. */
    suspend fun mergeFrom(idToken: String) {
        // Saved first, so a lost connection doesn't lose the credits: the next refresh tries again.
        prefs.edit().putString(KEY_MERGE, idToken).apply()
        refresh()
    }

    private suspend fun finishMerge() {
        val idToken = prefs.getString(KEY_MERGE, null) ?: return
        try {
            api.merge(ServerMerge(idToken))
        } catch (e: HttpException) {
            if (e.code() >= 500) throw e // otherwise the server refused for good (expired, too many merges)
            Log.w("Credits", "Merge refused", e)
        }
        prefs.edit().remove(KEY_MERGE).apply()
    }

    /** Erases the account on the server. @throws Exception when it couldn't be erased. */
    suspend fun deleteAccount() = mutex.withLock {
        api.deleteAccount()
        prefs.edit().clear().apply()
        _account.value = ServerAccount()
    }

    private suspend fun update(call: suspend () -> ServerAccount) = mutex.withLock {
        val latest = call()
        prefs.edit().putString(KEY_ACCOUNT, gson.toJson(latest)).apply()
        _account.value = latest
    }

    private companion object {
        const val KEY_ACCOUNT = "account"
        const val KEY_MERGE = "pending_merge"
    }
}
