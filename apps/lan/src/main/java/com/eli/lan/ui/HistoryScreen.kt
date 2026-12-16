package com.eli.lan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.lan.data.db.dao.HistoryDao
import com.eli.lan.data.db.entities.HistoryEntity
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    historyDao: HistoryDao,
    onBack: () -> Unit,
    onNavigateToUrl: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    val historyEntries by if (searchQuery.isEmpty()) {
        historyDao.getAllHistory().collectAsState(initial = emptyList())
    } else {
        historyDao.searchHistory(searchQuery).collectAsState(initial = emptyList())
    }

    var showClearDialog by remember { mutableStateOf(false) }
    var entryToRemove by remember { mutableStateOf<HistoryEntity?>(null) }

    StuffMiniAppScreen(
        title = "History",
        subtitle = if (historyEntries.isEmpty()) "Nothing stored" else "${historyEntries.size} entries",
        onBack = onBack,
        search = StuffSearchSpec(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = "Search history"
        ),
        actions = {
            if (historyEntries.isNotEmpty()) {
                com.yilai.stuff.core.StuffGlassIconButton(
                    icon = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear history",
                    onClick = { showClearDialog = true }
                )
            }
        },
        state = if (historyEntries.isEmpty()) {
            StuffScreenState.Empty(
                glyph = Icons.Rounded.History,
                message = if (searchQuery.isBlank()) "No history yet." else "No matches."
            )
        } else {
            StuffScreenState.Ready
        }
    ) {
        items(historyEntries, key = { it.id }) { entry ->
            HistoryItem(
                entry = entry,
                onClick = { onNavigateToUrl(entry.url) },
                onDelete = { entryToRemove = entry }
            )
        }
    }

    entryToRemove?.let { entry ->
        AlertDialog(
            onDismissRequest = { entryToRemove = null },
            title = { Text("Remove history entry?") },
            text = { Text(entry.title.ifBlank { entry.url }) },
            confirmButton = {
                TextButton(onClick = {
                    entryToRemove = null
                    coroutineScope.launch { historyDao.delete(entry) }
                }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { entryToRemove = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearDialog) {
        var selectedRange by remember { mutableStateOf(0) } // 0: Last hour, 1: Last 24 hours, 2: All time

        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Browsing History") },
            text = {
                Column {
                    listOf("Last hour", "Last 24 hours", "All time").forEachIndexed { index, label ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedRange = index }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = selectedRange == index,
                                onClick = { selectedRange = index }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            val now = System.currentTimeMillis()
                            when (selectedRange) {
                                0 -> historyDao.deleteRange(now - 3600 * 1000, now)
                                1 -> historyDao.deleteRange(now - 24 * 3600 * 1000, now)
                                2 -> historyDao.clearAll()
                            }
                            showClearDialog = false
                        }
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun HistoryItem(
    entry: HistoryEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK) }
    val dateString = remember(entry.timestamp) { dateFormat.format(Date(entry.timestamp)) }

    StuffListRow(
        title = entry.title.ifBlank { entry.url },
        subtitle = "$dateString  •  ${entry.visitCount} visits",
        leading = {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailing = {
            com.yilai.stuff.core.StuffGlassIconButton(
                icon = Icons.Rounded.Clear,
                contentDescription = "Remove",
                onClick = onDelete
            )
        },
        onClick = onClick
    )
}
