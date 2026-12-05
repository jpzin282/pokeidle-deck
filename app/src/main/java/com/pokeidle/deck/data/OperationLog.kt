package com.pokeidle.deck.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "operation_log")
data class OperationLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val type: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)
