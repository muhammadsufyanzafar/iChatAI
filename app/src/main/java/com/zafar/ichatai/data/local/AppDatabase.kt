package com.zafar.ichatai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.zafar.ichatai.data.local.dao.ChatDao
import com.zafar.ichatai.data.local.dao.CheckInDao
import com.zafar.ichatai.data.local.dao.CreditDao
import com.zafar.ichatai.data.local.dao.MemoryDao
import com.zafar.ichatai.data.local.dao.NotificationPreferencesDao
import com.zafar.ichatai.data.local.dao.PromptDao
import com.zafar.ichatai.data.local.dao.UsageDao
import com.zafar.ichatai.data.local.dao.UserDao
import com.zafar.ichatai.data.local.entity.ChatMessageEntity
import com.zafar.ichatai.data.local.entity.ChatMessageFts
import com.zafar.ichatai.data.local.entity.ChatSessionEntity
import com.zafar.ichatai.data.local.entity.CheckInStateEntity
import com.zafar.ichatai.data.local.entity.CreditTransactionEntity
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.local.entity.NotificationPreferencesEntity
import com.zafar.ichatai.data.local.entity.PromptFolderEntity
import com.zafar.ichatai.data.local.entity.SavedPromptEntity
import com.zafar.ichatai.data.local.entity.UsageRecordEntity
import com.zafar.ichatai.data.local.entity.UserEntity
import com.zafar.ichatai.data.local.migrations.MIGRATION_11_12

@Database(
    entities = [
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        ChatMessageFts::class,
        PromptFolderEntity::class,
        SavedPromptEntity::class,
        CreditTransactionEntity::class,
        CheckInStateEntity::class,
        UserEntity::class,
        NotificationPreferencesEntity::class,
        MemoryEntity::class,
        UsageRecordEntity::class
    ],
    version = AppDatabase.VERSION,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun promptDao(): PromptDao
    abstract fun creditDao(): CreditDao
    abstract fun checkInDao(): CheckInDao
    abstract fun userDao(): UserDao
    abstract fun notificationPreferencesDao(): NotificationPreferencesDao
    abstract fun memoryDao(): MemoryDao
    abstract fun usageDao(): UsageDao

    companion object {
        const val VERSION = 12
        const val NAME = "ichat_database"

        /** Every explicit migration. Add new ones here; never remove old ones. */
        val MIGRATIONS = arrayOf(MIGRATION_11_12)

        /**
         * Versions released before schemas were exported. No schema for them exists anywhere, and the app
         * already wiped them destructively before v12, so only these keep the destructive fallback.
         * Every version >= 11 migrates explicitly; a missing migration crashes instead of deleting data.
         */
        private val UNMIGRATABLE_LEGACY_VERSIONS = (1..10).toList().toIntArray()

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                    .addMigrations(*MIGRATIONS)
                    .fallbackToDestructiveMigrationFrom(*UNMIGRATABLE_LEGACY_VERSIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
