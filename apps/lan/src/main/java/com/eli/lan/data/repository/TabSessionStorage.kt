package com.eli.lan.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Parcel
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class TabSessionStorage(private val context: Context) {

    private val statesDir = File(context.filesDir, "tab_states").apply { if (!exists()) mkdirs() }
    private val thumbsDir = File(context.cacheDir, "tab_thumbs").apply { if (!exists()) mkdirs() }

    suspend fun saveTabState(tabId: String, webView: WebView): Boolean {
        return try {
            val bundle = Bundle()
            val saved = withContext(Dispatchers.Main) {
                webView.saveState(bundle) != null
            }
            if (saved) {
                saveTabStateBundle(tabId, bundle)
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun saveTabStateBundle(tabId: String, bundle: Bundle): Boolean = withContext(Dispatchers.IO) {
        try {
            val parcel = Parcel.obtain()
            val bytes = try {
                bundle.writeToParcel(parcel, 0)
                parcel.marshall()
            } finally {
                parcel.recycle()
            }

            val file = File(statesDir, "$tabId.state")
            file.writeBytes(bytes)
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun restoreTabState(tabId: String, webView: WebView): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(statesDir, "$tabId.state")
            if (!file.exists()) return@withContext false

            val bytes = file.readBytes()
            val parcel = Parcel.obtain()
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)

            val bundle = Bundle.CREATOR.createFromParcel(parcel)
            parcel.recycle()

            withContext(Dispatchers.Main) {
                webView.restoreState(bundle) != null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun deleteTabState(tabId: String) = withContext(Dispatchers.IO) {
        try {
            File(statesDir, "$tabId.state").delete()
            File(thumbsDir, "$tabId.webp").delete()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun saveThumbnail(tabId: String, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        try {
            val file = File(thumbsDir, "$tabId.webp")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 75, out)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun getThumbnail(tabId: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val file = File(thumbsDir, "$tabId.webp")
            if (file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun getThumbnailFile(tabId: String): File {
        return File(thumbsDir, "$tabId.webp")
    }

    suspend fun clearAllStates() = withContext(Dispatchers.IO) {
        statesDir.listFiles()?.forEach { it.delete() }
        thumbsDir.listFiles()?.forEach { it.delete() }
    }
}
