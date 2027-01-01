package com.eli.maps.ui

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.eli.maps.domain.MapsLogic
import com.yilai.stuff.core.StuffPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.views.MapView
import java.io.File

internal data class OfflineDownloadState(
    val isDownloading: Boolean = false,
    val progress: Int = 0,
    val total: Int = 0
)

internal class OfflineDownloadController {
    private var activeTask: CacheManager.CacheManagerTask? = null
    private var activeManager: CacheManager? = null

    fun cancel() {
        runCatching { activeTask?.cancel(true) }
        runCatching { activeManager?.cancelAllJobs() }
        activeTask = null
        activeManager = null
    }

    fun start(
        appContext: android.content.Context,
        manager: CacheManager,
        mapView: MapView,
        bbox: org.osmdroid.util.BoundingBox,
        zoomMin: Int,
        zoomMax: Int,
        estimatedTiles: Int,
        onStateChange: (OfflineDownloadState) -> Unit
    ): Boolean {
        if (activeTask != null) return false
        val tileSource = mapView.tileProvider?.tileSource as? OnlineTileSourceBase
        if (tileSource?.tileSourcePolicy?.acceptsBulkDownload() != true) {
            return false
        }
        val mainHandler = Handler(Looper.getMainLooper())
        fun showToast(msg: String) {
            mainHandler.post { Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show() }
        }
        activeManager = manager
        onStateChange(OfflineDownloadState(isDownloading = true, progress = 0, total = estimatedTiles))
        val started = runCatching {
            activeTask = manager.downloadAreaAsyncNoUI(
                appContext,
                bbox,
                zoomMin,
                zoomMax,
                object : CacheManager.CacheManagerCallback {
                    private var totalTiles = estimatedTiles

                    override fun downloadStarted() {
                        mainHandler.post {
                            onStateChange(
                                OfflineDownloadState(isDownloading = true, progress = 0, total = totalTiles)
                            )
                        }
                        showToast("Downloading $totalTiles tiles.")
                    }

                    override fun setPossibleTilesInArea(total: Int) {
                        totalTiles = total
                        mainHandler.post {
                            onStateChange(
                                OfflineDownloadState(isDownloading = true, progress = 0, total = total)
                            )
                        }
                    }

                    override fun updateProgress(
                        progress: Int,
                        currentZoomLevel: Int,
                        zoomMin: Int,
                        zoomMax: Int
                    ) {
                        mainHandler.post {
                            onStateChange(
                                OfflineDownloadState(isDownloading = true, progress = progress, total = totalTiles)
                            )
                        }
                    }

                    override fun onTaskComplete() {
                        mainHandler.post {
                            activeTask = null
                            activeManager = null
                            onStateChange(OfflineDownloadState())
                        }
                        showToast("Downloaded $totalTiles tiles.")
                    }

                    override fun onTaskFailed(errors: Int) {
                        mainHandler.post {
                            activeTask = null
                            activeManager = null
                            onStateChange(OfflineDownloadState())
                        }
                        showToast("Download finished with $errors errors.")
                    }
                }
            )
        }
        if (started.isFailure) {
            activeTask = null
            activeManager = null
            onStateChange(OfflineDownloadState())
            showToast("Download failed.")
            return false
        }
        return true
    }
}

@Composable
internal fun OfflineMapsDialog(
    mapView: MapView?,
    controller: OfflineDownloadController,
    downloadState: OfflineDownloadState,
    onDownloadStateChange: (OfflineDownloadState) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val tileSource = mapView?.tileProvider?.tileSource as? OnlineTileSourceBase
    val allowsBulkDownload = remember(tileSource) {
        tileSource?.tileSourcePolicy?.acceptsBulkDownload() == true
    }

    var cachedBytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(allowsBulkDownload) {
        if (!allowsBulkDownload) {
            cachedBytes = withContext(Dispatchers.IO) {
                val cacheDir = runCatching { Configuration.getInstance().osmdroidTileCache }.getOrNull()
                    ?: File(context.filesDir, "osmdroid/tiles")
                directorySizeBytes(cacheDir)
            }
        }
    }

    if (downloadState.isDownloading) {
        val progressText = if (downloadState.total > 0) {
            "Downloading tiles (${downloadState.progress} of ${downloadState.total})."
        } else {
            "Downloading tiles."
        }
        StuffPopup(
            onDismissRequest = onDismiss,
            title = "Offline maps",
            message = progressText,
            primaryLabel = "Cancel download",
            onPrimaryClick = {
                controller.cancel()
                onDownloadStateChange(OfflineDownloadState())
                onDismiss()
            },
            secondaryLabel = "Close",
            onSecondaryClick = onDismiss,
        )
        return
    }

    if (!allowsBulkDownload) {
        StuffPopup(
            onDismissRequest = onDismiss,
            title = "Offline maps",
            message = MapsLogic.offlineMapsMessage(
                allowsBulkDownload = false,
                zoomMin = 11,
                zoomMax = 14,
                tileEstimate = 0,
                cachedBytes = cachedBytes
            ),
            primaryLabel = "OK",
            onPrimaryClick = onDismiss,
        )
        return
    }

    val bbox = mapView?.boundingBox
    val cm = remember(mapView) { mapView?.let { runCatching { CacheManager(it) }.getOrNull() } }
    var chosenZoomMax by remember(bbox, cm) { mutableStateOf(14) }
    var tileEstimate by remember(bbox, cm) { mutableStateOf(0) }
    LaunchedEffect(bbox, cm) {
        if (bbox == null || cm == null) return@LaunchedEffect
        val (zoomMax, count) = withContext(Dispatchers.IO) {
            val zMax = MapsLogic.chooseOfflineZoomMax(
                zoomMin = 11,
                maxPreferred = 15,
                maxTiles = 1200,
                countForZoom = { z -> cm.possibleTilesInArea(bbox, 11, z) }
            )
            zMax to cm.possibleTilesInArea(bbox, 11, zMax)
        }
        chosenZoomMax = zoomMax
        tileEstimate = count
    }

    StuffPopup(
        onDismissRequest = onDismiss,
        title = "Offline maps",
        message = MapsLogic.offlineMapsMessage(
            allowsBulkDownload = true,
            zoomMin = 11,
            zoomMax = chosenZoomMax,
            tileEstimate = tileEstimate,
            cachedBytes = null
        ),
        primaryLabel = "Download",
        onPrimaryClick = {
            if (mapView != null && bbox != null && cm != null) {
                controller.start(
                    appContext = appContext,
                    manager = cm,
                    mapView = mapView,
                    bbox = bbox,
                    zoomMin = 11,
                    zoomMax = chosenZoomMax,
                    estimatedTiles = tileEstimate,
                    onStateChange = onDownloadStateChange
                )
            }
            onDismiss()
        },
        secondaryLabel = "Cancel",
        onSecondaryClick = onDismiss,
    )
}

private fun directorySizeBytes(dir: File): Long {
    if (!dir.exists()) return 0L
    if (dir.isFile) return dir.length()
    val children = dir.listFiles() ?: return 0L
    var total = 0L
    for (child in children) {
        total += if (child.isDirectory) directorySizeBytes(child) else child.length()
    }
    return total
}