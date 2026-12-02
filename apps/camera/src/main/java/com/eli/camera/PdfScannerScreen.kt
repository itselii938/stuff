package com.eli.camera

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffShareSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService

@Composable
fun PdfScannerScreen(
    cameraExecutor: ExecutorService,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val scannedPages = remember { mutableStateListOf<Bitmap>() }
    var enhanceDoc by remember { mutableStateOf(true) }
    var isCapturing by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    StuffGlassHost(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        overlay = {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StuffGlassIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to camera",
                    onClick = onClose,
                    tint = Color.White,
                    variant = StuffGlassVariant.CLEAR
                )
                StuffLiquidGlassSurface(
                    shape = RoundedCornerShape(999.dp),
                    variant = StuffGlassVariant.CLEAR
                ) {
                    Text(
                        text = "Scan PDF (${scannedPages.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                StuffGlassIconButton(
                    icon = Icons.Default.AutoFixHigh,
                    contentDescription = "Document enhancement",
                    onClick = { enhanceDoc = !enhanceDoc },
                    tint = if (enhanceDoc) MaterialTheme.colorScheme.primary else Color.White,
                    variant = StuffGlassVariant.CLEAR
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (scannedPages.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(scannedPages) { idx, bmp ->
                            Box(
                                modifier = Modifier
                                    .size(width = 56.dp, height = 74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .clickable { scannedPages.removeAt(idx) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove page", tint = Color.White, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Spacer(Modifier.width(56.dp))

                    // Capture Page Shutter
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(if (isCapturing) Color.Gray else Color.White)
                            .clickable(enabled = !isCapturing && !isSavingPdf) {
                                val cap = imageCapture ?: return@clickable
                                isCapturing = true
                                val tmp = File(context.cacheDir, "scan_page_${System.currentTimeMillis()}.jpg")
                                val opts = ImageCapture.OutputFileOptions.Builder(tmp).build()
                                cap.takePicture(
                                    opts,
                                    cameraExecutor,
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                            val bmp = loadAndProcessDocPage(tmp, enhanceDoc)
                                            runCatching { tmp.delete() }
                                            ContextCompat.getMainExecutor(context).execute {
                                                if (bmp != null) scannedPages.add(bmp)
                                                isCapturing = false
                                            }
                                        }
                                        override fun onError(exception: ImageCaptureException) {
                                            runCatching { tmp.delete() }
                                            ContextCompat.getMainExecutor(context).execute {
                                                isCapturing = false
                                                Toast.makeText(context, "Capture failed", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }
                    )

                    // Export PDF Button
                    if (isSavingPdf) {
                        CircularProgressIndicator(modifier = Modifier.size(48.dp), color = Color.White, strokeWidth = 3.dp)
                    } else {
                        StuffGlassIconButton(
                            icon = if (scannedPages.isEmpty()) Icons.Default.PictureAsPdf else Icons.Default.Done,
                            contentDescription = "Save PDF",
                            onClick = {
                                if (scannedPages.isEmpty()) {
                                    Toast.makeText(context, "Capture at least 1 page first", Toast.LENGTH_SHORT).show()
                                    return@StuffGlassIconButton
                                }
                                isSavingPdf = true
                                val pagesCopy = scannedPages.toList()
                                scope.launch {
                                    val savedUri = withContext(Dispatchers.IO) {
                                        exportPagesToPdf(context, pagesCopy)
                                    }
                                    isSavingPdf = false
                                    if (savedUri != null) {
                                        Toast.makeText(context, "Saved PDF to Documents/Stuff", Toast.LENGTH_LONG).show()
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/pdf"
                                            putExtra(Intent.EXTRA_STREAM, savedUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        StuffShareSheet.shareIntent(context, share, "Share Scanned PDF")
                                        onClose()
                                    } else {
                                        Toast.makeText(context, "Unable to save PDF", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            size = 56.dp,
                            iconSize = 26.dp,
                            tint = if (scannedPages.isNotEmpty()) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.5f),
                            variant = StuffGlassVariant.REGULAR
                        )
                    }
                }
            }
        }
    ) { glassSource ->
        Box(modifier = glassSource.fillMaxSize()) {
            val previewView = remember { PreviewView(context) }
            DisposableEffect(lifecycleOwner) {
                val future = ProcessCameraProvider.getInstance(context)
                val mainExec = ContextCompat.getMainExecutor(context)
                var provider: ProcessCameraProvider? = null
                future.addListener({
                    runCatching {
                        provider = future.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .build()
                        imageCapture = capture
                        provider?.unbindAll()
                        provider?.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            capture
                        )
                    }
                }, mainExec)
                onDispose { runCatching { provider?.unbindAll() } }
            }

            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            // Document guide frame (A4 aspect)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width * 0.84f
                val h = (w * 1.414f).coerceAtMost(size.height * 0.64f)
                val left = (size.width - w) / 2f
                val top = (size.height - h) / 2f - 28f
                drawRect(
                    color = Color.White.copy(alpha = 0.78f),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    style = Stroke(width = 3.dp.toPx())
                )
            }
        }
    }
}

private fun loadAndProcessDocPage(file: File, enhance: Boolean): Bitmap? {
    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
    val src = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    if (!enhance) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    // High-contrast crisp document look
    val cm = ColorMatrix(
        floatArrayOf(
            1.35f, 0f, 0f, 0f, -25f,
            0f, 1.35f, 0f, 0f, -25f,
            0f, 0f, 1.35f, 0f, -25f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(cm)
    }
    canvas.drawBitmap(src, 0f, 0f, paint)
    return out
}

private fun exportPagesToPdf(context: Context, pages: List<Bitmap>): Uri? {
    val pdf = PdfDocument()
    return try {
        val pageW = 1240 // A4 @ 150 DPI
        val pageH = 1754
        pages.forEachIndexed { idx, bmp ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(android.graphics.Color.WHITE)
            val scale = minOf(pageW.toFloat() / bmp.width, pageH.toFloat() / bmp.height)
            val dw = (bmp.width * scale).toInt()
            val dh = (bmp.height * scale).toInt()
            val left = (pageW - dw) / 2
            val top = (pageH - dh) / 2
            val dst = android.graphics.Rect(left, top, left + dw, top + dh)
            canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            pdf.finishPage(page)
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Scan_$stamp.pdf")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/Stuff")
        }
        val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), cv) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { out ->
            pdf.writeTo(out)
        }
        uri
    } catch (_: Exception) {
        null
    } finally {
        runCatching { pdf.close() }
    }
}
