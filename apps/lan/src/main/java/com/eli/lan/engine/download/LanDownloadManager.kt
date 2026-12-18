package com.eli.lan.engine.download

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.widget.Toast
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.entities.DownloadEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class LanDownloadManager(private val context: Context) {

    private val downloadDao = LanDatabase.getDatabase(context).downloadDao()
    private val systemDownloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun startDownload(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            // Blob and data URLs are routed through BlobDownloadInterface
            return
        }

        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val uri = Uri.parse(url)

            val request = DownloadManager.Request(uri).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                val cookie = CookieManager.getInstance().getCookie(url)
                if (cookie != null) {
                    addRequestHeader("Cookie", cookie)
                }
                setTitle(fileName)
                setDescription("Downloading with Lan...")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
            }

            val downloadId = systemDownloadManager.enqueue(request)
            val targetFile = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                fileName
            )

            CoroutineScope(Dispatchers.IO).launch {
                downloadDao.insert(
                    DownloadEntity(
                        downloadId = downloadId,
                        fileName = fileName,
                        filePath = targetFile.absolutePath,
                        url = url,
                        mimeType = mimeType,
                        status = DownloadEntity.STATUS_PENDING
                    )
                )
                val capsuleId = "lan_dl_$downloadId"
                com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
                    context,
                    com.yilai.stuff.core.StuffLiveCapsule(
                        id = capsuleId,
                        appId = "lan",
                        priority = 65,
                        title = fileName,
                        subtitle = "Downloading",
                        badgeText = "0%",
                        iconKey = "transfer",
                        accentArgb = 0xFF38BDF8,
                        progress = 0f,
                        isRunning = true
                    )
                )
                var active = true
                while (active) {
                    kotlinx.coroutines.delay(900L)
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor = runCatching { systemDownloadManager.query(query) }.getOrNull()
                    var done = true
                    cursor?.use { c ->
                        if (c.moveToFirst()) {
                            val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val dlIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            val status = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_FAILED
                            val dl = if (dlIdx >= 0) c.getLong(dlIdx) else 0L
                            val total = if (totalIdx >= 0) c.getLong(totalIdx) else -1L
                            if (status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_PAUSED) {
                                done = false
                                val pct = if (total > 0L) (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
                                    context,
                                    com.yilai.stuff.core.StuffLiveCapsule(
                                        id = capsuleId,
                                        appId = "lan",
                                        priority = 65,
                                        title = fileName,
                                        subtitle = if (status == DownloadManager.STATUS_PAUSED) "Paused" else "Downloading",
                                        badgeText = "${(pct * 100).toInt()}%",
                                        iconKey = "transfer",
                                        accentArgb = 0xFF38BDF8,
                                        progress = pct,
                                        isRunning = status != DownloadManager.STATUS_PAUSED
                                    )
                                )
                            }
                        }
                    }
                    if (done) {
                        active = false
                        com.yilai.stuff.core.StuffLiveCapsuleStore.remove(context, capsuleId)
                    }
                }
            }

            Toast.makeText(context, "Download started: $fileName", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to start download: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
