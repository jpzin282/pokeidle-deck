package com.pokeidle.deck.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY slotIndex")
    fun observeAll(): Flow<List<Account>>
    @Query("SELECT * FROM accounts ORDER BY slotIndex")
    suspend fun all(): List<Account>
    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun byId(id: Long): Account?
    @Insert
    suspend fun insert(a: Account): Long
    @Update
    suspend fun update(a: Account)
    @Delete
    suspend fun delete(a: Account)
}
