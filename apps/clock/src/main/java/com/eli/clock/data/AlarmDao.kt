package com.eli.clock.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms")
    fun getAllAlarms(): Flow<List<Alarm>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlarm(alarm: Alarm): Long

    @Update
    suspend fun updateAlarm(alarm: Alarm)

    @Delete
    suspend fun deleteAlarm(alarm: Alarm)

    @Query("SELECT * FROM alarms WHERE isEnabled = 1")
    fun getEnabledAlarms(): Flow<List<Alarm>>

    // World Clock methods
    @Query("SELECT * FROM world_clocks")
    fun getAllWorldClocks(): Flow<List<WorldClock>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorldClock(worldClock: WorldClock): Long

    @Delete
    suspend fun deleteWorldClock(worldClock: WorldClock)

    // Money Session methods
    @Query("SELECT * FROM money_sessions ORDER BY startTime DESC")
    fun getAllMoneySessions(): Flow<List<MoneySession>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMoneySession(session: MoneySession): Long

    @Update
    suspend fun updateMoneySession(session: MoneySession)

    @Delete
    suspend fun deleteMoneySession(session: MoneySession)
}
