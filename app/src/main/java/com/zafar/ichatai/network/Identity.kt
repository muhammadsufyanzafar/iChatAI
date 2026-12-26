package com.zafar.ichatai.network

import android.content.Context
import android.os.SystemClock
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.zafar.ichatai.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/** Proves to the server which install is calling. No personal data: an anonymous account unless the user signs in. */
interface Identity {
    /** @throws IOException when offline, [SignInFailedException] when an identity can't be created. */
    suspend fun token(forceRefresh: Boolean): String

    /** Proof that this is the genuine app on a genuine device; null when unavailable (always in debug builds). */
    suspend fun appCheckToken(): String?
}

class SignInFailedException(cause: Throwable) : IOException("Could not identify this install", cause)

@Singleton
class FirebaseIdentity @Inject constructor(@ApplicationContext private val context: Context) : Identity {
    private val mutex = Mutex()
    @Volatile private var skipAppCheckUntil = 0L

    // The lock stops parallel first requests from creating several accounts.
    override suspend fun token(forceRefresh: Boolean): String = mutex.withLock {
        try {
            withTimeout(SIGN_IN_TIMEOUT_MS) {
                val auth = FirebaseAuth.getInstance()
                try {
                    (auth.currentUser ?: auth.newAccount()).freshToken(forceRefresh)
                } catch (e: FirebaseAuthInvalidUserException) {
                    if (e.errorCode == "ERROR_USER_DISABLED") throw e
                    // The account was deleted elsewhere: start over with a new one.
                    auth.newAccount().freshToken(false)
                }
            }
        } catch (e: TimeoutCancellationException) {
            throw SocketTimeoutException("Sign-in timed out")
        } catch (e: FirebaseNetworkException) {
            throw IOException(e)
        } catch (e: FirebaseException) {
            throw SignInFailedException(e)
        }
    }

    /**
     * Ties this install to the user's Google account, so credits follow them to a new phone. When that account
     * already exists from another phone, returns a token of the account used until now, whose credits should be merged.
     */
    suspend fun useGoogleAccount(googleIdToken: String): String? = mutex.withLock {
        val auth = FirebaseAuth.getInstance()
        val credential = GoogleAuthProvider.getCredential(googleIdToken, null)
        val current = auth.currentUser
        if (current == null || !current.isAnonymous) {
            auth.signInWithCredential(credential).await()
            return@withLock null
        }
        try {
            current.linkWithCredential(credential).await()
            current.freshToken(force = true) // the token must say it is a Google account from now on
            null
        } catch (e: FirebaseAuthUserCollisionException) {
            val previous = current.freshToken(force = false)
            auth.signInWithCredential(e.updatedCredential ?: credential).await()
            previous
        }
    }

    /** Removes the account from Firebase; the next request gets a new anonymous one. */
    suspend fun delete() = mutex.withLock {
        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser ?: return@withLock
        try {
            user.delete().await()
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            // Google accounts have to prove themselves again before they can be deleted.
            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(context.getString(R.string.default_web_client_id)).requestEmail().build()
            val google = GoogleSignIn.getClient(context, options).silentSignIn().await()
            user.reauthenticate(GoogleAuthProvider.getCredential(google.idToken, null)).await()
            user.delete().await()
        } finally {
            auth.signOut()
        }
    }

    private suspend fun FirebaseAuth.newAccount(): FirebaseUser {
        signOut()
        return checkNotNull(signInAnonymously().await().user)
    }

    private suspend fun FirebaseUser.freshToken(force: Boolean) = checkNotNull(getIdToken(force).await().token)

    override suspend fun appCheckToken(): String? {
        if (SystemClock.elapsedRealtime() < skipAppCheckUntil) return null
        val token = withTimeoutOrNull(APP_CHECK_TIMEOUT_MS) {
            try {
                FirebaseAppCheck.getInstance().getAppCheckToken(false).await().token
            } catch (e: FirebaseException) {
                null
            }
        }
        // Phones without Play services never get one: don't make every message wait for it.
        if (token == null) skipAppCheckUntil = SystemClock.elapsedRealtime() + APP_CHECK_PAUSE_MS
        return token
    }

    private companion object {
        const val SIGN_IN_TIMEOUT_MS = 20_000L
        const val APP_CHECK_TIMEOUT_MS = 5_000L
        const val APP_CHECK_PAUSE_MS = 10 * 60_000L
    }
}

/** Signs every request to the server; a rejected token is renewed once. */
class ServerAuthInterceptor(private val identity: Identity) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(sign(chain.request(), forceRefresh = false))
        if (response.code != 401) return response
        response.close()
        return chain.proceed(sign(chain.request(), forceRefresh = true))
    }

    // Blocking is fine: OkHttp calls interceptors on its own or an IO thread, and tokens are cached for an hour.
    private fun sign(request: Request, forceRefresh: Boolean): Request = runBlocking {
        request.newBuilder()
            .header("Authorization", "Bearer " + identity.token(forceRefresh))
            .apply { identity.appCheckToken()?.let { header("X-Firebase-AppCheck", it) } }
            .build()
    }
}
