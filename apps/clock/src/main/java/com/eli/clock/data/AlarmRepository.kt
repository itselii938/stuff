package com.eli.clock.data

import kotlinx.coroutines.flow.Flow

class AlarmRepository(private val alarmDao: AlarmDao) {
    val allAlarms: Flow<List<Alarm>> = alarmDao.getAllAlarms()
    val enabledAlarms: Flow<List<Alarm>> = alarmDao.getEnabledAlarms()
    val allWorldClocks: Flow<List<WorldClock>> = alarmDao.getAllWorldClocks()
    val allMoneySessions: Flow<List<MoneySession>> = alarmDao.getAllMoneySessions()

    suspend fun insert(alarm: Alarm): Long {
        return alarmDao.insertAlarm(alarm)
    }

    suspend fun update(alarm: Alarm) {
        alarmDao.updateAlarm(alarm)
    }

    suspend fun delete(alarm: Alarm) {
        alarmDao.deleteAlarm(alarm)
    }

    suspend fun insertWorldClock(worldClock: WorldClock) {
        alarmDao.insertWorldClock(worldClock)
    }

    suspend fun deleteWorldClock(worldClock: WorldClock) {
        alarmDao.deleteWorldClock(worldClock)
    }

    suspend fun insertMoneySession(session: MoneySession) {
        alarmDao.insertMoneySession(session)
    }

    suspend fun updateMoneySession(session: MoneySession) {
        alarmDao.updateMoneySession(session)
    }

    suspend fun deleteMoneySession(session: MoneySession) {
        alarmDao.deleteMoneySession(session)
    }
}
