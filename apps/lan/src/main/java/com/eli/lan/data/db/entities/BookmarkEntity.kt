package com.eli.lan.data.db.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["url"]),
        Index(value = ["parentId"]),
        Index(value = ["isSpeedDial"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val parentId: Long? = null,
    val isFolder: Boolean = false,
    val isSpeedDial: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val orderIndex: Int = 0
)
