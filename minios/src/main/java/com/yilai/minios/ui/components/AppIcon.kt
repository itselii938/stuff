package com.yilai.minios.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.minios.data.IconShape
import com.yilai.minios.model.AppInfo
import com.yilai.minios.ui.shapes.getIconShape

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppInfo,
    modifier: Modifier = Modifier,
    iconShape: IconShape = IconShape.SQUIRCLE,
    notificationCount: Int = app.notificationCount,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    labelShadow: Shadow? = null,
    showLabel: Boolean = true,
    enableDrag: Boolean = true,
    instanceKey: String = app.uniqueKey,
    dragPayload: DragPayload = DragPayload.HomeApp(app.appId),
    showPinToHomeOption: Boolean = false,
    onPinToHome: (() -> Unit)? = null,
    showRemoveOption: Boolean = false,
    onRemove: (() -> Unit)? = null,
    showPinToDockOption: Boolean = false,
    onPinToDock: (() -> Unit)? = null,
    showRemoveFromDockOption: Boolean = false,
    onRemoveFromDock: (() -> Unit)? = null,
    onDragStarted: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val dragController = LocalDragController.current

    var localShowMenu by remember { mutableStateOf(false) }
    var showUninstallDialog by remember { mutableStateOf(false) }

    val isDragging = dragController?.activeInstanceKey == instanceKey
    val showMenu = if (enableDrag && dragController != null) {
        dragController.menuInstanceKey == instanceKey
    } else {
        localShowMenu
    }

    fun dismissMenu() {
        localShowMenu = false
        dragController?.dismissMenu()
    }

    if (showUninstallDialog) {
        AlertDialog(
            onDismissRequest = { showUninstallDialog = false },
            title = {
                Text(
                    text = "Uninstall ${app.label}?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text("Do you want to uninstall this app?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUninstallDialog = false
                        val isSideloaded = com.yilai.stuff.core.MiniAppRegistry.byId(app.appId)?.role ==
                            com.yilai.stuff.core.MiniAppRole.SIDELOADED
                        if (isSideloaded) {
                            com.yilai.stuff.core.sideload.StuffSideloadStore.uninstall(context, app.appId)
                            val fallbackIcon = com.yilai.stuff.core.MiniAppRegistry.byId("settings")?.iconRes ?: 0
                            com.yilai.stuff.core.MiniAppRegistry.syncSideloaded(context, fallbackIcon)
                            Toast.makeText(context, "Uninstalled ${app.label}", Toast.LENGTH_SHORT).show()
                        } else {
                            val intent = Intent(Intent.ACTION_DELETE).apply {
                                data = Uri.fromParts("package", app.packageName, null)
                                app.userHandle?.let { putExtra(Intent.EXTRA_USER, it) }
                            }
                            try {
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "Unable to open uninstaller", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Uninstall", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showUninstallDialog = false },
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(28.dp)
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnDragStarted by rememberUpdatedState(onDragStarted)
    val currentInstanceKey by rememberUpdatedState(instanceKey)
    val currentDragPayload by rememberUpdatedState(dragPayload)
    val currentDragController by rememberUpdatedState(dragController)

    val interactionModifier = if (enableDrag && dragController != null) {
        // Single detectTapGestures avoids conflict with DefaultStartDetector inside new dragAndDropSource,
        // which consumes both down and up events even without an onTap handler.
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
                            val payload = currentDragPayload
                            controller.onDragInitiated(currentInstanceKey, payload)
                            startTransfer(
                                DragAndDropTransferData(
                                    clipData = ClipData.newPlainText("launcher_app", payload.toClipText()),
                                    localState = payload,
                                    flags = 0
                                )
                            )
                            currentOnDragStarted?.invoke()
                        }
                    )
                }
            )
    } else {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = { localShowMenu = true }
        )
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
            if (com.yilai.stuff.core.StuffAppIcons.has(app.appId)) {
                com.yilai.stuff.core.StuffAppIcons.StuffAppIcon(
                    appId = app.appId,
                    modifier = Modifier
                        .size(56.dp)
                        .padding(4.dp),
                    shape = getIconShape(iconShape)
                )
            } else app.iconBitmap?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(56.dp)
                        .padding(4.dp)
                        .clip(getIconShape(iconShape))
                )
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
                onDismissRequest = { dismissMenu() },
                shape = RoundedCornerShape(16.dp)
            ) {
                DropdownMenuItem(
                    text = { Text("App Info") },
                    onClick = {
                        dismissMenu()
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", app.packageName, null)
                        }
                        try {
                            context.startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(context, "Unable to open App Info", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                if (showPinToHomeOption && onPinToHome != null) {
                    DropdownMenuItem(
                        text = { Text("Pin to Home") },
                        onClick = {
                            dismissMenu()
                            onPinToHome()
                        }
                    )
                }
                if (showPinToDockOption && onPinToDock != null) {
                    DropdownMenuItem(
                        text = { Text("Pin to Dock") },
                        onClick = {
                            dismissMenu()
                            onPinToDock()
                        }
                    )
                }
                if (showRemoveOption && onRemove != null) {
                    DropdownMenuItem(
                        text = { Text("Remove from Home") },
                        onClick = {
                            dismissMenu()
                            onRemove()
                        }
                    )
                }
                if (showRemoveFromDockOption && onRemoveFromDock != null) {
                    DropdownMenuItem(
                        text = { Text("Remove from Dock") },
                        onClick = {
                            dismissMenu()
                            onRemoveFromDock()
                        }
                    )
                }
                val canUninstall = app.isUninstallable ||
                    com.yilai.stuff.core.MiniAppRegistry.byId(app.appId)?.role ==
                    com.yilai.stuff.core.MiniAppRole.SIDELOADED
                if (canUninstall) {
                    DropdownMenuItem(
                        text = { Text("Uninstall", color = Color.Red) },
                        onClick = {
                            dismissMenu()
                            showUninstallDialog = true
                        }
                    )
                }
            }
        }

        if (showLabel) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.bodySmall.copy(shadow = labelShadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = labelColor,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
