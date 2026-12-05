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
    val ultraMode: Boolean = false,
    val reduceAnimations: Boolean = false,
    val zoomPercent: Int = 100,
    val voteEnabled: Boolean = true
)
