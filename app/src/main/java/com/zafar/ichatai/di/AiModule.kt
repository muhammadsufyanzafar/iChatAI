package com.zafar.ichatai.di

import com.zafar.ichatai.ai.AiSettings
import com.zafar.ichatai.ai.ChatEngine
import com.zafar.ichatai.ai.AttachmentReader
import com.zafar.ichatai.ai.ModelCatalog
import com.zafar.ichatai.ai.ModelProvider
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.MemoryRepository
import com.zafar.ichatai.data.repository.UsageRepository
import com.zafar.ichatai.network.OpenRouterClient
import com.zafar.ichatai.network.ServerApi
import com.zafar.ichatai.network.ServerConfigStore
import com.zafar.ichatai.data.repository.AttachmentStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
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
    fun provideOpenRouterClient(serverClient: OkHttpClient): OpenRouterClient {
        val http = serverClient.newBuilder()
            // Per-read timeout: free models can pause between streamed chunks.
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
        return OpenRouterClient(http, baseUrl = if (ServerApi.BASE_URL.isEmpty()) "" else ServerApi.BASE_URL + "v1/")
    }

    /** The user's settings, limited to what the owner has switched on. */
    @Provides
    @Singleton
    fun provideAiSettings(preferences: UserPreferences, server: ServerConfigStore): AiSettings =
        object : AiSettings by preferences {
            override val memoryEnabled get() = preferences.memoryEnabled && server.config.value.features.memory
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
        attachments: AttachmentReader,
        @ApplicationScope scope: CoroutineScope
    ): ChatEngine = ChatEngine(chats, memories, usage, client, models, settings, attachments, scope)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AiBindings {
    @Binds
    abstract fun bindModelProvider(catalog: ModelCatalog): ModelProvider

    @Binds
    abstract fun bindAttachmentReader(store: AttachmentStore): AttachmentReader
}
