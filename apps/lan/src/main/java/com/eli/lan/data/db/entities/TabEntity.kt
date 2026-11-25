package com.eli.lan.data.db.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "tabs",
    indices = [
        Index(value = ["isIncognito"]),
        Index(value = ["orderIndex"])
    ]
)
data class TabEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val title: String = "New Tab",
    val isIncognito: Boolean = false,
    val orderIndex: Int = 0,
    val lastAccessed: Long = System.currentTimeMillis(),
    val isSelected: Boolean = false
)
