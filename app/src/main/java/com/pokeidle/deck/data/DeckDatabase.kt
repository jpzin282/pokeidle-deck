package com.pokeidle.deck.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Account::class, AccountConfig::class, OperationLog::class],
    version = 3,
    exportSchema = false
)
abstract class DeckDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun configDao(): ConfigDao
    abstract fun logDao(): LogDao

    companion object {
        @Volatile private var INSTANCE: DeckDatabase? = null
        private const val SLOT_COUNT = 4

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE account_config ADD COLUMN restockEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE account_config ADD COLUMN minBallStock INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE account_config ADD COLUMN buyBallQty INTEGER NOT NULL DEFAULT 50")
                db.execSQL("ALTER TABLE account_config ADD COLUMN minPotionStock INTEGER NOT NULL DEFAULT 5")
                db.execSQL("ALTER TABLE account_config ADD COLUMN buyPotionQty INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE account_config ADD COLUMN minReviveStock INTEGER NOT NULL DEFAULT 2")
                db.execSQL("ALTER TABLE account_config ADD COLUMN buyReviveQty INTEGER NOT NULL DEFAULT 5")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN slotIndex INTEGER NOT NULL DEFAULT -1")
                val ids = mutableListOf<Long>()
                db.query("SELECT id FROM accounts ORDER BY id").use { cursor ->
                    while (cursor.moveToNext()) ids.add(cursor.getLong(0))
                }
                val used = mutableSetOf<Int>()
                ids.forEach { id ->
                    val preferred = (id - 1L).toInt()
                    val slot = if (preferred in 0 until SLOT_COUNT && used.add(preferred)) {
                        preferred
                    } else {
                        (0 until SLOT_COUNT).firstOrNull { used.add(it) } ?: (SLOT_COUNT + used.size)
                    }
                    db.execSQL("UPDATE accounts SET slotIndex = ? WHERE id = ?", arrayOf<Any?>(slot, id))
                }
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_accounts_slotIndex ON accounts(slotIndex)")
            }
        }

        fun get(ctx: Context): DeckDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(ctx.applicationContext, DeckDatabase::class.java, "deck.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration()
                .build()
                .also { INSTANCE = it }
        }
    }
}
