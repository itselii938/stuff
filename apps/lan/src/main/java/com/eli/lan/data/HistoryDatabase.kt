package com.eli.lan.data

import android.content.Context
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.dao.HistoryDao
import com.eli.lan.data.db.entities.HistoryEntity

typealias HistoryEntry = HistoryEntity
typealias HistoryDao = HistoryDao

object HistoryDatabase {
    fun getDatabase(context: Context): LanDatabase {
        return LanDatabase.getDatabase(context)
    }
}
