package com.eli.appstore.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.appstore.data.InstalledAppInfo

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandAppItem(
    app: InstalledAppInfo,
    hasPrivilegedAccess: Boolean,
    hasShizuku: Boolean,
    onAction: (String, String) -> Unit
) {
    val isEnabled = app.isEnabled
    val isHidden = app.isHidden
    var expanded by remember(app.packageInfo.packageName) { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (!isEnabled) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.14f)
            else MaterialTheme.colorScheme.surfaceVariant
        ),
        border = androidx.compose.foundation.BorderStroke(
            0.5.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!isEnabled) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.error,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (isHidden) "HIDDEN" else "FROZEN",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onError
                                )
                            }
                        }
                    }
                    Text(
                        text = app.packageInfo.versionName
                            ?.takeIf { it.isNotBlank() }
                            ?.let { "${app.packageInfo.packageName} · v$it" }
                            ?: app.packageInfo.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = { onAction("launch", app.packageInfo.packageName) }) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = "Launch",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Expand actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(
                        modifier = Modifier.padding(bottom = 10.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CommandActionChip("App Info", Icons.Default.Info) {
                            onAction("info", app.packageInfo.packageName)
                        }
                        CommandActionChip("Inspect", Icons.Default.Search) {
                            onAction("inspect", app.packageInfo.packageName)
                        }
                        CommandActionChip("Export APK", Icons.Default.Share) {
                            onAction("export", app.packageInfo.packageName)
                        }
                        if (hasPrivilegedAccess) {
                            CommandActionChip(
                                label = if (isEnabled) "Freeze" else "Unfreeze",
                                icon = if (isEnabled) Icons.Default.PauseCircle else Icons.Default.PlayArrow,
                                tint = if (isEnabled) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
                            ) {
                                onAction(if (isEnabled) "disable" else "enable", app.packageInfo.packageName)
                            }
                            if (hasShizuku) {
                                CommandActionChip("Force Stop", Icons.Default.StopCircle, tint = Color(0xFFFF9800)) {
                                    onAction("force_stop", app.packageInfo.packageName)
                                }
                            }
                            CommandActionChip("Clear Data", Icons.Default.CleaningServices, tint = MaterialTheme.colorScheme.error) {
                                onAction("clear_data", app.packageInfo.packageName)
                            }
                        }
                        CommandActionChip("Uninstall", Icons.Default.Delete, tint = MaterialTheme.colorScheme.error) {
                            onAction("uninstall", app.packageInfo.packageName)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandActionChip(
    label: String,
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        },
        shape = RoundedCornerShape(12.dp)
    )
}
