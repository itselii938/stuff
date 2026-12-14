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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.VisibilityOff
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

    val allTabs = tabViewModel.tabs
    val filteredTabs = allTabs.filter { it.isIncognito == isIncognitoMode }
    val currentTab = tabViewModel.currentTab

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.yilai.stuff.core.StuffGlassIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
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
                Spacer(Modifier.weight(1f))
                if (filteredTabs.isNotEmpty()) {
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.Default.DeleteSweep,
                        contentDescription = "Close all tabs",
                        onClick = { tabViewModel.closeAllTabs(incognitoOnly = isIncognitoMode) }
                    )
                }
            }

            com.yilai.stuff.core.StuffGlassFab(
                icon = Icons.Default.Add,
                contentDescription = if (isIncognitoMode) "New Private Tab" else "New Tab",
                label = if (isIncognitoMode) "New Private Tab" else "New Tab",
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
            Box(
                modifier = sourceModifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isIncognitoMode) "No private tabs open" else "No tabs open",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = sourceModifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset + 68.dp,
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
        shape = RoundedCornerShape(16.dp),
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
                            .clip(RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                } else if (tab.isIncognito) {
                    Icon(
                        Icons.Default.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Text(
                    text = if (tab.url == "lan://home" || tab.url.isBlank()) "Start Page" else tab.title.ifBlank { tab.url },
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
                        Icons.Default.Close,
                        contentDescription = "Close Tab",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Tab Preview
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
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
                            text = if (tab.url == "lan://home" || tab.url.isBlank()) "览" else tab.url.take(30),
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
