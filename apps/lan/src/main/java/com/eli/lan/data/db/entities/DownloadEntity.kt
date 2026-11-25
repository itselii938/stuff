package com.eli.lan.data.db.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["downloadId"]),
        Index(value = ["timestamp"])
    ]
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val downloadId: Long = -1L,
    val fileName: String,
    val filePath: String,
    val url: String,
    val mimeType: String? = null,
    val fileSizeBytes: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val status: Int = STATUS_COMPLETED // 0 = downloading/pending, 1 = completed, 2 = failed, 3 = cancelled
) {
    companion object {
        const val STATUS_PENDING = 0
        const val STATUS_COMPLETED = 1
        const val STATUS_FAILED = 2
        const val STATUS_CANCELLED = 3
    }
}
