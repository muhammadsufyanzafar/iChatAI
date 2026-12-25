package com.zafar.ichatai.di

import android.content.Context
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.dao.CreditDao
import com.zafar.ichatai.data.local.dao.PromptDao
import com.zafar.ichatai.data.repository.AttachmentStore
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.data.repository.HelpRepository
import com.zafar.ichatai.data.repository.MemoryRepository
import com.zafar.ichatai.data.repository.PromptRepository
import com.zafar.ichatai.data.repository.UsageRepository
import com.zafar.ichatai.network.ServerApi
import com.zafar.ichatai.network.ServerConfigStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    @Provides
    @Singleton
    fun provideHelpRepository(@ApplicationContext context: Context, server: ServerConfigStore): HelpRepository =
        HelpRepository(context, server)

    @Provides
    @Singleton
    fun provideChatRepository(database: AppDatabase, attachments: AttachmentStore): ChatRepository =
        ChatRepository(database, deleteFiles = attachments::delete)

    @Provides
    @Singleton
    fun provideMemoryRepository(database: AppDatabase): MemoryRepository = MemoryRepository(database.memoryDao())

    @Provides
    @Singleton
    fun provideUsageRepository(database: AppDatabase): UsageRepository = UsageRepository(database.usageDao())

    @Provides
    @Singleton
    fun provideCreditRepository(@ApplicationContext context: Context, api: ServerApi, creditDao: CreditDao): CreditRepository =
        CreditRepository(context, api, creditDao)

    @Provides
    @Singleton
    fun providePromptRepository(promptDao: PromptDao): PromptRepository = PromptRepository(promptDao)
}
