package com.eli.photos.ui.edit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eli.photos.ui.MediaViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    viewModel: MediaViewModel,
    index: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val mediaItems by viewModel.mediaItems.collectAsState()
    val item = mediaItems.getOrNull(index) ?: return

    var rotation by remember { mutableFloatStateOf(0f) }
    var straightenAngle by remember { mutableFloatStateOf(0f) }
    var isCropping by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel")
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isSaving,
                        onClick = {
                            isSaving = true
                            scope.launch {
                                val editedBitmap = withContext(Dispatchers.Default) {
                                    applyTransformations(context, item.uri, rotation + straightenAngle, isCropping)
                                }
                                if (editedBitmap != null) {
                                    viewModel.saveEditedImage(item, editedBitmap) {
                                        isSaving = false
                                        onBack()
                                    }
                                } else {
                                    isSaving = false
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Default.Done, contentDescription = "Save")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Straighten: ${straightenAngle.toInt()}°", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = straightenAngle,
                        onValueChange = { straightenAngle = it },
                        valueRange = -45f..45f,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                            Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90")
                        }
                        IconButton(
                            onClick = { isCropping = !isCropping },
                            colors = if (isCropping) IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else IconButtonDefaults.iconButtonColors()
                        ) {
                            Icon(Icons.Default.Crop, contentDescription = "Crop")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = item.uri,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isCropping) 48.dp else 16.dp)
                    .rotate(rotation + straightenAngle),
                contentScale = ContentScale.Fit
            )

            if (isCropping) {
                Canvas(modifier = Modifier
                    .fillMaxSize()
                    .padding(48.dp)) {
                    drawRect(
                        color = Color.White,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
        }
    }
}

private fun applyTransformations(context: android.content.Context, uri: Uri, angle: Float, crop: Boolean): Bitmap? {
    val original = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream)
    } ?: return null
    val matrix = Matrix().apply { postRotate(angle) }
    var result = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)

    if (crop) {
        val insetX = (result.width * 0.1f).toInt()
        val insetY = (result.height * 0.1f).toInt()
        if (result.width > 2 * insetX && result.height > 2 * insetY) {
            result = Bitmap.createBitmap(result, insetX, insetY, result.width - 2 * insetX, result.height - 2 * insetY)
        }
    }
    return result
}
