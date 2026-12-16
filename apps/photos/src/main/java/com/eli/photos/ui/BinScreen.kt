package com.eli.photos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.photos.data.MediaItem
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BinScreen(
    viewModel: MediaViewModel,
    onBack: () -> Unit
) {
    val trashed by viewModel.trashedItems.collectAsState()
    var confirmDelete by remember { mutableStateOf<MediaItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadTrashed()
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val nowMillis = remember(trashed) { System.currentTimeMillis() }

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = "Recently deleted",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        if (trashed.isEmpty()) {
            Box(modifier = sourceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StuffStateView(
                    state = StuffScreenState.Empty(Icons.Rounded.Delete, "Nothing deleted."),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            LazyColumn(
                modifier = sourceModifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = StuffSpace.gutter,
                    end = StuffSpace.gutter,
                    top = topInset + StuffSpace.header + StuffSpace.gap,
                    bottom = bottomInset + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
            ) {
                items(trashed, key = { it.id }) { item ->
                    StuffCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = StuffType.body,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val date = remember(item.dateAdded) {
                                    SimpleDateFormat("d MMM yyyy", Locale.getDefault())
                                        .format(Date(item.dateAdded * 1000L))
                                }
                                val left = daysLeftLabel(item.dateExpiresMillis, nowMillis)
                                Text(
                                    text = if (left != null) "$date · $left" else date,
                                    style = StuffType.secondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { viewModel.onRestoreClicked(item) }) {
                                Text("Restore")
                            }
                            TextButton(onClick = { confirmDelete = item }) {
                                Text("Delete forever")
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete forever?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    viewModel.onPermanentDeleteClicked(item)
                }) { Text("Delete forever") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        )
    }
}