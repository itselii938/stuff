package com.eli.lan

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SavedArchive(
    val file: File,
    val title: String,
    val timestamp: Long,
    val sizeBytes: Long
)

class WebArchiveManager(private val context: Context) {

    private val archiveDir = File(context.filesDir, "saved_archives").apply {
        if (!exists()) mkdirs()
    }

    /**
     * Saves the current WebView page as an offline MHTML archive.
     */
    fun savePageArchive(
        webView: WebView,
        title: String,
        onComplete: (File?) -> Unit
    ) {
        val sanitizedTitle = title.replace(Regex("[^a-zA-Z0-9_\\-\\.]"), "_").take(40)
        val fileName = "${sanitizedTitle}_${System.currentTimeMillis()}.mhtml"
        val file = File(archiveDir, fileName)

        webView.saveWebArchive(file.absolutePath, false) { path ->
            if (path != null) {
                onComplete(file)
            } else {
                onComplete(null)
            }
        }
    }

    suspend fun getSavedArchives(): List<SavedArchive> = withContext(Dispatchers.IO) {
        archiveDir.listFiles()
            ?.filter { it.extension.lowercase() == "mhtml" }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                val nameWithoutExt = f.nameWithoutExtension
                val displayTitle = nameWithoutExt.substringBeforeLast("_")
                SavedArchive(
                    file = f,
                    title = displayTitle.ifBlank { "Saved Page" },
                    timestamp = f.lastModified(),
                    sizeBytes = f.length()
                )
            } ?: emptyList()
    }

    suspend fun deleteArchive(file: File): Boolean = withContext(Dispatchers.IO) {
        try {
            file.delete()
        } catch (e: Exception) {
            false
        }
    }

    fun isArchiveUri(url: String?): Boolean {
        if (url.isNullOrBlank() || !url.startsWith("file://")) return false
        return runCatching {
            val path = Uri.parse(url).path ?: return false
            val targetCanonical = File(path).canonicalFile
            val dirCanonical = archiveDir.canonicalFile
            targetCanonical.path.startsWith(dirCanonical.path + File.separator) &&
                targetCanonical.extension.equals("mhtml", ignoreCase = true) &&
                targetCanonical.exists()
        }.getOrDefault(false)
    }
}
