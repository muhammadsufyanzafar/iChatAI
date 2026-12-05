package com.zafar.ichatai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.data.local.entity.ModelUsageTotals
import com.zafar.ichatai.data.local.entity.UsageRecordEntity
import com.zafar.ichatai.data.local.entity.UsageTotals
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY importance DESC, updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    /** Memories eligible for retrieval right now (enabled and not expired). */
    @Query("SELECT * FROM memories WHERE isEnabled = 1 AND (expiresAt IS NULL OR expiresAt > :now)")
    suspend fun getActive(now: Long): List<MemoryEntity>

    @Query("SELECT * FROM memories")
    suspend fun getAll(): List<MemoryEntity>

    @Query("SELECT COUNT(*) FROM memories")
    suspend fun count(): Int

    @Insert
    suspend fun insert(memory: MemoryEntity): Long

    @Update
    suspend fun update(memory: MemoryEntity)

    @Query("UPDATE memories SET isEnabled = :enabled, updatedAt = :now WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, now: Long)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()

    @Query("DELETE FROM memories WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpired(now: Long)

    /** Drops the least important, oldest unconfirmed memories beyond [keep]. */
    @Query(
        """
        DELETE FROM memories WHERE id IN (
            SELECT id FROM memories WHERE isUserConfirmed = 0
            ORDER BY importance ASC, updatedAt ASC
            LIMIT MAX(0, (SELECT COUNT(*) FROM memories) - :keep)
        )
        """
    )
    suspend fun trimTo(keep: Int)
}

@Dao
interface UsageDao {
    @Insert
    suspend fun insert(record: UsageRecordEntity)

    @Query(
        """
        SELECT COUNT(*) AS requests,
               COALESCE(SUM(promptTokens), 0) AS promptTokens,
               COALESCE(SUM(completionTokens), 0) AS completionTokens,
               COALESCE(SUM(totalTokens), 0) AS totalTokens,
               COALESCE(SUM(CASE WHEN isEstimated = 1 THEN 1 ELSE 0 END), 0) AS estimatedRequests
        FROM usage_records WHERE timestamp >= :since AND status = 'SUCCESS'
        """
    )
    fun observeTotalsSince(since: Long): Flow<UsageTotals>

    @Query(
        """
        SELECT modelId, COUNT(*) AS requests, COALESCE(SUM(totalTokens), 0) AS totalTokens
        FROM usage_records WHERE timestamp >= :since AND status = 'SUCCESS'
        GROUP BY modelId ORDER BY totalTokens DESC
        """
    )
    fun observeByModelSince(since: Long): Flow<List<ModelUsageTotals>>

    @Query("SELECT COUNT(*) FROM usage_records WHERE timestamp >= :since AND status = 'ERROR'")
    fun observeErrorsSince(since: Long): Flow<Int>

    @Query("DELETE FROM usage_records WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM usage_records")
    suspend fun deleteAll()
}
