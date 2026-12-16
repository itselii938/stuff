package com.eli.lan.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.lan.models.TabModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabSwitcherScreen(
    tabViewModel: TabViewModel,
    onBack: () -> Unit
) {
    var isIncognitoMode by remember { mutableStateOf(false) }
    var showCloseAllDialog by remember { mutableStateOf(false) }

    val allTabs = tabViewModel.tabs
    val filteredTabs = allTabs.filter { it.isIncognito == isIncognitoMode }
    val currentTab = tabViewModel.currentTab

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = "Tabs",
                    onBack = onBack,
                    actions = {
                        if (filteredTabs.isNotEmpty()) {
                            com.yilai.stuff.core.StuffGlassIconButton(
                                icon = Icons.Rounded.DeleteSweep,
                                contentDescription = "Close all tabs",
                                onClick = { showCloseAllDialog = true }
                            )
                        }
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.yilai.stuff.core.StuffFloatingPillRow {
                        val normalCount = allTabs.count { !it.isIncognito }
                        val incognitoCount = allTabs.count { it.isIncognito }
                        com.yilai.stuff.core.StuffGlassSegmentTab(
                            label = "Tabs ($normalCount)",
                            selected = !isIncognitoMode,
                            onClick = { isIncognitoMode = false }
                        )
                        com.yilai.stuff.core.StuffGlassSegmentTab(
                            label = "Private ($incognitoCount)",
                            selected = isIncognitoMode,
                            onClick = { isIncognitoMode = true }
                        )
                    }
                }
            }

            com.yilai.stuff.core.StuffGlassFab(
                icon = Icons.Rounded.Add,
                contentDescription = if (isIncognitoMode) "New private tab" else "New tab",
                label = if (isIncognitoMode) "New private tab" else "New tab",
                onClick = {
                    tabViewModel.addNewTab("lan://home", isIncognito = isIncognitoMode)
                    onBack()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp)
            )
        }
    ) { sourceModifier ->
        if (filteredTabs.isEmpty()) {
            com.yilai.stuff.kit.StuffStateView(
                state = com.yilai.stuff.kit.StuffScreenState.Empty(
                    glyph = Icons.Rounded.Add,
                    message = if (isIncognitoMode) "No private tabs open." else "No tabs open."
                ),
                modifier = sourceModifier.fillMaxSize()
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = sourceModifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset + 116.dp,
                    bottom = bottomInset + 96.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(filteredTabs, key = { _, tab -> tab.id }) { _, tab ->
                    val globalIndex = allTabs.indexOf(tab)
                    TabCard(
                        tab = tab,
                        isSelected = tab.id == currentTab?.id,
                        tabViewModel = tabViewModel,
                        onClick = {
                            if (globalIndex != -1) {
                                tabViewModel.selectTab(globalIndex)
                                onBack()
                            }
                        },
                        onClose = {
                            if (globalIndex != -1) {
                                tabViewModel.closeTab(globalIndex)
                            }
                        }
                    )
                }
            }
        }
    }
    if (showCloseAllDialog) {
        AlertDialog(
            onDismissRequest = { showCloseAllDialog = false },
            title = { Text("Close all tabs?") },
            text = {
                Text(
                    if (isIncognitoMode) "All private tabs will be closed."
                    else "All open tabs will be closed."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCloseAllDialog = false
                    tabViewModel.closeAllTabs(incognitoOnly = isIncognitoMode)
                }) {
                    Text("Close all", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloseAllDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun TabCard(
    tab: TabModel,
    isSelected: Boolean,
    tabViewModel: TabViewModel,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    var thumbnail by remember(tab.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(tab.id) {
        val bmp = withContext(Dispatchers.IO) {
            tabViewModel.sessionStorage.getThumbnail(tab.id)
        }
        thumbnail = bmp
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clickable { onClick() },
        shape = com.yilai.stuff.core.StuffRadii.mediumShape,
        border = if (isSelected) CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            width = 3.dp
        ) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Tab Header (Favicon + Title + Close Button)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tab.favicon != null) {
                    Image(
                        bitmap = tab.favicon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(com.yilai.stuff.core.StuffRadii.smallShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                } else if (tab.isIncognito) {
                    Icon(
                        Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Text(
                    text = if (tab.url == "lan://home" || tab.url.isBlank()) "Start page" else tab.title.ifBlank { tab.url },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close tab",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Tab Preview
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .clip(com.yilai.stuff.core.StuffRadii.smallShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail!!.asImageBitmap(),
                        contentDescription = "Tab preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = if (tab.url == "lan://home" || tab.url.isBlank()) "Start page" else tab.url.take(30),
                            fontSize = if (tab.url == "lan://home") 36.sp else 12.sp,
                            fontWeight = FontWeight.Light,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
