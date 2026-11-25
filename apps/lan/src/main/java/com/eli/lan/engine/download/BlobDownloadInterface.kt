package com.eli.lan.engine.download

import android.content.Context
import android.os.Environment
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

                val rawName = suggestedName?.takeIf { it.isNotBlank() } ?: "download_${System.currentTimeMillis()}$extension"
                val finalName = if (!rawName.contains(".")) "$rawName$extension" else rawName

                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) {
                    downloadsDir.mkdirs()
                }
                val outputFile = File(downloadsDir, finalName)

                FileOutputStream(outputFile).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }

                downloadDao.insert(
                    DownloadEntity(
                        downloadId = -System.currentTimeMillis(),
                        fileName = finalName,
                        filePath = outputFile.absolutePath,
                        url = "blob:$finalName",
                        mimeType = mimeType,
                        fileSizeBytes = bytes.size.toLong(),
                        status = DownloadEntity.STATUS_COMPLETED
                    )
                )

                launch(Dispatchers.Main) {
                    Toast.makeText(context, "Saved: $finalName", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                launch(Dispatchers.Main) {
                    Toast.makeText(context, "Blob download failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
