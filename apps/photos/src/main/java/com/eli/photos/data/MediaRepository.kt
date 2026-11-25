package com.eli.photos.data

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaRepository(private val contentResolver: ContentResolver) {

    suspend fun saveEditedImage(item: MediaItem, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val resolver = contentResolver
        try {
            resolver.openOutputStream(item.uri, "wt")?.use { outputStream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
            }
        } catch (e: Exception) {
            throw e
        }
    }

    suspend fun getMediaItems(): List<MediaItem> = withContext(Dispatchers.IO) {
        val mediaItems = mutableListOf<MediaItem>()

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATE_TAKEN,
            MediaStore.Video.VideoColumns.DURATION,
            MediaStore.Files.FileColumns.IS_FAVORITE
        )

        // Query both images and videos using MEDIA_TYPE
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )

        val sortOrder = "COALESCE(${MediaStore.Files.FileColumns.DATE_TAKEN}, " +
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} * 1000, " +
            "${MediaStore.Files.FileColumns.DATE_ADDED} * 1000) DESC"

        val queryUri = MediaStore.Files.getContentUri("external")

        contentResolver.query(
            queryUri,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
            val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
            val dateModifiedColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val dateTakenColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_TAKEN)
            val durationColumn = cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
            val favoriteColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.IS_FAVORITE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val name = cursor.getString(nameColumn)
                val mime = cursor.getString(mimeColumn) ?: "unknown/unknown"
                val dateAddedSec = cursor.getLong(dateAddedColumn)
                val dateModifiedSec = if (dateModifiedColumn >= 0 && !cursor.isNull(dateModifiedColumn)) {
                    cursor.getLong(dateModifiedColumn)
                } else 0L
                val dateTakenRaw = if (dateTakenColumn >= 0 && !cursor.isNull(dateTakenColumn)) {
                    cursor.getLong(dateTakenColumn)
                } else 0L
                val durationMs = if (durationColumn >= 0 && !cursor.isNull(durationColumn)) {
                    cursor.getLong(durationColumn).coerceAtLeast(0L)
                } else 0L
                val effectiveDateTakenMs = when {
                    dateTakenRaw > 0L -> dateTakenRaw
                    dateModifiedSec > 0L -> dateModifiedSec * 1000L
                    else -> dateAddedSec * 1000L
                }
                val isFavorite = cursor.getInt(favoriteColumn) == 1

                val contentUri = ContentUris.withAppendedId(
                    if (mime.startsWith("image")) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    id
                )

                mediaItems.add(
                    MediaItem(
                        id = id,
                        uri = contentUri,
                        displayName = name ?: "Unknown",
                        mimeType = mime,
                        dateAdded = dateAddedSec,
                        dateTakenMillis = effectiveDateTakenMs,
                        durationMs = durationMs,
                        isFavorite = isFavorite
                    )
                )
            }
        }

        mediaItems.sortedWith(compareByDescending<MediaItem> { it.dateTakenMillis }.thenByDescending { it.id })
    }

    suspend fun toggleFavorite(item: MediaItem): PendingIntent? = withContext(Dispatchers.IO) {
        MediaStore.createFavoriteRequest(contentResolver, listOf(item.uri), !item.isFavorite)
    }

    suspend fun deleteMedia(item: MediaItem): PendingIntent? = withContext(Dispatchers.IO) {
        MediaStore.createDeleteRequest(contentResolver, listOf(item.uri))
    }

    fun getMetadata(item: MediaItem): Map<String, String> {
        val metadata = mutableMapOf<String, String>()
        try {
            contentResolver.openInputStream(item.uri)?.use { inputStream ->
                val exif = ExifInterface(inputStream)
                metadata["Date"] = exif.getAttribute(ExifInterface.TAG_DATETIME)?.takeIf { it.isNotBlank() } ?: "Unknown"
                metadata["Location"] = exif.latLong?.let {
                    String.format(java.util.Locale.UK, "%.5f, %.5f", it[0], it[1])
                } ?: "Unknown"
                val w = exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH)?.takeIf { it.isNotBlank() && it != "0" }
                val h = exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH)?.takeIf { it.isNotBlank() && it != "0" }
                metadata["Resolution"] = if (w != null && h != null) "$w × $h" else "Unknown"
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                val camera = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ")
                metadata["Camera"] = camera.ifBlank { "Unknown" }
            }
        } catch (e: Exception) {
            metadata["Error"] = e.message ?: "Failed to read metadata"
        }
        return metadata
    }
}
