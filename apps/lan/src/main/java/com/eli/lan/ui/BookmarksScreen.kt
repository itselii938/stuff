package com.eli.lan.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.entities.BookmarkEntity
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    onBack: () -> Unit,
    onNavigateToUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val db = remember { LanDatabase.getDatabase(context) }
    val bookmarkDao = db.bookmarkDao()

    var searchQuery by remember { mutableStateOf("") }
    val bookmarks by if (searchQuery.isBlank()) {
        bookmarkDao.getAllBookmarks().collectAsState(initial = emptyList())
    } else {
        bookmarkDao.searchBookmarks(searchQuery).collectAsState(initial = emptyList())
    }

    var showAddDialog by remember { mutableStateOf(false) }

    StuffMiniAppScreen(
        title = "Bookmarks",
        subtitle = if (bookmarks.isEmpty()) "Nothing saved" else "${bookmarks.size} saved",
        onBack = onBack,
        search = StuffSearchSpec(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = "Search bookmarks"
        ),
        actions = {
            com.yilai.stuff.core.StuffGlassIconButton(
                icon = Icons.Default.Add,
                contentDescription = "Add bookmark",
                onClick = { showAddDialog = true }
            )
        },
        state = if (bookmarks.isEmpty()) {
            StuffScreenState.Empty(
                glyph = Icons.Default.Bookmark,
                message = if (searchQuery.isBlank()) "No bookmarks" else "No matching bookmarks"
            )
        } else {
            StuffScreenState.Ready
        }
    ) {
        items(bookmarks, key = { it.id }) { bookmark ->
            StuffListRow(
                title = bookmark.title,
                subtitle = bookmark.url,
                leading = {
                    Icon(
                        imageVector = if (bookmark.isSpeedDial) Icons.Default.Star else Icons.Default.Bookmark,
                        contentDescription = null,
                        tint = if (bookmark.isSpeedDial) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                },
                trailing = {
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.Default.Delete,
                        contentDescription = "Delete",
                        onClick = {
                            coroutineScope.launch {
                                bookmarkDao.delete(bookmark)
                            }
                        }
                    )
                },
                onClick = { onNavigateToUrl(bookmark.url) }
            )
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var isSpeedDial by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Bookmark") },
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isSpeedDial,
                            onCheckedChange = { isSpeedDial = it }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add to Favourites / Speed Dial")
                    }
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
                                bookmarkDao.insert(
                                    BookmarkEntity(
                                        title = title.ifBlank { formatted },
                                        url = formatted,
                                        isSpeedDial = isSpeedDial
                                    )
                                )
                                showAddDialog = false
                            }
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
