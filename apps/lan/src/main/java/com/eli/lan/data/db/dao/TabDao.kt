package com.eli.lan.data.db.dao

import androidx.room.*
import com.eli.lan.data.db.entities.TabEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TabDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tab: TabEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tabs: List<TabEntity>)

    @Update
    suspend fun update(tab: TabEntity)

    @Delete
    suspend fun delete(tab: TabEntity)

    @Query("DELETE FROM tabs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM tabs ORDER BY orderIndex ASC")
    fun getAllTabs(): Flow<List<TabEntity>>

    @Query("SELECT * FROM tabs WHERE isIncognito = :isIncognito ORDER BY orderIndex ASC")
    fun getTabsByIncognito(isIncognito: Boolean): Flow<List<TabEntity>>

    @Query("SELECT * FROM tabs WHERE isIncognito = 0 ORDER BY orderIndex ASC")
    suspend fun getNormalTabsSync(): List<TabEntity>

    @Query("SELECT * FROM tabs WHERE id = :id LIMIT 1")
    suspend fun getTabById(id: String): TabEntity?

    @Query("DELETE FROM tabs WHERE isIncognito = 1")
    suspend fun clearIncognitoTabs()

    @Query("DELETE FROM tabs")
    suspend fun clearAll()
}
