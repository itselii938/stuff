package com.eli.clock.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class Alarm(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val hour: Int,
    val minute: Int,
    val daysOfWeek: String, // Comma-separated string like "1,2,3" for Mon, Tue, Wed
    val isEnabled: Boolean,
    val label: String,
    val isVibrate: Boolean,
    val snoozeDuration: Int = 5, // in minutes
    val ringtoneUri: String? = null,
    val challengeType: String = "NONE" // NONE, MATH, SHAKE
)
