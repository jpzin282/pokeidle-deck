package com.pokeidle.deck.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao
interface ConfigDao {
    @Query("SELECT * FROM account_config WHERE accountId = :id")
    fun observe(id: Long): Flow<AccountConfig?>
    @Query("SELECT * FROM account_config WHERE accountId = :id")
    suspend fun get(id: Long): AccountConfig?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(c: AccountConfig)
}
