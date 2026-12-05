package com.pokeidle.deck.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao
interface LogDao {
    @Query("SELECT * FROM operation_log ORDER BY timestamp DESC LIMIT 500")
    fun observeRecent(): Flow<List<OperationLog>>
    @Insert
    suspend fun insert(log: OperationLog)
}
