package com.yilai.ai.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CompletableDeferred

/**
 * Carries the single frame from [ScreenCaptureService] back to the turn that asked for it.
 * The service runs outside the ViewModel's lifetime, so the hand-off is a plain slot.
 */
object ScreenCaptureBridge {
    @Volatile
    var request: CompletableDeferred<CapturedImage?>? = null

    fun deliver(image: CapturedImage?) {
        val pending = request
        request = null
        pending?.complete(image)
    }
}

/**
 * Grabs exactly one frame of the screen. API 34 requires a foreground service of type
 * `mediaProjection` for the duration, and the user must approve a consent dialog for each
 * session — both are platform rules, not choices.
 */
class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var delivered = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            finish()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgsType)

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = intent?.parcelableIntent(EXTRA_DATA)
        if (data == null || resultCode == 0) {
            fail("no consent result")
            return START_NOT_STICKY
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = runCatching { manager?.getMediaProjection(resultCode, data) }.getOrNull()
        if (mediaProjection == null) {
            fail("could not start the projection")
            return START_NOT_STICKY
        }
        projection = mediaProjection

        val worker = HandlerThread("screen-capture").also { it.start() }
        thread = worker
        val workerHandler = Handler(worker.looper)
        handler = workerHandler

        // API 34+ throws unless a callback is registered before the virtual display exists.
        mediaProjection.registerCallback(projectionCallback, workerHandler)

        val metrics = displayMetrics()
        val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(metrics.widthPixels, metrics.heightPixels))
        val width = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
        val height = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)

        val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ r -> onFrame(r) }, workerHandler)

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "screen-capture",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            workerHandler,
        )

        // A device that never produces a frame (locked screen, DRM surface) must not hang the turn.
        workerHandler.postDelayed({ fail("no frame arrived") }, FRAME_TIMEOUT_MS)
        return START_NOT_STICKY
    }

    private fun onFrame(source: ImageReader) {
        if (delivered) return
        val image = runCatching { source.acquireLatestImage() }.getOrNull()
        if (image == null) {
            fail("no frame arrived")
            return
        }
        val bitmap = runCatching { image.toBitmap() }.getOrNull()
        image.close()
        val captured = bitmap?.let { ImageTransport.fromBitmap(it, "screen") }
        if (captured == null) {
            fail("the frame could not be encoded")
            return
        }
        delivered = true
        ScreenCaptureBridge.deliver(captured)
        finish()
    }

    private fun android.media.Image.toBitmap(): Bitmap {
        val plane = planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val padded = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888,
        )
        padded.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) padded
        else Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
    }

    private fun fail(reason: String) {
        Log.w("ScreenCapture", "no frame: $reason")
        if (!delivered) {
            delivered = true
            ScreenCaptureBridge.deliver(null)
        }
        finish()
    }

    private fun finish() {
        releaseResources()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { reader?.close() }
        reader = null
        runCatching { projection?.unregisterCallback(projectionCallback) }
        runCatching { projection?.stop() }
        projection = null
        thread?.quitSafely()
        thread = null
        handler = null
    }

    override fun onDestroy() {
        if (!delivered) {
            delivered = true
            ScreenCaptureBridge.deliver(null)
        }
        releaseResources()
        super.onDestroy()
    }

    private fun displayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        val wm = getSystemService(WindowManager::class.java)
        if (wm != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                val bounds = wm.currentWindowMetrics.bounds
                metrics.widthPixels = bounds.width()
                metrics.heightPixels = bounds.height()
                metrics.densityDpi = resources.displayMetrics.densityDpi
            } else {
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealMetrics(metrics)
            }
        }
        return metrics
    }

    private fun buildNotification(): android.app.Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 &&
            manager?.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Screen capture", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return android.app.Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Capturing the screen")
            .setContentText("One frame, for your AI answer.")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()
    }

    private fun Intent.parcelableIntent(key: String): Intent? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, Intent::class.java)
        else {
            @Suppress("DEPRECATION")
            getParcelableExtra(key)
        }

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
        private const val CHANNEL_ID = "screen_capture"
        private const val NOTIFICATION_ID = 4211
        private const val MAX_EDGE = 1080
        private const val FRAME_TIMEOUT_MS = 8_000L
    }
}
