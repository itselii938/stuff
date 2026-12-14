package com.yilai.stuff.channel.telemetry

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Raw usage events, accumulated locally for one upload cycle and deleted
 * once the weekly report has been accepted by the server.
 */
@Entity(tableName = "events")
internal data class TelemetryEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val appId: String? = null,
    val textValue: String? = null,
    val longValue: Long = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
internal interface TelemetryDao {
    @Insert
    suspend fun insert(event: TelemetryEvent)

    @Query("SELECT * FROM events WHERE createdAt >= :since ORDER BY id ASC")
    suspend fun since(since: Long): List<TelemetryEvent>

    @Query("SELECT MAX(id) FROM events")
    suspend fun newestId(): Long?

    @Query("DELETE FROM events WHERE id <= :maxId")
    suspend fun deleteUpTo(maxId: Long)

    @Query("SELECT COUNT(*) FROM events")
    suspend fun count(): Int
}

@Database(entities = [TelemetryEvent::class], version = 1, exportSchema = false)
internal abstract class TelemetryDatabase : RoomDatabase() {
    abstract fun dao(): TelemetryDao

    companion object {
        @Volatile
        private var instance: TelemetryDatabase? = null

        fun get(context: Context): TelemetryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TelemetryDatabase::class.java,
                    "stuff-telemetry.db"
                ).build().also { instance = it }
            }
    }
}
