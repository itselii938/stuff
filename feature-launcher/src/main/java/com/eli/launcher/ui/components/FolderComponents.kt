package com.eli.launcher.ui.components

import android.content.ClipData
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import com.yilai.stuff.core.StuffMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.eli.launcher.LauncherViewModel
import com.eli.launcher.data.IconShape
import com.eli.launcher.model.AppInfo
import com.eli.launcher.ui.shapes.getIconShape

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderIcon(
    folder: LauncherViewModel.ResolvedFolder,
    iconShape: IconShape,
    notificationCount: Int,
    labelColor: Color,
    labelShadow: Shadow?,
    onClick: () -> Unit,
    onRenameRequest: () -> Unit,
    onDeleteFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dragController = LocalDragController.current
    val instanceKey = "folder_${folder.id}"
    val isDragging = dragController?.activeInstanceKey == instanceKey
    val showMenu = dragController?.menuInstanceKey == instanceKey

    val interactionSource = remember { MutableInteractionSource() }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentDragController by rememberUpdatedState(dragController)
    val payload = remember(folder.id) { DragPayload.HomeFolder(folder.id) }
    val shape = getIconShape(iconShape)

    val interactionModifier = if (dragController != null) {
        @Suppress("DEPRECATION")
        Modifier
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(action = {
                    currentOnClick()
                    true
                })
            }
            .focusable(interactionSource = interactionSource)
            .indication(interactionSource, LocalIndication.current)
            .dragAndDropSource(
                block = {
                    detectTapGestures(
                        onPress = { offset ->
                            val press = PressInteraction.Press(offset)
                            interactionSource.emit(press)
                            val released = tryAwaitRelease()
                            interactionSource.emit(
                                if (released) PressInteraction.Release(press)
                                else PressInteraction.Cancel(press)
                            )
                        },
                        onTap = { currentOnClick() },
                        onLongPress = {
                            val controller = currentDragController ?: return@detectTapGestures
                            controller.onDragInitiated(instanceKey, payload)
                            startTransfer(
                                DragAndDropTransferData(
                                    clipData = ClipData.newPlainText("launcher_folder", payload.toClipText()),
                                    localState = payload,
                                    flags = 0
                                )
                            )
                        }
                    )
                }
            )
    } else {
        Modifier.clickable(onClick = onClick)
    }

    Column(
        modifier = modifier
            .padding(8.dp)
            .graphicsLayer {
                alpha = if (isDragging) 0.5f else 1f
                scaleX = if (isDragging) 0.9f else 1f
                scaleY = if (isDragging) 0.9f else 1f
            }
            .then(interactionModifier),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                val previewApps = folder.apps.take(4)
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    for (r in 0..1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            for (c in 0..1) {
                                val idx = r * 2 + c
                                val app = previewApps.getOrNull(idx)
                                if (app != null && com.yilai.stuff.core.StuffAppIcons.has(app.appId)) {
                                    com.yilai.stuff.core.StuffAppIcons.StuffAppIcon(
                                        appId = app.appId,
                                        modifier = Modifier.size(19.dp),
                                        shape = shape
                                    )
                                } else if (app?.iconBitmap != null) {
                                    Image(
                                        bitmap = app.iconBitmap,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(19.dp)
                                            .clip(shape)
                                    )
                                } else {
                                    Spacer(Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (notificationCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .background(Color.Red, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (notificationCount > 99) "99+" else notificationCount.toString(),
                        color = Color.White,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { dragController?.dismissMenu() },
                shape = RoundedCornerShape(16.dp)
            ) {
                DropdownMenuItem(
                    text = { Text("Rename Folder") },
                    onClick = {
                        dragController?.dismissMenu()
                        onRenameRequest()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Remove Folder", color = Color.Red) },
                    onClick = {
                        dragController?.dismissMenu()
                        onDeleteFolder()
                    }
                )
            }
        }

        Text(
            text = folder.name,
            style = MaterialTheme.typography.bodySmall.copy(shadow = labelShadow),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = labelColor,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
fun FolderDialog(
    folder: LauncherViewModel.ResolvedFolder,
    allApps: List<AppInfo>,
    iconShape: IconShape,
    notificationCounts: Map<String, Int>,
    startInRenameMode: Boolean = false,
    enableDragOut: Boolean = true,
    onDismiss: () -> Unit,
    onLaunchApp: (AppInfo) -> Unit,
    onRenameFolder: (String) -> Unit,
    onAddApp: (String) -> Unit,
    onRemoveApp: (appId: String, pinToHome: Boolean) -> Unit
) {
    var isEditingName by remember(folder.id, startInRenameMode) { mutableStateOf(startInRenameMode) }
    var draftName by remember(folder.id, folder.name) { mutableStateOf(folder.name) }
    var showAddPicker by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        visible = true
    }

    fun dismissAnimated() {
        if (!visible) return
        visible = false
        coroutineScope.launch {
            delay(220L)
            onDismiss()
        }
    }

    BackHandler(onBack = ::dismissAnimated)

    // In-window overlay (NOT a separate Dialog window) so dragging an app out of the folder
    // delivers onDrop smoothly onto the Home Screen grid, dock, or another folder underneath!
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(StuffMotion.spec(220)),
        exit = fadeOut(StuffMotion.spec(200))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::dismissAnimated
                ),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = scaleIn(initialScale = 0.28f, animationSpec = StuffMotion.spec(260)) + fadeIn(StuffMotion.spec(220)),
                exit = scaleOut(targetScale = 0.28f, animationSpec = StuffMotion.spec(220)) + fadeOut(StuffMotion.spec(180))
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isEditingName) {
                        OutlinedTextField(
                            value = draftName,
                            onValueChange = { draftName = it },
                            singleLine = true,
                            label = { Text("Folder name") },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                onRenameFolder(draftName)
                                isEditingName = false
                            }
                        ) {
                            Text("Save")
                        }
                    } else {
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { isEditingName = true }
                        )
                        TextButton(onClick = { isEditingName = true }) {
                            Text("Rename")
                        }
                        TextButton(onClick = { showAddPicker = true }) {
                            Text("+ Add")
                        }
                    }
                }

                val pages = remember(folder.apps) {
                    folder.apps.chunked(9).ifEmpty { listOf(emptyList()) }
                }
                val pagerState = rememberPagerState(pageCount = { pages.size })

                if (enableDragOut) {
                    Text(
                        text = if (pages.size > 1) {
                            "Swipe pages · Hold & drag an app out to Home"
                        } else {
                            "Hold & drag an app out to Home or another folder"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                    )
                } else {
                    Spacer(Modifier.height(12.dp))
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth()
                ) { pageIndex ->
                    val pageApps = pages[pageIndex]
                    val rows = remember(pageApps) { pageApps.chunked(3) }
                    val minGridHeight = if (pages.size > 1) 290.dp else 0.dp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = minGridHeight),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rows.forEach { rowApps ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowApps.forEach { app ->
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        AppIcon(
                                            app = app,
                                            iconShape = iconShape,
                                            notificationCount = notificationCounts[app.packageName] ?: 0,
                                            labelColor = MaterialTheme.colorScheme.onSurface,
                                            labelShadow = null,
                                            enableDrag = enableDragOut,
                                            instanceKey = "in_folder_${folder.id}_${app.uniqueKey}",
                                            dragPayload = DragPayload.FolderApp(folder.id, app.appId),
                                            onDragStarted = if (enableDragOut) ({ onDismiss() }) else null,
                                            showPinToHomeOption = true,
                                            onPinToHome = { onRemoveApp(app.appId, true) },
                                            showRemoveOption = true,
                                            onRemove = { onRemoveApp(app.appId, false) },
                                            onClick = {
                                                onDismiss()
                                                onLaunchApp(app)
                                            }
                                        )
                                    }
                                }
                                repeat(3 - rowApps.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (pages.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(pages.size) { index ->
                            val selected = pagerState.currentPage == index
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(if (selected) 8.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
    }
    }

    if (showAddPicker) {
        val existingIds = remember(folder.apps) { folder.apps.mapTo(mutableSetOf()) { it.appId } }
        val candidates = remember(allApps, existingIds) {
            allApps.filter { it.appId !in existingIds }
        }
        AlertDialog(
            onDismissRequest = { showAddPicker = false },
            title = { Text("Add to ${folder.name}") },
            text = {
                if (candidates.isEmpty()) {
                    Text("All apps are already in this folder.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(candidates, key = { it.uniqueKey }) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAddApp(app.appId)
                                        showAddPicker = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (com.yilai.stuff.core.StuffAppIcons.has(app.appId)) {
                                    com.yilai.stuff.core.StuffAppIcons.StuffAppIcon(
                                        appId = app.appId,
                                        modifier = Modifier.size(32.dp),
                                        shape = getIconShape(iconShape)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                } else app.iconBitmap?.let { bmp ->
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(getIconShape(iconShape))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddPicker = false }) {
                    Text("Done")
                }
            }
        )
    }
}
