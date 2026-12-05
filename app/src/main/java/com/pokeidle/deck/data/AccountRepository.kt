package com.pokeidle.deck.data
import kotlinx.coroutines.flow.Flow
class AccountRepository(private val db: DeckDatabase) {
    fun observeAccounts(): Flow<List<Account>> = db.accountDao().observeAll()
    suspend fun accountsOnce(): List<Account> = db.accountDao().all()
    fun observeConfig(accountId: Long): Flow<AccountConfig?> = db.configDao().observe(accountId)
    suspend fun create(label: String): Long {
        val id = db.accountDao().insert(Account(label = label))
        db.configDao().upsert(AccountConfig(accountId = id))
        return id
    }
    suspend fun rename(id: Long, label: String) {
        val acc = db.accountDao().byId(id) ?: return
        db.accountDao().update(acc.copy(label = label))
    }
    suspend fun delete(id: Long) {
        val acc = db.accountDao().byId(id) ?: return
        db.accountDao().delete(acc)
    }
    suspend fun config(id: Long): AccountConfig = db.configDao().get(id) ?: AccountConfig(accountId = id)
    suspend fun updateConfig(c: AccountConfig) = db.configDao().upsert(c)
    suspend fun resetConfig(accountId: Long) { db.configDao().upsert(AccountConfig(accountId = accountId)) }
    suspend fun log(accountId: Long, type: String, message: String) {
        db.logDao().insert(OperationLog(accountId = accountId, type = type, message = message))
    }
}
