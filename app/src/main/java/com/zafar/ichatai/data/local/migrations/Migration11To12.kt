package com.zafar.ichatai.data.local.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v11 → v12. Purely additive: new columns with defaults, new tables, new indexes, FTS index.
 * No existing user row is deleted or rewritten (other than back-filling `createdAt` and the FTS index).
 *
 * The SQL mirrors the v12 schema Room exported to app/schemas (validated by MigrationTest).
 */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // ---- chat_sessions
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN modelId TEXT")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN systemPrompt TEXT")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN summary TEXT")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN summarizedUpToId INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN summaryUpdatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN memoryEnabled INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE chat_sessions ADD COLUMN titleIsCustom INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE chat_sessions SET createdAt = COALESCE((SELECT MIN(m.timestamp) FROM chat_messages m WHERE m.sessionId = chat_sessions.id), timestamp)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_chat_sessions_isArchived_isTopPinned_isPinned_timestamp` " +
                "ON `chat_sessions` (`isArchived`, `isTopPinned`, `isPinned`, `timestamp`)"
        )

        // ---- chat_messages
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETE'")
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN modelId TEXT")
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN promptTokens INTEGER")
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN completionTokens INTEGER")
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN usageEstimated INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN errorMessage TEXT")
        db.execSQL("ALTER TABLE chat_messages ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE chat_messages SET updatedAt = timestamp")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_chat_messages_sessionId_timestamp_id` " +
                "ON `chat_messages` (`sessionId`, `timestamp`, `id`)"
        )

        // ---- memories
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`content` TEXT NOT NULL, `category` TEXT NOT NULL, `sourceSessionId` INTEGER, " +
                "`importance` INTEGER NOT NULL DEFAULT 3, `confidence` REAL NOT NULL DEFAULT 1.0, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `expiresAt` INTEGER, " +
                "`isUserConfirmed` INTEGER NOT NULL DEFAULT 0, `isEnabled` INTEGER NOT NULL DEFAULT 1, " +
                "FOREIGN KEY(`sourceSessionId`) REFERENCES `chat_sessions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_sourceSessionId` ON `memories` (`sourceSessionId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_isEnabled_importance` ON `memories` (`isEnabled`, `importance`)")

        // ---- usage_records
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `usage_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sessionId` INTEGER, `modelId` TEXT NOT NULL, `kind` TEXT NOT NULL, `promptTokens` INTEGER NOT NULL, " +
                "`completionTokens` INTEGER NOT NULL, `totalTokens` INTEGER NOT NULL, `isEstimated` INTEGER NOT NULL, " +
                "`status` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_usage_records_timestamp` ON `usage_records` (`timestamp`)")

        // ---- full-text search (external content) + the sync triggers Room expects
        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `chat_messages_fts` USING FTS4(`content` TEXT NOT NULL, content=`chat_messages`)")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_BEFORE_UPDATE BEFORE UPDATE ON `chat_messages` BEGIN DELETE FROM `chat_messages_fts` WHERE `docid`=OLD.`rowid`; END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_BEFORE_DELETE BEFORE DELETE ON `chat_messages` BEGIN DELETE FROM `chat_messages_fts` WHERE `docid`=OLD.`rowid`; END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_AFTER_UPDATE AFTER UPDATE ON `chat_messages` BEGIN INSERT INTO `chat_messages_fts`(`docid`, `content`) VALUES (NEW.`rowid`, NEW.`content`); END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_AFTER_INSERT AFTER INSERT ON `chat_messages` BEGIN INSERT INTO `chat_messages_fts`(`docid`, `content`) VALUES (NEW.`rowid`, NEW.`content`); END")
        db.execSQL("INSERT INTO `chat_messages_fts`(`chat_messages_fts`) VALUES('rebuild')")
    }
}
