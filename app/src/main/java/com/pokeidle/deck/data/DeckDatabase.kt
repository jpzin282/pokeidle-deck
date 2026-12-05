package com.pokeidle.deck.data
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
@Database(entities = [Account::class, AccountConfig::class, OperationLog::class], version = 1, exportSchema = false)
abstract class DeckDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun configDao(): ConfigDao
    abstract fun logDao(): LogDao
    companion object {
        @Volatile private var INSTANCE: DeckDatabase? = null
        fun get(ctx: Context): DeckDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(ctx.applicationContext, DeckDatabase::class.java, "deck.db").fallbackToDestructiveMigration().build().also { INSTANCE = it }
        }
    }
}
