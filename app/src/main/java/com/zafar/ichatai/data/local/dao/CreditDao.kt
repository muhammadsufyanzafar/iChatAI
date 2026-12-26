package com.zafar.ichatai.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Balance from app versions that kept credits on the phone; read once to move it to the server. */
@Dao
interface CreditDao {
    @Query("SELECT SUM(amount) FROM credit_transactions")
    fun getTotalCredits(): Flow<Int?>
}
