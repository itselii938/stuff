package com.yilai.stuff.core

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

private class SuperHubItemDragShadowBuilder(
    private val bitmap: Bitmap?,
    private val title: String,
    private val density: Float
) : View.DragShadowBuilder() {
    private val widthPx = if (bitmap != null) (76f * density).toInt() else (160f * density).toInt()
    private val heightPx = if (bitmap != null) (76f * density).toInt() else (44f * density).toInt()

    override fun onProvideShadowMetrics(outShadowSize: Point, outShadowTouchPoint: Point) {
        outShadowSize.set(widthPx, heightPx)
        outShadowTouchPoint.set(widthPx / 2, heightPx / 2)
    }

    override fun onDrawShadow(canvas: Canvas) {
        val radius = 14f * density
        val rect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        if (bitmap != null && !bitmap.isRecycled) {
            val side = min(bitmap.width, bitmap.height)
            val left = (bitmap.width - side) / 2
            val top = (bitmap.height - side) / 2
            canvas.drawBitmap(
                bitmap,
                Rect(left, top, left + side, top + side),
                Rect(0, 0, widthPx, heightPx),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        } else {
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE61F2229.toInt() })
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 13f * density
            }
            val label = title.take(18)
            canvas.drawText(label, 14f * density, heightPx * 0.62f, textPaint)
        }
        canvas.restoreToCount(saveCount)
    }
}

// Miniapp icons are adaptive-icon XML in mipmap-anydpi. painterResource only knows bitmaps and
// vectors and throws on adaptive icons, which is why search crashed only when there was a hit to
// draw. ImageView resolves any drawable the platform supports, so render through it. Apps on the
// crafted line set draw as a tinted vector instead, so they stay white on the dark overlay.
@Composable
private fun MiniAppIconImage(appId: String, iconRes: Int, modifier: Modifier = Modifier) {
    val lineRes = StuffAppIcons.lineIconRes(appId)
    if (lineRes != 0) {
        Icon(
            painter = painterResource(lineRes),
            contentDescription = null,
            tint = Color.White,
            modifier = modifier
        )
        return
    }
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(iconRes)
            }
        },
        update = { it.setImageResource(iconRes) },
        modifier = modifier
    )
}

private val SuperHubBorder = Color(0x38FFFFFF)

@Composable
internal fun rememberSuperHubItems(context: Context): List<StuffSuperHubItem> {
    var items by remember { mutableStateOf(StuffSuperHubStore.readAll(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == StuffSuperHubStore.ACTION_SUPERHUB_CHANGED) {
                    items = StuffSuperHubStore.readAll(context)
                }
            }
        }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter(StuffSuperHubStore.ACTION_SUPERHUB_CHANGED),
                Context.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return items
}

