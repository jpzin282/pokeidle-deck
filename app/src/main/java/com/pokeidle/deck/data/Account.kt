package com.pokeidle.deck.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "accounts", indices = [Index(value = ["slotIndex"], unique = true)])
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isEnabled: Boolean = true,
    @ColumnInfo(defaultValue = "-1") val slotIndex: Int = -1
)
