package com.eli.photos.data

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class MediaRepository(private val contentResolver: ContentResolver) {

    suspend fun saveEditedImage(item: MediaItem, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val resolver = contentResolver
        val baseName = item.displayName.substringBeforeLast('.').ifBlank { "Photo" }
        val newName = "${baseName}_edited_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, newName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Stuff")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val insertedUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create copy in gallery")
        try {
            val out = resolver.openOutputStream(insertedUri)
                ?: throw IOException("Unable to open output stream for copy")
            out.use { outputStream ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)) {
                    throw IOException("Failed to encode edited image")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val complete = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, complete, null, null)
            }
        } catch (e: Exception) {
            runCatching { resolver.delete(insertedUri, null, null) }
            throw e
        }
    }

    suspend fun getMediaItems(
        includeImages: Boolean = true,
        includeVideos: Boolean = true
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        if (!includeImages && !includeVideos) return@withContext emptyList()
        val mediaItems = mutableListOf<MediaItem>()

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATE_TAKEN,
            MediaStore.Video.VideoColumns.DURATION,
            MediaStore.Files.FileColumns.IS_FAVORITE,
            MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_EXPIRES
        )

        val selectionParts = mutableListOf<String>()
        val argsList = mutableListOf<String>()
        if (includeImages) {
            selectionParts.add("${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?")
            argsList.add(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString())
        }
        if (includeVideos) {
            selectionParts.add("${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?")
            argsList.add(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
        }
        val selection = selectionParts.joinToString(" OR ")
        val selectionArgs = argsList.toTypedArray()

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
            val mediaTypeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
            val dateModifiedColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val dateTakenColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_TAKEN)
            val durationColumn = cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
            val favoriteColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.IS_FAVORITE)
            val bucketColumn = cursor.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
            val expiresColumn = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)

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
                val mediaType = cursor.getInt(mediaTypeColumn)
                val bucketName = if (bucketColumn >= 0 && !cursor.isNull(bucketColumn)) cursor.getString(bucketColumn) else ""
                val dateExpires = if (expiresColumn >= 0 && !cursor.isNull(expiresColumn)) cursor.getLong(expiresColumn) else 0L

                // Build the URI from the record's real media type, not the mime prefix. A file whose
                // mime does not start with "image" but is a MEDIA_TYPE_IMAGE record used to get a
                // Video URI here, which made createDeleteRequest throw and crash the delete.
                val contentUri = ContentUris.withAppendedId(
                    when (mediaType) {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        else -> MediaStore.Files.getContentUri("external")
                    },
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
                        isFavorite = isFavorite,
                        bucketName = bucketName.orEmpty(),
                        dateExpiresMillis = dateExpires
                    )
                )
            }
        }

        mediaItems.sortedWith(compareByDescending<MediaItem> { it.dateTakenMillis }.thenByDescending { it.id })
    }

    suspend fun toggleFavorite(item: MediaItem): PendingIntent? = withContext(Dispatchers.IO) {
        runCatching {
            MediaStore.createFavoriteRequest(contentResolver, listOf(item.uri), !item.isFavorite)
        }.getOrNull()
    }

    // Delete now means "bin for 30 days". createTrashRequest(isTrashed = true) drops the item into
    // the platform trash, which the system purges after its 30 day retention. Recoverable instead of
    // final. Wrapped so a device that refuses the request returns null instead of throwing out of the
    // coroutine and crashing the app.
    suspend fun trashMedia(item: MediaItem): PendingIntent? = withContext(Dispatchers.IO) {
        runCatching { MediaStore.createTrashRequest(contentResolver, listOf(item.uri), true) }.getOrNull()
    }

    suspend fun permanentlyDelete(item: MediaItem): PendingIntent? = withContext(Dispatchers.IO) {
        runCatching { MediaStore.createDeleteRequest(contentResolver, listOf(item.uri)) }.getOrNull()
    }

    // Restore is the inverse trash request (isTrashed = false); it un-deletes once consent is granted.
    suspend fun restoreMedia(item: MediaItem): PendingIntent? = withContext(Dispatchers.IO) {
        runCatching { MediaStore.createTrashRequest(contentResolver, listOf(item.uri), false) }.getOrNull()
    }

    suspend fun getTrashedItems(): List<MediaItem> = withContext(Dispatchers.IO) {
        val mediaItems = mutableListOf<MediaItem>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATE_TAKEN,
            MediaStore.Video.VideoColumns.DURATION,
            MediaStore.Files.FileColumns.IS_FAVORITE,
            MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_EXPIRES
        )
        val args = android.os.Bundle().apply {
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                "(${MediaStore.Files.FileColumns.MEDIA_TYPE} = ? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?) " +
                    "AND ${MediaStore.MediaColumns.IS_TRASHED} = 1"
            )
            putStringArray(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
                )
            )
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "COALESCE(${MediaStore.Files.FileColumns.DATE_TAKEN}, " +
                    "${MediaStore.Files.FileColumns.DATE_MODIFIED} * 1000, " +
                    "${MediaStore.Files.FileColumns.DATE_ADDED} * 1000) DESC"
            )
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        contentResolver.query(MediaStore.Files.getContentUri("external"), projection, args, null)
            ?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val mediaTypeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                val dateModifiedColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val dateTakenColumn = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_TAKEN)
                val favoriteColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.IS_FAVORITE)
                val bucketColumn = cursor.getColumnIndex(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
                val expiresColumn = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val mediaType = cursor.getInt(mediaTypeColumn)
                    val contentUri = ContentUris.withAppendedId(
                        when (mediaType) {
                            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            else -> MediaStore.Files.getContentUri("external")
                        },
                        id
                    )
                    val dateAddedSec = cursor.getLong(dateAddedColumn)
                    val dateModifiedSec = if (dateModifiedColumn >= 0 && !cursor.isNull(dateModifiedColumn)) cursor.getLong(dateModifiedColumn) else 0L
                    val dateTakenRaw = if (dateTakenColumn >= 0 && !cursor.isNull(dateTakenColumn)) cursor.getLong(dateTakenColumn) else 0L
                    mediaItems.add(
                        MediaItem(
                            id = id,
                            uri = contentUri,
                            displayName = cursor.getString(nameColumn) ?: "Unknown",
                            mimeType = cursor.getString(mimeColumn) ?: "unknown/unknown",
                            dateAdded = dateAddedSec,
                            dateTakenMillis = when {
                                dateTakenRaw > 0L -> dateTakenRaw
                                dateModifiedSec > 0L -> dateModifiedSec * 1000L
                                else -> dateAddedSec * 1000L
                            },
                            isFavorite = cursor.getInt(favoriteColumn) == 1,
                            bucketName = if (bucketColumn >= 0 && !cursor.isNull(bucketColumn)) cursor.getString(bucketColumn).orEmpty() else "",
                            dateExpiresMillis = if (expiresColumn >= 0 && !cursor.isNull(expiresColumn)) cursor.getLong(expiresColumn) else 0L
                        )
                    )
                }
            }
        mediaItems.sortedWith(compareByDescending<MediaItem> { it.dateTakenMillis }.thenByDescending { it.id })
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
