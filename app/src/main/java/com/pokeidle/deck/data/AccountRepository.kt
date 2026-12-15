package com.pokeidle.deck.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

class AccountRepository(private val db: DeckDatabase) {
    fun observeAccounts(): Flow<List<Account>> = db.accountDao().observeAll()
    suspend fun accountsOnce(): List<Account> = db.accountDao().all()
    fun observeConfig(accountId: Long): Flow<AccountConfig?> = db.configDao().observe(accountId)

    suspend fun ensureFourSlots() {
        db.withTransaction {
            val dao = db.accountDao()
            val occupiedSlots = dao.all().map { it.slotIndex }.toMutableSet()
            for (slot in 0 until SLOT_COUNT) {
                if (slot !in occupiedSlots) {
                    val id = dao.insert(Account(label = "Conta ${slot + 1}", slotIndex = slot))
                    db.configDao().upsert(AccountConfig(accountId = id))
                    occupiedSlots.add(slot)
                }
            }
        }
    }

    suspend fun rename(id: Long, label: String) {
        val acc = db.accountDao().byId(id) ?: return
        db.accountDao().update(acc.copy(label = label))
    }

    suspend fun resetSlot(id: Long) {
        val dao = db.accountDao()
        val acc = dao.byId(id) ?: return
        dao.update(acc.copy(label = "Conta ${acc.slotIndex + 1}", isEnabled = true))
        db.configDao().upsert(AccountConfig(accountId = id))
    }

    suspend fun config(id: Long): AccountConfig = db.configDao().get(id) ?: AccountConfig(accountId = id)
    suspend fun updateConfig(c: AccountConfig) = db.configDao().upsert(c)
    suspend fun resetConfig(accountId: Long) { db.configDao().upsert(AccountConfig(accountId = accountId)) }
    suspend fun log(accountId: Long, type: String, message: String) {
        db.logDao().insert(OperationLog(accountId = accountId, type = type, message = message))
    }

    private companion object { const val SLOT_COUNT = 4 }
}
