package com.eli.che1.parking

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

data class PendingPhotoCapture(
    val file: File,
    val contentUri: Uri
)

object ParkingPhotoHelper {

    fun hasCameraHardware(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    fun photosDirectory(context: Context): File =
        File(context.applicationContext.filesDir, "che1/parking_photos").apply {
            if (!exists()) mkdirs()
        }

    fun createCaptureTarget(context: Context, timestampMs: Long = System.currentTimeMillis()): Result<PendingPhotoCapture> =
        runCatching {
            val dir = photosDirectory(context)
            val file = File(dir, "parking_$timestampMs.jpg")
            if (!file.exists()) {
                file.createNewFile()
            }
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)
            PendingPhotoCapture(file = file, contentUri = uri)
        }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        }
    }
}
