package com.eli.camera

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffShareSheet
import com.yilai.stuff.core.StuffRadii
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService

/**
 * The one scanner. Codes and pages live in the same viewfinder instead of behind two entries.
 *
 * Pointing at a code fills the card at the bottom. Pressing the shutter captures a page; the frame
 * switches from a code square to a document frame once you have pages, and saving produces a PDF.
 * Which mode you are in is decided by what you are doing, not by a screen you chose beforehand.
 */
@Composable
fun ScannerScreen(
    cameraExecutor: ExecutorService,
    onClose: () -> Unit,
    onSwitchToCamera: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onClose)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var scannedValue by remember { mutableStateOf<String?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    val scannedPages = remember { mutableStateListOf<Bitmap>() }
    var enhanceDoc by remember { mutableStateOf(true) }
    var isCapturing by remember { mutableStateOf(false) }
    var isSavingPdf by remember { mutableStateOf(false) }

    val reader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(
                        BarcodeFormat.QR_CODE,
                        BarcodeFormat.DATA_MATRIX,
                        BarcodeFormat.AZTEC,
                        BarcodeFormat.EAN_13,
                        BarcodeFormat.EAN_8,
                        BarcodeFormat.UPC_A,
                        BarcodeFormat.CODE_128
                    ),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
    }

    StuffGlassHost(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        overlay = {
            StuffMiniAppHeader(
                title = if (scannedPages.isNotEmpty()) "Scan (${scannedPages.size})" else "Scan",
                onBack = onClose,
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    StuffGlassIconButton(
                        icon = if (torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = "Toggle flash",
                        onClick = {
                            val next = !torchOn
                            boundCamera?.cameraControl?.enableTorch(next)
                            torchOn = next
                        },
                        tint = if (torchOn) MaterialTheme.colorScheme.primary else Color.White,
                        variant = StuffGlassVariant.CLEAR
                    )
                }
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val result = scannedValue
                val themePreview = remember(result) {
                    result?.let { com.yilai.stuff.core.StuffProfileSync.inspectSharedCode(it) }
                }
                if (result != null && themePreview != null) {
                    com.yilai.stuff.core.StuffPopup(
                        onDismissRequest = { scannedValue = null },
                        title = "Apply Stuff theme?",
                        message = "Updates your Stuff appearance settings to match this shared theme.",
                        primaryLabel = "Apply theme",
                        onPrimaryClick = {
                            val applied = com.yilai.stuff.core.StuffProfileSync.applySharedCode(context, result)
                            Toast.makeText(
                                context,
                                if (applied) "Theme applied" else "Invalid theme code",
                                Toast.LENGTH_SHORT
                            ).show()
                            scannedValue = null
                        },
                        secondaryLabel = "Cancel",
                        onSecondaryClick = { scannedValue = null },
                    ) {
                        themePreview.summaryLines().forEach { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else if (result != null) {
                    val isUrl = result.startsWith("http://", ignoreCase = true) ||
                        result.startsWith("https://", ignoreCase = true) ||
                        result.startsWith("mailto:", ignoreCase = true) ||
                        result.startsWith("tel:", ignoreCase = true)

                    StuffLiquidGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(StuffRadii.large),
                        variant = StuffGlassVariant.REGULAR
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (isUrl) "Link detected" else "Code detected",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = result,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isUrl) {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(result))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }.onFailure {
                                                Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("Open")
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Code", result))
                                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Copy")
                                }
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Scan again",
                                    onClick = { scannedValue = null },
                                    tint = Color.White,
                                    variant = StuffGlassVariant.REGULAR
                                )
                            }
                        }
                    }
                } else if (scannedPages.isEmpty()) {
                    StuffLiquidGlassSurface(
                        shape = RoundedCornerShape(StuffRadii.pill),
                        variant = StuffGlassVariant.CLEAR
                    ) {
                        Text(
                            text = "Scan a QR or document",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }

                if (scannedPages.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(scannedPages) { idx, bmp ->
                            Box(
                                modifier = Modifier
                                    .size(width = 52.dp, height = 70.dp)
                                    .clip(RoundedCornerShape(StuffRadii.small))
                                    .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(StuffRadii.small))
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
                                        .clickable {
                                            if (idx in scannedPages.indices) {
                                                scannedPages.removeAt(idx)
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove page",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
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
                    StuffGlassIconButton(
                        icon = Icons.Rounded.AutoFixHigh,
                        contentDescription = "Document enhancement",
                        onClick = { enhanceDoc = !enhanceDoc },
                        tint = if (enhanceDoc) MaterialTheme.colorScheme.primary else Color.White,
                        variant = StuffGlassVariant.CLEAR
                    )

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(if (isCapturing) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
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

                    if (isSavingPdf) {
                        Text(
                            text = "Saving PDF...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    } else {
                        StuffGlassIconButton(
                            icon = if (scannedPages.isEmpty()) Icons.Rounded.PictureAsPdf else Icons.Rounded.Done,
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
                            tint = if (scannedPages.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f),
                            variant = StuffGlassVariant.REGULAR
                        )
                    }
                }
            }
        }
    ) { glassSource ->
        Box(modifier = glassSource.fillMaxSize()) {
            if (hasPermission) {
                val previewView = remember { PreviewView(context) }
                DisposableEffect(lifecycleOwner) {
                    val future = ProcessCameraProvider.getInstance(context)
                    val mainExec = ContextCompat.getMainExecutor(context)
                    var provider: ProcessCameraProvider? = null
                    var disposed = false
                    future.addListener({
                        if (disposed) return@addListener
                        runCatching {
                            val resolved = future.get()
                            if (disposed) {
                                resolved.unbindAll()
                                return@runCatching
                            }
                            provider = resolved
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { analyzer ->
                                    analyzer.setAnalyzer(cameraExecutor) { image ->
                                        try {
                                            if (scannedValue != null) return@setAnalyzer
                                            val plane = image.planes[0]
                                            val buffer = plane.buffer
                                            val bytes = ByteArray(buffer.remaining())
                                            buffer.get(bytes)
                                            val width = image.width
                                            val height = image.height
                                            val rowStride = plane.rowStride
                                            val pixelStride = plane.pixelStride
                                            val source = if (pixelStride == 1 && rowStride >= width && bytes.size >= rowStride * (height - 1) + width) {
                                                PlanarYUVLuminanceSource(
                                                    bytes,
                                                    rowStride,
                                                    height,
                                                    0,
                                                    0,
                                                    width,
                                                    height,
                                                    false
                                                )
                                            } else {
                                                val packed = ByteArray(width * height)
                                                for (y in 0 until height) {
                                                    val rowOffset = y * rowStride
                                                    for (x in 0 until width) {
                                                        val idx = rowOffset + x * pixelStride
                                                        if (idx < bytes.size) {
                                                            packed[y * width + x] = bytes[idx]
                                                        }
                                                    }
                                                }
                                                PlanarYUVLuminanceSource(
                                                    packed,
                                                    width,
                                                    height,
                                                    0,
                                                    0,
                                                    width,
                                                    height,
                                                    false
                                                )
                                            }
                                            val bitmap = BinaryBitmap(HybridBinarizer(source))
                                            val decoded = reader.decodeWithState(bitmap)
                                            val text = decoded?.text
                                            if (!text.isNullOrBlank()) {
                                                mainExec.execute {
                                                    if (scannedValue == null) {
                                                        scannedValue = text
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                }
                                            }
                                        } catch (_: Exception) {
                                            // No code in this frame
                                        } finally {
                                            reader.reset()
                                            image.close()
                                        }
                                    }
                                }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                .build()
                            imageCapture = capture
                            resolved.unbindAll()
                            boundCamera = resolved.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                                capture
                            )
                        }
                    }, mainExec)

                    onDispose {
                        disposed = true
                        runCatching { provider?.unbindAll() }
                    }
                }

                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // One frame that changes meaning: a code square while it is a code reader, a page
                // frame once pages exist.
                val codeFrameColor = MaterialTheme.colorScheme.primary
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                ) {
                    if (scannedPages.isEmpty()) {
                        drawRect(Color.Black.copy(alpha = 0.45f))
                        val boxSize = size.minDimension * 0.66f
                        val left = (size.width - boxSize) / 2f
                        val top = (size.height - boxSize) / 2f - 40f
                        drawRoundRect(
                            color = Color.Transparent,
                            topLeft = Offset(left, top),
                            size = GeoSize(boxSize, boxSize),
                            cornerRadius = CornerRadius(48f, 48f),
                            blendMode = BlendMode.Clear
                        )
                        drawRoundRect(
                            color = if (scannedValue != null) codeFrameColor else Color.White.copy(alpha = 0.85f),
                            topLeft = Offset(left, top),
                            size = GeoSize(boxSize, boxSize),
                            cornerRadius = CornerRadius(48f, 48f),
                            style = Stroke(width = 6f)
                        )
                    } else {
                        val w = size.width * 0.84f
                        val h = (w * 1.414f).coerceAtMost(size.height * 0.64f)
                        val left = (size.width - w) / 2f
                        val top = (size.height - h) / 2f - 28f
                        drawRect(
                            color = Color.White.copy(alpha = 0.78f),
                            topLeft = Offset(left, top),
                            size = GeoSize(w, h),
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Camera permission required for the scanner", color = Color.White)
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Grant Permission")
                    }
                }
            }
        }
    }
}

private fun loadAndProcessDocPage(file: File, enhance: Boolean): Bitmap? {
    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
    val src = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    if (!enhance) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(out)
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
    var insertedUri: Uri? = null
    return try {
        val pageW = 1240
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
        insertedUri = uri
        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Could not open PDF output stream")
        stream.use { out ->
            pdf.writeTo(out)
        }
        uri
    } catch (_: Exception) {
        insertedUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        null
    } finally {
        runCatching { pdf.close() }
    }
}