private fun ingestDroppedEvent(context: Context, event: DragAndDropEvent): Boolean {
    val clipData = event.toAndroidDragEvent().clipData ?: return false
    var staged = false
    val mime = clipData.description?.let { desc ->
        if (desc.mimeTypeCount > 0) desc.getMimeType(0) else null
    }
    for (i in 0 until clipData.itemCount) {
        val item = clipData.getItemAt(i) ?: continue
        val uri = item.uri
        val text = item.text?.toString()
        if (uri != null) {
            val resolvedMime = context.contentResolver.getType(uri) ?: mime ?: "*/*"
            StuffSuperHubStore.addUri(
                context = context,
                uriString = uri.toString(),
                mimeType = resolvedMime,
                title = uri.lastPathSegment.orEmpty(),
                sourceAppId = "drag"
            )
            staged = true
        } else if (!text.isNullOrBlank()) {
            StuffSuperHubStore.addText(context, text, sourceAppId = "drag")
            staged = true
        }
    }
    if (staged) {
        StuffSuperHubStore.clearHold(context)
        Toast.makeText(context, "Staged in SuperHub", Toast.LENGTH_SHORT).show()
    }
    return staged
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StuffSuperHubEdgeTab(
    itemCount: Int,
    onLeft: Boolean = false,
    offsetY: Float = 0f,
    onOffsetYChange: (Float) -> Unit = {},
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val edgeDropTarget = remember(context, onOpen) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                onOpen()
            }
            override fun onMoved(event: DragAndDropEvent) {
                onOpen()
            }
            override fun onDrop(event: DragAndDropEvent): Boolean = ingestDroppedEvent(context, event)
        }
    }

    val pillShape = if (onLeft) {
        RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
    } else {
        RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp)
    }

    // Compact 10dp visible handle inside a 32dp touch/drag target
    Box(
        modifier = modifier
            .offset { IntOffset(0, offsetY.roundToInt()) }
            .width(32.dp)
            .height(72.dp)
            .dragAndDropTarget(shouldStartDragAndDrop = { true }, target = edgeDropTarget)
            .pointerInput(offsetY) {
                var currentY = offsetY
                detectVerticalDragGestures(
                    onDragStart = { currentY = offsetY },
                    onVerticalDrag = { _, dragAmount ->
                        currentY = (currentY + dragAmount).coerceIn(-420f, 420f)
                        onOffsetYChange(currentY)
                    }
                )
            }
            .pointerInput(onLeft) {
                var dx = 0f
                var triggered = false
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f; triggered = false },
                    onHorizontalDrag = { _, dragAmount ->
                        dx += dragAmount
                        val crossed = if (onLeft) dx > 14f else dx < -14f
                        if (!triggered && crossed) {
                            triggered = true
                            if (StuffSuperHubStore.commitHoldToSuperHub(context)) {
                                Toast.makeText(context, "Staged in SuperHub", Toast.LENGTH_SHORT).show()
                            }
                            onOpen()
                        }
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (StuffSuperHubStore.commitHoldToSuperHub(context)) {
                    Toast.makeText(context, "Staged in SuperHub", Toast.LENGTH_SHORT).show()
                }
                onOpen()
            },
        contentAlignment = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(52.dp)
                .shadow(6.dp, pillShape)
                .clip(pillShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.84f))
                .border(0.8.dp, SuperHubBorder, pillShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
                )
                if (itemCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StuffSuperHubDrawer(
    visible: Boolean,
    items: List<StuffSuperHubItem>,
    onLeft: Boolean = false,
    anchorOffsetY: Float = 0f,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var windowOffset by remember { mutableStateOf(Offset(0f, anchorOffsetY)) }
    var hubQuery by remember { mutableStateOf("") }
    val disabledIds by StuffHubPrefs.stateFlow.collectAsState()
    val appHits = remember(hubQuery, disabledIds.disabledAppIds) {
        StuffSuperHubSearch.rankMiniApps(
            apps = MiniAppRegistry.drawerApps(),
            disabledIds = MiniAppRegistry.effectiveDisabledIds(disabledIds.disabledAppIds),
            query = hubQuery
        )
    }
    val searching = hubQuery.isNotBlank()

    LaunchedEffect(visible) {
        if (visible) {
            windowOffset = Offset(0f, anchorOffsetY)
        } else {
            hubQuery = ""
        }
    }

    BackHandler(enabled = visible) { onDismiss() }

    val drawerDropTarget = remember(context) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean = ingestDroppedEvent(context, event)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(spring(stiffness = 400f)) + slideInHorizontally(
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f)
        ) { if (onLeft) -it else it },
        exit = fadeOut(spring(stiffness = 450f)) + slideOutHorizontally { if (onLeft) -it else it }
    ) {
        // Non-blocking wrapper so multi-point touches / drags with the underlying app keep working
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(start = if (onLeft) 10.dp else 0.dp, end = if (onLeft) 0.dp else 10.dp),
            contentAlignment = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd
        ) {
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .offset { IntOffset(windowOffset.x.roundToInt(), windowOffset.y.roundToInt()) }
                    .fillMaxWidth(0.64f)
                    .heightIn(min = 240.dp, max = 420.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .pointerInput(onLeft) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            windowOffset = Offset(
                                if (onLeft) {
                                    (windowOffset.x + dragAmount.x).coerceIn(-120f, 450f)
                                } else {
                                    (windowOffset.x + dragAmount.x).coerceIn(-450f, 120f)
                                },
                                (windowOffset.y + dragAmount.y).coerceIn(-800f, 800f)
                            )
                        }
                    }
                    .dragAndDropTarget(shouldStartDragAndDrop = { true }, target = drawerDropTarget),
                shape = RoundedCornerShape(26.dp),
                variant = StuffGlassVariant.REGULAR
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DragIndicator,
                            contentDescription = "Move SuperHub",
                            tint = Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "SuperHub",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        if (items.isNotEmpty()) {
                            TextButton(onClick = { StuffSuperHubStore.clear(context) }) {
                                Text("Clear", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                            }
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
                            .border(1.dp, SuperHubBorder, RoundedCornerShape(14.dp))
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                if (clipText.isNotBlank()) {
                                    StuffSuperHubStore.addText(context, clipText, sourceAppId = "clipboard")
                                    Toast.makeText(context, "Staged clipboard text", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add Clipboard",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (hubQuery.isEmpty()) {
                                Text(
                                    text = "Open app",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.5f)
                                )
                            }
                            val openTopResult = {
                                val first = appHits.firstOrNull()
                                if (first != null) {
                                    onDismiss()
                                    MiniAppWindowLauncher.launch(context, first.id)
                                }
                            }
                            BasicTextField(
                                value = hubQuery,
                                onValueChange = { next ->
                                    if (next.contains('\n')) {
                                        hubQuery = next.replace("\n", "")
                                        openTopResult()
                                    } else {
                                        hubQuery = next
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Search
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    onSearch = { openTopResult() },
                                    onDone = { openTopResult() },
                                    onGo = { openTopResult() },
                                    onSend = { openTopResult() }
                                ),
                                textStyle = MaterialTheme.typography.labelMedium.copy(color = Color.White),
                                cursorBrush = SolidColor(Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) {
                                            if (keyEvent.type == KeyEventType.KeyUp) {
                                                openTopResult()
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            )
                        }
                        if (hubQuery.isNotEmpty()) {
                            IconButton(onClick = { hubQuery = "" }, modifier = Modifier.size(20.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    if (searching) {
                        if (appHits.isNotEmpty()) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(appHits, key = { it.id }) { app ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onDismiss()
                                                MiniAppWindowLauncher.launch(context, app.id)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        MiniAppIconImage(
                                            appId = app.id,
                                            iconRes = app.iconRes,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = app.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = "Drag or share items here",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items, key = { it.id }) { item ->
                                SuperHubItemCard(
                                    item = item,
                                    onCopy = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val toCopy = item.text.ifBlank { item.uriString.orEmpty() }
                                        if (toCopy.isNotBlank()) {
                                            cm?.setPrimaryClip(ClipData.newPlainText(item.title, toCopy))
                                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onShare = {
                                        onDismiss()
                                        if (item.uriString != null) {
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = item.mimeType
                                                putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString))
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            StuffShareSheet.shareIntent(context, sendIntent, item.title)
                                        } else {
                                            StuffShareSheet.shareText(context, item.text, item.title)
                                        }
                                    },
                                    onAskAi = {
                                        onDismiss()
                                        launchShallowFindPrompt(
                                            context = context,
                                            prompt = item.text,
                                            uriString = item.uriString,
                                            mimeType = item.mimeType
                                        )
                                    },
                                    onRemove = { StuffSuperHubStore.remove(context, item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SuperHubItemCard(
    item: StuffSuperHubItem,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onAskAi: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    var thumb by remember(item.uriString) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.uriString, item.type) {
        if (item.type == "image" && !item.uriString.isNullOrBlank()) {
            thumb = withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.parse(item.uriString)
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                }.getOrNull()
            }
        }
    }

    val icon = when (item.type) {
        "image" -> Icons.Rounded.Image
        "file" -> Icons.Rounded.Folder
        else -> Icons.Rounded.Description
    }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .border(1.dp, SuperHubBorder, RoundedCornerShape(18.dp))
                .combinedClickable(
                    onClick = {},
                    onLongClick = {
                        val clip = if (item.uriString != null) {
                            ClipData.newUri(context.contentResolver, item.title, Uri.parse(item.uriString))
                        } else {
                            ClipData.newPlainText(item.title, item.text)
                        }
                        runCatching {
                            view.startDragAndDrop(
                                clip,
                                SuperHubItemDragShadowBuilder(thumb, item.title, density),
                                null,
                                View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
                            )
                        }
                    }
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.sourceAppId.isNotBlank()) {
                        Text(
                            text = item.sourceAppId.uppercase(),
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            }
            if (item.text.isNotBlank() && item.text != item.title) {
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
                        .border(0.8.dp, SuperHubBorder, RoundedCornerShape(50.dp))
                        .clickable(onClick = onAskAi)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = "Ask ShallowFind",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Ask AI",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
}

object StuffSuperHubSearch {
    fun rankMiniApps(
        apps: List<MiniAppSpec>,
        disabledIds: Set<String>,
        query: String,
    ): List<MiniAppSpec> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return apps.asSequence()
            .filter { it.id !in disabledIds }
            .mapNotNull { app ->
                val name = app.name.lowercase()
                val id = app.id.lowercase()
                val tier = when {
                    name == q || id == q -> 0
                    name.startsWith(q) || id.startsWith(q) -> 1
                    name.split(' ', '-', '_').any { it.startsWith(q) } -> 2
                    name.contains(q) || id.contains(q) -> 3
                    else -> null
                } ?: return@mapNotNull null
                tier to app
            }
            .sortedWith(compareBy<Pair<Int, MiniAppSpec>>({ it.first }, { it.second.name.lowercase() }))
            .map { it.second }
            .toList()
    }
}
