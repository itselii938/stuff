package com.eli.lan.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.eli.lan.data.db.dao.*
import com.eli.lan.data.db.entities.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        HistoryEntity::class,
        BookmarkEntity::class,
        TabEntity::class,
        DownloadEntity::class,
        SiteSettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LanDatabase : RoomDatabase() {

    abstract fun historyDao(): HistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun tabDao(): TabDao
    abstract fun downloadDao(): DownloadDao
    abstract fun siteSettingsDao(): SiteSettingsDao

    companion object {
        @Volatile
        private var INSTANCE: LanDatabase? = null

        fun getDatabase(context: Context): LanDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    LanDatabase::class.java,
                    "lan_browser_database"
                )
                    .fallbackToDestructiveMigration(false)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Populate initial Speed Dials
                            CoroutineScope(Dispatchers.IO).launch {
                                val dao = getDatabase(context).bookmarkDao()
                                dao.insertAll(
                                    listOf(
                                        BookmarkEntity(
                                            title = "Google",
                                            url = "https://www.google.com",
                                            isSpeedDial = true,
                                            orderIndex = 0
                                        ),
                                        BookmarkEntity(
                                            title = "GitHub",
                                            url = "https://github.com",
                                            isSpeedDial = true,
                                            orderIndex = 1
                                        ),
                                        BookmarkEntity(
                                            title = "Wikipedia",
                                            url = "https://wikipedia.org",
                                            isSpeedDial = true,
                                            orderIndex = 2
                                        ),
                                        BookmarkEntity(
                                            title = "DuckDuckGo",
                                            url = "https://duckduckgo.com",
                                            isSpeedDial = true,
                                            orderIndex = 3
                                        )
                                    )
                                )
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
