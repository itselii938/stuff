package com.eli.lan.data.db.dao

import androidx.room.*
import com.eli.lan.data.db.entities.HistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity): Long

    @Update
    suspend fun update(entry: HistoryEntity)

    @Query("SELECT * FROM history WHERE url = :url ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestByUrl(url: String): HistoryEntity?

    @Transaction
    suspend fun recordVisit(url: String, title: String) {
        if (url.isBlank() || url.startsWith("file://") || url.startsWith("about:") || url.startsWith("lan://")) {
            return
        }
        val existing = getLatestByUrl(url)
        val now = System.currentTimeMillis()
        // If visited within last 6 hours, update instead of creating a duplicate row
        if (existing != null && (now - existing.timestamp) < 6 * 3600 * 1000) {
            val updatedTitle = if (title.isNotBlank()) title else existing.title
            update(existing.copy(title = updatedTitle, timestamp = now, visitCount = existing.visitCount + 1))
        } else {
            insert(HistoryEntity(url = url, title = title.ifBlank { url }, timestamp = now, visitCount = 1))
        }
    }

    @Query("SELECT * FROM history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchHistory(query: String): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentHistory(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY visitCount DESC, timestamp DESC LIMIT :limit")
    fun getTopVisited(limit: Int): Flow<List<HistoryEntity>>

    @Delete
    suspend fun delete(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history WHERE timestamp >= :fromTimestamp AND timestamp <= :toTimestamp")
    suspend fun deleteRange(fromTimestamp: Long, toTimestamp: Long)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}
