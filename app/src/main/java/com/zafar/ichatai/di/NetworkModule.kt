package com.zafar.ichatai.di

import com.zafar.ichatai.BuildConfig
import com.zafar.ichatai.network.FirebaseIdentity
import com.zafar.ichatai.network.Identity
import com.zafar.ichatai.network.ServerApi
import com.zafar.ichatai.network.ServerAuthInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideLoggingInterceptor(): HttpLoggingInterceptor {
        return HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            redactHeader("X-Firebase-AppCheck")
            // BASIC = request line + status only; bodies (user messages) are never logged.
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
    }

    @Provides
    @Singleton
    fun provideIdentity(identity: FirebaseIdentity): Identity = identity

    /** Signed client for the iChatAI server; chat uses the same one with longer timeouts. */
    @Provides
    @Singleton
    fun provideOkHttpClient(loggingInterceptor: HttpLoggingInterceptor, identity: Identity): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                if (ServerApi.BASE_URL.isEmpty()) throw IOException("SERVER_URL is not set in local.properties")
                chain.proceed(chain.request())
            }
            .addInterceptor(ServerAuthInterceptor(identity))
            .addInterceptor(loggingInterceptor)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "iChatAI-Android")
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    @Provides
    @Singleton
    fun provideServerApi(okHttpClient: OkHttpClient): ServerApi =
        Retrofit.Builder()
            .baseUrl(ServerApi.BASE_URL.ifEmpty { "https://not-configured.invalid/" })
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ServerApi::class.java)
}
