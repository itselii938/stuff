package com.eli.lan.engine.download

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.entities.DownloadEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

class BlobDownloadInterface(private val context: Context) {

    private val downloadDao = LanDatabase.getDatabase(context).downloadDao()

    private fun sanitizeFileName(suggestedName: String?, extension: String): String {
        val base = suggestedName
            ?.replace('\\', '/')
            ?.substringAfterLast('/')
            ?.replace("..", "")
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?.trim('.', '_', ' ')
            ?.takeIf { it.isNotBlank() }
            ?: "download_${System.currentTimeMillis()}$extension"
        return if (!base.contains(".")) "$base$extension" else base
    }

    @JavascriptInterface
    fun getBase64FromBlobData(base64Data: String, mimeType: String, suggestedName: String?) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val base64Payload = if (base64Data.contains(",")) {
                    base64Data.substringAfter(",")
                } else {
                    base64Data
                }

                val bytes = Base64.decode(base64Payload, Base64.DEFAULT)

                val extension = when {
                    mimeType.contains("pdf", ignoreCase = true) -> ".pdf"
                    mimeType.contains("png", ignoreCase = true) -> ".png"
                    mimeType.contains("jpeg", ignoreCase = true) || mimeType.contains("jpg", ignoreCase = true) -> ".jpg"
                    mimeType.contains("webp", ignoreCase = true) -> ".webp"
                    mimeType.contains("zip", ignoreCase = true) -> ".zip"
                    mimeType.contains("json", ignoreCase = true) -> ".json"
                    mimeType.contains("text", ignoreCase = true) -> ".txt"
                    else -> ".bin"
                }

                val finalName = sanitizeFileName(suggestedName, extension)
                val safeMimeType = mimeType.ifBlank { "application/octet-stream" }

                val savedPath: String
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val contentValues = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                        put(MediaStore.Downloads.MIME_TYPE, safeMimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                        ?: throw IllegalStateException("Could not create MediaStore download entry")
                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            out.write(bytes)
                            out.flush()
                        } ?: throw IllegalStateException("Could not open output stream")
                        val finalizeValues = ContentValues().apply {
                            put(MediaStore.Downloads.IS_PENDING, 0)
                        }
                        resolver.update(uri, finalizeValues, null, null)
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                    savedPath = uri.toString()
                } else {
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (!downloadsDir.exists()) {
                        downloadsDir.mkdirs()
                    }
                    val outputFile = File(downloadsDir, finalName)
                    if (outputFile.canonicalFile.parentFile != downloadsDir.canonicalFile) {
                        throw SecurityException("Invalid download filename")
                    }
                    FileOutputStream(outputFile).use { fos ->
                        fos.write(bytes)
                        fos.flush()
                    }
                    savedPath = outputFile.absolutePath
                }

                downloadDao.insert(
                    DownloadEntity(
                        downloadId = -System.currentTimeMillis(),
                        fileName = finalName,
                        filePath = savedPath,
                        url = "blob:$finalName",
                        mimeType = safeMimeType,
                        fileSizeBytes = bytes.size.toLong(),
                        status = DownloadEntity.STATUS_COMPLETED
                    )
                )

                launch(Dispatchers.Main) {
                    Toast.makeText(context, "Saved: $finalName", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                launch(Dispatchers.Main) {
                    Toast.makeText(context, "Blob download failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
