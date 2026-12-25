package com.zafar.ichatai.network

import com.google.gson.Gson
import com.zafar.ichatai.BuildConfig
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * The iChatAI server (see /server). It holds the API keys and everything the owner can change without an app
 * update. Every call is signed by [ServerAuthInterceptor].
 *
 * Every field of the types below has a default, so a field an older or newer server doesn't send keeps it.
 */
interface ServerApi {
    @GET("v1/config") suspend fun config(@Query("lang") language: String): ServerConfig
    @GET("v1/me") suspend fun account(): ServerAccount
    @DELETE("v1/me") suspend fun deleteAccount()
    @POST("v1/me/import") suspend fun importCredits(@Body body: ServerImport): ServerAccount
    @POST("v1/me/merge") suspend fun merge(@Body body: ServerMerge): ServerAccount
    @POST("v1/checkin") suspend fun checkIn(@Body body: ServerCheckIn): ServerAccount
    @POST("v1/rewards/ad") suspend fun rewardAd(): ServerAccount
    @POST("v1/reports") suspend fun report(@Body body: ServerReport)
    @POST("v1/feedback") suspend fun feedback(@Body body: ServerFeedback)

    companion object {
        /** Blank until SERVER_URL is set in local.properties; the app then runs on its built-in content, without chat. */
        val BASE_URL: String = BuildConfig.SERVER_URL.trim().trimEnd('/').let { if (it.isEmpty()) "" else "$it/" }
    }
}

data class ServerConfig(
    val models: List<Model> = emptyList(),
    val features: Features = Features(),
    val pricing: Pricing = Pricing(),
    val announcement: Announcement? = null,
    val faqs: List<Faq> = emptyList(),
    /** Markdown; blank = the text built into the app. */
    val terms: String = "",
    val update: Update = Update(),
    /** Set while the owner has paused the service. */
    val maintenance: Maintenance? = null,
    /** Most attachment data one message may carry. */
    val attachmentBytes: Long = 3_000_000
) {
    data class Model(
        val id: String = "",
        val name: String = "",
        val description: String = "",
        val recommended: Boolean = false,
        val credits: Int = 0,
        val contextLength: Int? = null,
        val maxOutputTokens: Int? = null,
        val supportsVision: Boolean? = null
    )

    data class Features(
        val images: Boolean = true,
        val files: Boolean = true,
        val memory: Boolean = true,
        val savedPrompts: Boolean = true,
        val checkIn: Boolean = true,
        val ads: Boolean = true,
        val subscription: Boolean = true,
        val cloudBackup: Boolean = true,
        val usage: Boolean = true,
        val feedback: Boolean = true
    )

    data class Pricing(
        val adReward: Int = 20,
        val checkInRewards: List<Int> = listOf(5, 10, 15, 20, 25, 30, 100),
        val plans: List<Plan> = listOf(
            Plan(id = "pro_annual", price = "$159.99", period = "year", popular = true, savePercent = 20),
            Plan(id = "pro_monthly", price = "$19.99", period = "month")
        )
    )

    /** Blank [title] / empty [features] = the app's own translated text. */
    data class Plan(
        val id: String = "",
        val title: String = "",
        val price: String = "",
        val period: String = "month",
        val features: List<String> = emptyList(),
        val popular: Boolean = false,
        val savePercent: Int = 0
    )

    data class Announcement(val enabled: Boolean = false, val title: String = "", val body: String = "", val url: String = "")
    data class Faq(val question: String = "", val answer: String = "", val category: String = "")
    data class Maintenance(val message: String = "")

    data class Update(
        val versionCode: Int = 0,
        val versionName: String = "",
        val minVersionCode: Int = 0,
        val releaseDate: String = "",
        val changelog: List<String> = emptyList(),
        val url: String = ""
    )
}

data class ServerAccount(
    val credits: Int = 0,
    val streak: Int = 0,
    val lastCheckInAt: Long = 0,
    val adsLeft: Int = 0,
    /** The balance from before credits lived on the server has been brought over. */
    val imported: Boolean = false,
    val transactions: List<Transaction> = emptyList()
) {
    data class Transaction(val id: Long = 0, val type: String = "", val amount: Int = 0, val at: Long = 0)
}

data class ServerImport(val credits: Int)
data class ServerMerge(val idToken: String)
data class ServerCheckIn(val tzOffsetMinutes: Int)
data class ServerReport(val title: String, val model: String, val excerpt: String, val body: String)
data class ServerFeedback(val title: String, val body: String)

/** Why the server refused, e.g. `already_checked_in`; null when it wasn't the server that failed. Can be read once. */
fun Throwable.serverReason(): String? = runCatching {
    val body = (this as? HttpException)?.response()?.errorBody()?.string()
    Gson().fromJson(body, ApiErrorEnvelope::class.java)?.error?.reason
}.getOrNull()
