package com.eli.clock.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "money_sessions")
data class MoneySession(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val startTime: Long,
    val durationMs: Long,
    val earnRate: Double,
    val totalEarned: Double,
    val isExcluded: Boolean = false
)
