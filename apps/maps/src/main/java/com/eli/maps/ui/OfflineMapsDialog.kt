package com.eli.maps.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.views.MapView

@Composable
internal fun OfflineMapsDialog(
    mapView: MapView?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bbox = mapView?.boundingBox
    val cm = remember(mapView) { mapView?.let { runCatching { CacheManager(it) }.getOrNull() } }
    val chosenZoomMax = remember(bbox, cm) {
        if (bbox == null || cm == null) 14
        else {
            var zMax = 15
            while (zMax > 11 && cm.possibleTilesInArea(bbox, 11, zMax) > 1200) {
                zMax--
            }
            zMax
        }
    }
    val tileEstimate = remember(bbox, cm, chosenZoomMax) {
        if (bbox == null || cm == null) 0 else cm.possibleTilesInArea(bbox, 11, chosenZoomMax)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offline maps") },
        text = {
            Text(
                "Download tiles for the visible area? Zoom 11 to $chosenZoomMax, about $tileEstimate tiles."
            )
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                if (mapView == null || bbox == null || cm == null) return@Button
                val mainHandler = Handler(Looper.getMainLooper())
                fun showToast(msg: String) {
                    mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                }
                runCatching {
                    cm.downloadAreaAsync(context, bbox, 11, chosenZoomMax, object : CacheManager.CacheManagerCallback {
                        override fun onTaskComplete() {
                            showToast("Downloaded $tileEstimate tiles.")
                        }
                        override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) {}
                        override fun downloadStarted() {
                            showToast("Downloading $tileEstimate tiles.")
                        }
                        override fun setPossibleTilesInArea(total: Int) {}
                        override fun onTaskFailed(errors: Int) {
                            showToast("Download finished with $errors errors.")
                        }
                    })
                }.onFailure {
                    showToast("Download failed.")
                }
            }) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}