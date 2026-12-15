package com.pokeidle.deck.data

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(tableName = "account_config", primaryKeys = ["accountId"])
data class AccountConfig(
    @ColumnInfo(name = "accountId") val accountId: Long,
    val restockBalls: Boolean = true,
    val restockRevives: Boolean = true,
    val restockPotions: Boolean = true,
    val minGold: Int = 1000,
    @ColumnInfo(defaultValue = "0") val restockEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "10") val minBallStock: Int = 10,
    @ColumnInfo(defaultValue = "50") val buyBallQty: Int = 50,
    @ColumnInfo(defaultValue = "5") val minPotionStock: Int = 5,
    @ColumnInfo(defaultValue = "20") val buyPotionQty: Int = 20,
    @ColumnInfo(defaultValue = "2") val minReviveStock: Int = 2,
    @ColumnInfo(defaultValue = "5") val buyReviveQty: Int = 5,
    val ultraMode: Boolean = false,
    val reduceAnimations: Boolean = false,
    val zoomPercent: Int = 100,
    val voteEnabled: Boolean = true
)
