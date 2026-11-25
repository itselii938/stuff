package com.eli.lan.data.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "site_settings")
data class SiteSettingsEntity(
    @PrimaryKey val origin: String, // e.g. "github.com" or "https://example.com"
    val adBlockEnabled: Boolean = true,
    val desktopMode: Boolean = false,
    val forceDarkMode: Boolean? = null, // null = inherit global setting
    val javascriptEnabled: Boolean = true,
    val geolocationPermission: Int = PERMISSION_ASK, // 0 = ask, 1 = allow, 2 = block
    val cameraPermission: Int = PERMISSION_ASK,
    val micPermission: Int = PERMISSION_ASK
) {
    companion object {
        const val PERMISSION_ASK = 0
        const val PERMISSION_ALLOW = 1
        const val PERMISSION_BLOCK = 2
    }
}
