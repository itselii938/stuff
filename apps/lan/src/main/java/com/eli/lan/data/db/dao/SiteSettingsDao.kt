package com.eli.lan.data.db.dao

import androidx.room.*
import com.eli.lan.data.db.entities.SiteSettingsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SiteSettingsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: SiteSettingsEntity)

    @Query("SELECT * FROM site_settings WHERE origin = :origin LIMIT 1")
    fun getSettingsForOrigin(origin: String): Flow<SiteSettingsEntity?>

    @Query("SELECT * FROM site_settings WHERE origin = :origin LIMIT 1")
    suspend fun getSettingsForOriginSync(origin: String): SiteSettingsEntity?

    @Query("SELECT * FROM site_settings")
    fun getAllSiteSettings(): Flow<List<SiteSettingsEntity>>

    @Query("DELETE FROM site_settings WHERE origin = :origin")
    suspend fun delete(origin: String)

    @Query("DELETE FROM site_settings")
    suspend fun clearAll()
}
