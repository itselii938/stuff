package com.eli.authenticator

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.yilai.stuff.core.StuffRadii
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.yilai.stuff.core.StuffGlassIconButton
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
        }
    }
    return bmp
}

@Composable
fun TotpQrExportDialog(
    title: String,
    otpAuthUri: String,
    onDismiss: () -> Unit
) {
    val bmp = remember(otpAuthUri) { generateQrBitmap(otpAuthUri, 512) }
    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = title,
        secondaryLabel = "Done",
        onSecondaryClick = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "TOTP QR Code",
                modifier = Modifier
                    .size(220.dp)
                    .clip(StuffRadii.mediumShape)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Scan this QR code in another authenticator to transfer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TotpQrScannerOverlay(
    onScanned: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val disposed = remember { AtomicBoolean(false) }
    val boundRefs = remember { arrayOfNulls<Any>(3) } // [provider, preview, analysis]

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            val provider = boundRefs[0] as? ProcessCameraProvider
            val preview = boundRefs[1] as? Preview
            val analysis = boundRefs[2] as? ImageAnalysis
            if (provider != null) {
                runCatching {
                    val useCases = listOfNotNull(preview, analysis).toTypedArray()
                    if (useCases.isNotEmpty()) {
                        provider.unbind(*useCases)
                    }
                }
            }
            executor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    if (disposed.get()) return@addListener
                    val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
                    if (disposed.get()) return@addListener
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val reader = MultiFormatReader()
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(Size(1280, 720))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    var handled = false
                    analysis.setAnalyzer(executor) { proxy ->
                        if (handled || disposed.get()) {
                            proxy.close()
                            return@setAnalyzer
                        }
                        try {
                            val yPlane = proxy.planes[0]
                            val buf = yPlane.buffer
                            val bytes = ByteArray(buf.remaining())
                            buf.get(bytes)
                            val source = PlanarYUVLuminanceSource(
                                bytes,
                                yPlane.rowStride,
                                proxy.height,
                                0,
                                0,
                                proxy.width,
                                proxy.height,
                                false
                            )
                            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
                            if (result.text.startsWith("otpauth://", ignoreCase = true)) {
                                handled = true
                                ContextCompat.getMainExecutor(ctx).execute {
                                    if (!disposed.get()) onScanned(result.text)
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            reader.reset()
                            proxy.close()
                        }
                    }
                    runCatching {
                        boundRefs[0] = provider
                        boundRefs[1] = preview
                        boundRefs[2] = analysis
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )
        StuffGlassIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = "Close scanner",
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 48.dp, end = 20.dp)
        )
    }
}
