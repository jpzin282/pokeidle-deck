package com.pokeidle.deck.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Account::class, AccountConfig::class, OperationLog::class],
    version = 2,
    exportSchema = false
)
abstract class DeckDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun configDao(): ConfigDao
    abstract fun logDao(): LogDao

    companion object {
        @Volatile private var INSTANCE: DeckDatabase? = null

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

        fun get(ctx: Context): DeckDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                ctx.applicationContext,
                DeckDatabase::class.java,
                "deck.db"
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
                .also { INSTANCE = it }
        }
    }
}
