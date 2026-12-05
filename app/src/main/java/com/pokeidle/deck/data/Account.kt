package com.pokeidle.deck.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isEnabled: Boolean = true
)
