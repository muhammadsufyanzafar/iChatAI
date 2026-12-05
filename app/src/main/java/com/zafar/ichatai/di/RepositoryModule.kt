package com.zafar.ichatai.di

import android.content.Context
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.dao.CreditDao
import com.zafar.ichatai.data.local.dao.PromptDao
import com.zafar.ichatai.data.repository.ChatRepository
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.data.repository.HelpRepository
import com.zafar.ichatai.data.repository.MemoryRepository
import com.zafar.ichatai.data.repository.PromptRepository
import com.zafar.ichatai.data.repository.UsageRepository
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
    fun provideHelpRepository(@ApplicationContext context: Context): HelpRepository = HelpRepository(context)

    @Provides
    @Singleton
    fun provideChatRepository(database: AppDatabase): ChatRepository = ChatRepository(database)

    @Provides
    @Singleton
    fun provideMemoryRepository(database: AppDatabase): MemoryRepository = MemoryRepository(database.memoryDao())

    @Provides
    @Singleton
    fun provideUsageRepository(database: AppDatabase): UsageRepository = UsageRepository(database.usageDao())

    @Provides
    @Singleton
    fun provideCreditRepository(creditDao: CreditDao): CreditRepository = CreditRepository(creditDao)

    @Provides
    @Singleton
    fun providePromptRepository(promptDao: PromptDao): PromptRepository = PromptRepository(promptDao)
}
