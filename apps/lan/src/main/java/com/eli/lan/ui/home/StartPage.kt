package com.eli.lan.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.entities.BookmarkEntity
import com.eli.lan.ui.TabViewModel
import kotlinx.coroutines.launch

@Composable
fun StartPage(
    tabViewModel: TabViewModel,
    onNavigate: (String) -> Unit,
    onFocusSearch: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val db = remember { LanDatabase.getDatabase(context) }
    val speedDials by db.bookmarkDao().getSpeedDials().collectAsState(initial = emptyList())
    val blockedCount by tabViewModel.settingsManager.adBlockCountFlow.collectAsState(initial = 0L)

    var showAddDialog by remember { mutableStateOf(false) }
    var selectedForDelete by remember { mutableStateOf<BookmarkEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Privacy Shield Pill
        if (blockedCount > 0) {
            Surface(
                shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$blockedCount ads & trackers blocked",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        var query by remember { mutableStateOf("") }
        com.yilai.stuff.core.StuffFloatingSearchBar(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search or type URL",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                val q = query.trim()
                if (q.isNotEmpty()) {
                    val target = if (q.contains("://") || q.contains('.')) q else
                        "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(q, "UTF-8")
                    onNavigate(target)
                }
            }),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(36.dp))

        // Speed Dial Section Title
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.yilai.stuff.kit.StuffSectionLabel("Favourites")
            com.yilai.stuff.core.StuffGlassIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Add favourite",
                onClick = { showAddDialog = true }
            )
        }

        // Speed Dial Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(speedDials, key = { it.id }) { item ->
                SpeedDialItem(
                    bookmark = item,
                    onClick = { onNavigate(item.url) },
                    onLongClick = { selectedForDelete = item }
                )
            }
        }
    }

    // Add Shortcut Dialog
    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add to favourites") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (url.isNotBlank()) {
                            val formatted = if (!url.startsWith("http://") && !url.startsWith("https://")) {
                                "https://$url"
                            } else url
                            coroutineScope.launch {
                                db.bookmarkDao().insert(
                                    BookmarkEntity(
                                        title = title.ifBlank { formatted },
                                        url = formatted,
                                        isSpeedDial = true
                                    )
                                )
                                showAddDialog = false
                            }
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Shortcut Dialog
    selectedForDelete?.let { bookmark ->
        AlertDialog(
            onDismissRequest = { selectedForDelete = null },
            title = { Text("Remove from Favorites?") },
            text = { Text("Remove \"${bookmark.title}\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            db.bookmarkDao().delete(bookmark)
                            selectedForDelete = null
                        }
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedForDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpeedDialItem(
    bookmark: BookmarkEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val initial = bookmark.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "•"

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(com.yilai.stuff.core.StuffRadii.smallShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = bookmark.title,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
