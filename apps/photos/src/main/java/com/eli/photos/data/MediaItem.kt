package com.eli.photos.data

import android.net.Uri

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val dateAdded: Long,
    val dateTakenMillis: Long = dateAdded * 1000L,
    val durationMs: Long = 0L,
    val isFavorite: Boolean = false,
    val bucketName: String = "",
    val dateExpiresMillis: Long = 0L
)
