package com.yilai.minios.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.yilai.minios.AppWidgetBridge
import com.yilai.minios.LauncherViewModel

private data class WidgetPickerEntry(
    val info: AppWidgetProviderInfo,
    val label: String,
    val appLabel: String,
    val sizeText: String
)

/**
 * Searchable, app-grouped widget picker with bind + configure handling.
 */
@Composable
fun StuffWidgetPickerHost(
    visible: Boolean,
    viewModel: LauncherViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }

    fun widgetResultId(result: ActivityResult): Int {
        val fromIntent = result.data
            ?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
        return if (fromIntent >= 0) fromIntent else AppWidgetBridge.getPendingAddId(context)
    }

    val widgetConfigureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = widgetResultId(result)
        AppWidgetBridge.setPendingAddId(context, -1)
        if (result.resultCode == Activity.RESULT_OK && id >= 0) {
            viewModel.addAppWidget(id)
        } else if (id >= 0) {
            AppWidgetBridge.deleteId(context, id)
        }
    }

    fun launchConfigureOrAdd(id: Int) {
        val configure = AppWidgetBridge.configureIntent(context, id)
        if (configure == null) {
            AppWidgetBridge.setPendingAddId(context, -1)
            viewModel.addAppWidget(id)
            return
        }
        val launched = runCatching {
            widgetConfigureLauncher.launch(configure)
            true
        }.getOrDefault(false)
        if (launched) return

        val activity = context as? Activity
        if (activity != null && AppWidgetBridge.launchConfigure(activity, id, REQUEST_CONFIGURE_ADD)) {
            // System AppWidgetHost launches non-exported configure activities; add optimistically
            // if the activity cannot receive onActivityResult directly.
            AppWidgetBridge.setPendingAddId(context, -1)
            viewModel.addAppWidget(id)
        } else {
            AppWidgetBridge.setPendingAddId(context, -1)
            AppWidgetBridge.deleteId(context, id)
        }
    }

    val widgetBindLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = widgetResultId(result)
        if (result.resultCode == Activity.RESULT_OK && id >= 0) {
            AppWidgetBridge.setPendingAddId(context, id)
            launchConfigureOrAdd(id)
        } else if (id >= 0) {
            AppWidgetBridge.setPendingAddId(context, -1)
            AppWidgetBridge.deleteId(context, id)
        }
    }

    fun startAddWidget(provider: ComponentName) {
        onDismiss()
        val id = AppWidgetBridge.allocateId(context)
        AppWidgetBridge.setPendingAddId(context, id)
        val allowed = AppWidgetBridge.bindAllowed(context, id, provider)
        if (allowed) {
            launchConfigureOrAdd(id)
        } else {
            widgetBindLauncher.launch(AppWidgetBridge.bindIntent(id, provider))
        }
    }

    if (!visible) return

    val groupedEntries = remember(context) {
        buildWidgetEntries(context)
    }
    val trimmed = query.trim().lowercase()
    val filteredGroups = remember(groupedEntries, trimmed) {
        if (trimmed.isEmpty()) groupedEntries
        else groupedEntries.mapNotNull { (appLabel, entries) ->
            val matching = if (appLabel.lowercase().contains(trimmed)) entries
            else entries.filter { it.label.lowercase().contains(trimmed) }
            if (matching.isEmpty()) null else appLabel to matching
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add widget") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search widgets or apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredGroups.isEmpty()) {
                        item {
                            Text(
                                "No matching widgets",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        filteredGroups.forEach { (appLabel, entries) ->
                            item(key = "hdr_$appLabel") {
                                Text(
                                    appLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                )
                            }
                            items(
                                items = entries,
                                key = { it.info.provider.flattenToShortString() }
                            ) { entry ->
                                WidgetPickerRow(
                                    entry = entry,
                                    onClick = { startAddWidget(entry.info.provider) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun WidgetPickerRow(
    entry: WidgetPickerEntry,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val previewBitmap = remember(entry.info.provider) {
        runCatching {
            val drawable = entry.info.loadPreviewImage(context, 0)
                ?: entry.info.loadIcon(context, 0)
            drawable?.toBitmap(width = 160, height = 100)?.asImageBitmap()
        }.getOrNull()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 68.dp, height = 46.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = entry.label,
                    contentScale = ContentScale.Inside,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                entry.sizeText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun buildWidgetEntries(context: Context): List<Pair<String, List<WidgetPickerEntry>>> {
    val pm = context.packageManager
    val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    return AppWidgetBridge.installedProviders(context)
        .map { info ->
            val label = info.loadLabel(pm).toString().ifBlank { info.provider.shortClassName }
            val appLabel = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            }.getOrDefault(info.provider.packageName)
            val sizeText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                info.targetCellWidth > 0 && info.targetCellHeight > 0
            ) {
                "${info.targetCellWidth}x${info.targetCellHeight} cells"
            } else {
                val wDp = (info.minWidth / density).toInt().coerceAtLeast(40)
                val hDp = (info.minHeight / density).toInt().coerceAtLeast(40)
                "${wDp}x${hDp} dp"
            }
            WidgetPickerEntry(info, label, appLabel, sizeText)
        }
        .groupBy { it.appLabel }
        .entries
        .sortedBy { it.key.lowercase() }
        .map { it.key to it.value.sortedBy { e -> e.label.lowercase() } }
}

private const val REQUEST_CONFIGURE_ADD = 4412
