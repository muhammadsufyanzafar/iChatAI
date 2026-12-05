package com.zafar.ichatai.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zafar.ichatai.data.local.AppDatabase
import com.zafar.ichatai.data.local.migrations.MIGRATION_11_12
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val dbName = "migration-test"

    @Test
    fun migrate11To12KeepsAllConversations() {
        helper.createDatabase(dbName, 11).use { db ->
            db.insert("chat_sessions", SQLiteDatabase.CONFLICT_FAIL, ContentValues().apply {
                put("id", 1); put("title", "Trip planning"); put("timestamp", 2_000L); put("isPinned", 1); put("isTopPinned", 0)
            })
            listOf(
                Triple("user", "Plan a trip to Hunza", 1_000L),
                Triple("assistant", "Here is a 5-day itinerary…", 1_001L)
            ).forEachIndexed { i, (role, content, ts) ->
                db.insert("chat_messages", SQLiteDatabase.CONFLICT_FAIL, ContentValues().apply {
                    put("id", i + 1); put("sessionId", 1); put("role", role); put("content", content)
                    put("imageUris", ""); put("timestamp", ts)
                })
            }
        }

        // Validates the migrated schema against the exported 12.json (tables, columns, indices, FTS, triggers).
        val db = helper.runMigrationsAndValidate(dbName, 12, true, MIGRATION_11_12)

        db.query("SELECT title, isPinned, createdAt, isArchived, memoryEnabled, summarizedUpToId FROM chat_sessions WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Trip planning", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals(1_000L, c.getLong(2)) // back-filled from the first message
            assertEquals(0, c.getInt(3))
            assertEquals(1, c.getInt(4))
            assertEquals(0L, c.getLong(5))
        }
        db.query("SELECT COUNT(*), MIN(status), MAX(status) FROM chat_messages").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))
            assertEquals("COMPLETE", c.getString(1))
            assertEquals("COMPLETE", c.getString(2))
        }
        // Existing messages are searchable after the FTS rebuild.
        db.query("SELECT rowid FROM chat_messages_fts WHERE chat_messages_fts MATCH 'hunza'").use { c ->
            assertEquals(1, c.count)
        }
        // New rows are indexed by the triggers.
        db.execSQL("INSERT INTO chat_messages (sessionId, role, content, imageUris, timestamp, status, usageEstimated, updatedAt) VALUES (1, 'user', 'karakoram highway', '', 3000, 'COMPLETE', 0, 3000)")
        db.query("SELECT rowid FROM chat_messages_fts WHERE chat_messages_fts MATCH 'karakoram'").use { c ->
            assertEquals(1, c.count)
        }
        db.close()
    }
}
