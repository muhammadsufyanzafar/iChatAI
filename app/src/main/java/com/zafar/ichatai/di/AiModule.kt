package com.zafar.ichatai.di

import com.zafar.ichatai.BuildConfig
import com.zafar.ichatai.ai.AiSettings
import com.zafar.ichatai.ai.ChatEngine
import com.zafar.ichatai.ai.ImageEncoder
import com.zafar.ichatai.ai.ModelCatalog
import com.zafar.ichatai.ai.ModelProvider
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.MemoryRepository
import com.zafar.ichatai.data.repository.UsageRepository
import com.zafar.ichatai.network.OpenRouterClient
import com.zafar.ichatai.utils.AndroidImageEncoder
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Process-wide scope for work that must outlive a screen (an in-flight AI reply, summarization). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @Singleton
    fun provideOpenRouterClient(): OpenRouterClient {
        val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            // Per-read timeout: free models can pause between streamed chunks.
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    redactHeader("Authorization")
                    // BASIC = request line + status only; bodies (user messages) are never logged.
                    level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
                }
            )
            .build()
        return OpenRouterClient(http)
    }

    @Provides
    @Singleton
    fun provideChatEngine(
        chats: ChatRepository,
        memories: MemoryRepository,
        usage: UsageRepository,
        client: OpenRouterClient,
        models: ModelProvider,
        settings: AiSettings,
        images: ImageEncoder,
        @ApplicationScope scope: CoroutineScope
    ): ChatEngine = ChatEngine(chats, memories, usage, client, models, settings, images, scope)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AiBindings {
    @Binds
    abstract fun bindModelProvider(catalog: ModelCatalog): ModelProvider

    @Binds
    abstract fun bindAiSettings(preferences: UserPreferences): AiSettings

    @Binds
    abstract fun bindImageEncoder(encoder: AndroidImageEncoder): ImageEncoder
}
