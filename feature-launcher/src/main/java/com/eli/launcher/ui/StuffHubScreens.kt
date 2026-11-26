package com.eli.launcher.ui

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffMotion
import com.yilai.stuff.core.StuffSurfacePalette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.launcher.LauncherViewModel
import com.eli.launcher.data.IconShape
import com.eli.launcher.ui.shapes.getIconShape
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffOtaRelease
import com.yilai.stuff.core.StuffOtaUpdater
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.StuffThemeMode
import kotlinx.coroutines.launch

private data class OnboardingGroup(
    val title: String,
    val subtitle: String,
    val permissions: List<String>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StuffOnboardingScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    var refreshTick by remember { mutableStateOf(0) }

    val groups = remember {
        listOf(
            OnboardingGroup(
                title = "Notifications",
                subtitle = "Alarms, timers, run tracking, and background status",
                permissions = StuffPermissionGroup.NOTIFICATIONS.androidPermissions
            ),
            OnboardingGroup(
                title = "Camera, Microphone & Media",
                subtitle = "Camera, Photos, Files, and voice input in ShallowSeek",
                permissions = StuffPermissionGroup.CAMERA.androidPermissions +
                    StuffPermissionGroup.MICROPHONE.androidPermissions +
                    StuffPermissionGroup.MEDIA.androidPermissions
            ),
            OnboardingGroup(
                title = "Location, Nearby & Activity",
                subtitle = "GPS tracking in Pao, Wi-Fi Hotspot, BLE peers, and Revenge",
                permissions = StuffPermissionGroup.LOCATION.androidPermissions +
                    StuffPermissionGroup.NEARBY_BLUETOOTH.androidPermissions +
                    StuffPermissionGroup.ACTIVITY_RECOGNITION.androidPermissions
            ),
            OnboardingGroup(
                title = "Contacts, Calendar & Phone/SMS",
                subtitle = "Optional — used by ShallowSeek AI tools and Worker",
                permissions = StuffPermissionGroup.CONTACTS_CALENDAR.androidPermissions +
                    StuffPermissionGroup.PHONE_SMS.androidPermissions
            )
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Welcome to Stuff",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Grant Android permissions once here (all optional). Individual mini-apps will still ask you inside Stuff before using any permission.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(groups) { group ->
                    val allGranted = remember(refreshTick) {
                        group.permissions.all { StuffPermissionBroker.isOsGranted(context, it) }
                    }
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(group.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(group.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(12.dp))
                            if (allGranted) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Granted", tint = MaterialTheme.colorScheme.primary)
                            } else {
                                OutlinedButton(
                                    onClick = { permLauncher.launch(group.permissions.toTypedArray()) },
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text("Grant")
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Special System Access (Optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Used by Files (All Files), AppStore (Install APKs), Screen Time (Usage Stats), and The Keyboard (IME).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            )
                                        }
                                    }
                                ) {
                                    Text(if (Environment.isExternalStorageManager()) "Files ✓" else "All Files")
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                                    }
                                ) {
                                    Text("Usage Stats")
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                                    }
                                ) {
                                    Text("Keyboard")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        StuffHubPrefs.setOnboardingDone(context, true)
                        onComplete()
                    }
                ) {
                    Text("Skip for now")
                }
                Button(
                    onClick = {
                        StuffHubPrefs.setOnboardingDone(context, true)
                        onComplete()
                    },
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Enter Stuff")
                }
            }
        }
    }
}

private enum class SettingsSection(val title: String) {
    MAIN("Settings"),
    APPEARANCE("Appearance & wallpaper"),
    HOME_DOCK("Home, dock & widgets"),
    UPDATES("Software updates"),
    APPS_ISOLATION("Apps & process isolation"),
    PERMISSIONS("Permissions & services"),
    CLEANUP("Storage & cleanup"),
    ABOUT("About Stuff")
}

private data class SettingsCategoryEntry(
    val section: SettingsSection,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badgeColor: Color,
    val keywords: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StuffHubSettingsScreen(
    viewModel: LauncherViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hubState by StuffHubPrefs.stateFlow.collectAsState()
    val launcherSettings by viewModel.settings.collectAsState()
    val allApps by viewModel.allApps.collectAsState()
    val dockApps by viewModel.dockApps.collectAsState()
    val allMiniApps = remember { MiniAppRegistry.allApps }

    var activeSectionName by rememberSaveable { mutableStateOf(SettingsSection.MAIN.name) }
    val activeSection = remember(activeSectionName) {
        runCatching { SettingsSection.valueOf(activeSectionName) }.getOrDefault(SettingsSection.MAIN)
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var appFilterQuery by rememberSaveable { mutableStateOf("") }

    var expandedPermAppId by remember { mutableStateOf<String?>(null) }
    var otaStatus by remember { mutableStateOf<String?>(null) }
    var availableRelease by remember { mutableStateOf<StuffOtaRelease?>(null) }
    var checkingOta by remember { mutableStateOf(false) }
    var editingOtaUrl by remember(hubState.otaBaseUrl) { mutableStateOf(hubState.otaBaseUrl) }

    val packageInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = packageInfo?.versionName ?: "1.4.2"
    val versionCode = packageInfo?.longVersionCode?.toInt() ?: 10

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.savePickedWallpaper(it)
            Toast.makeText(context, "Wallpaper updated", Toast.LENGTH_SHORT).show()
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = viewModel.settingsScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.settingsScrollOffset
    )
    LaunchedEffect(listState, activeSection) {
        if (activeSection == SettingsSection.MAIN) {
            androidx.compose.runtime.snapshotFlow {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }.collect { (idx, offset) ->
                viewModel.updateSettingsScrollPosition(idx, offset)
            }
        }
    }

    BackHandler(enabled = activeSection != SettingsSection.MAIN) {
        activeSectionName = SettingsSection.MAIN.name
    }

    val enabledWidgetsCount = listOf(
        launcherSettings.showWeatherWidget,
        launcherSettings.showMusicWidget,
        launcherSettings.showCalendarWidget,
        launcherSettings.showNotesWidget
    ).count { it }

    val themeSummary = hubState.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }
    val allEntries = remember(
        themeSummary,
        launcherSettings.iconShape,
        launcherSettings.wallpaperUri,
        launcherSettings.showDock,
        dockApps.size,
        enabledWidgetsCount,
        availableRelease,
        versionName,
        hubState.isolatedAppIds.size,
        allMiniApps.size
    ) {
        listOf(
            SettingsCategoryEntry(
                section = SettingsSection.APPEARANCE,
                title = "Appearance & wallpaper",
                subtitle = "$themeSummary mode • ${launcherSettings.iconShape.name.lowercase()} icons" +
                    if (launcherSettings.wallpaperUri != null) " • Wallpaper set" else "",
                icon = Icons.Rounded.Palette,
                badgeColor = Color(0xFF00897B),
                keywords = "theme dark light system dynamic colour color wallpaper icon shape squircle"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.HOME_DOCK,
                title = "Home, dock & widgets",
                subtitle = "${if (launcherSettings.showDock) "Dock on (${dockApps.size}/5)" else "Dock hidden"} • $enabledWidgetsCount/4 bottom widgets",
                icon = Icons.Rounded.Home,
                badgeColor = Color(0xFF1E88E5),
                keywords = "home dock bottom widgets weather music calendar notes refresh"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.UPDATES,
                title = "Software updates",
                subtitle = availableRelease?.let { "Update v${it.versionName} ready to install" }
                    ?: "Installed v$versionName • Check for OTA updates",
                icon = Icons.Rounded.SystemUpdate,
                badgeColor = Color(0xFF43A047),
                keywords = "updates ota download zip version server url release changelog"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.APPS_ISOLATION,
                title = "Apps & process isolation",
                subtitle = "${hubState.isolatedAppIds.size} isolated • ${allMiniApps.size - 1} mini-apps",
                icon = Icons.Rounded.Apps,
                badgeColor = Color(0xFF5E35B1),
                keywords = "apps process isolation iso crash sandbox memory"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.PERMISSIONS,
                title = "Permissions & services",
                subtitle = "Mini-app broker, accessibility, keyboard & notifications",
                icon = Icons.Rounded.Shield,
                badgeColor = Color(0xFFFB8C00),
                keywords = "permissions broker accessibility usage keyboard notifications app info"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.CLEANUP,
                title = "Storage & cleanup",
                subtitle = "Remove legacy standalone app duplicates",
                icon = Icons.Rounded.CleaningServices,
                badgeColor = Color(0xFFE53935),
                keywords = "cleanup legacy standalone apps uninstall duplicates"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.ABOUT,
                title = "About Stuff",
                subtitle = "Stuff v$versionName (Build $versionCode)",
                icon = Icons.Rounded.Info,
                badgeColor = Color(0xFF546E7A),
                keywords = "about version build github repository miniapps"
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(activeSection.title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (activeSection == SettingsSection.MAIN) onBack()
                        else activeSectionName = SettingsSection.MAIN.name
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
        ) {
            if (activeSection == SettingsSection.MAIN) {
                val q = searchQuery.trim()
                val visibleEntries = if (q.isBlank()) {
                    allEntries
                } else {
                    allEntries.filter {
                        it.title.contains(q, ignoreCase = true) ||
                            it.subtitle.contains(q, ignoreCase = true) ||
                            it.keywords.contains(q, ignoreCase = true)
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 74.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (q.isNotBlank()) {
                            if (visibleEntries.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "No matching settings",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                item {
                                    SettingsGroupCard(
                                        entries = visibleEntries,
                                        onSelect = { activeSectionName = it.name }
                                    )
                                }
                            }
                        } else {
                            item {
                                SettingsGroupHeader("Personalisation")
                                SettingsGroupCard(
                                    entries = visibleEntries.filter {
                                        it.section == SettingsSection.APPEARANCE ||
                                            it.section == SettingsSection.HOME_DOCK
                                    },
                                    onSelect = { activeSectionName = it.name }
                                )
                            }
                            item {
                                SettingsGroupHeader("Apps & System")
                                SettingsGroupCard(
                                    entries = visibleEntries.filter {
                                        it.section == SettingsSection.UPDATES ||
                                            it.section == SettingsSection.APPS_ISOLATION ||
                                            it.section == SettingsSection.PERMISSIONS
                                    },
                                    onSelect = { activeSectionName = it.name }
                                )
                            }
                            item {
                                SettingsGroupHeader("Device & Support")
                                SettingsGroupCard(
                                    entries = visibleEntries.filter {
                                        it.section == SettingsSection.CLEANUP ||
                                            it.section == SettingsSection.ABOUT
                                    },
                                    onSelect = { activeSectionName = it.name }
                                )
                            }
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }

                    StuffFloatingSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search settings",
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            } else {
                when (activeSection) {
                    SettingsSection.APPEARANCE -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Text("Theme Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        val modes = StuffThemeMode.entries
                                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                            modes.forEachIndexed { idx, mode ->
                                                SegmentedButton(
                                                    selected = hubState.themeMode == mode,
                                                    onClick = { StuffHubPrefs.setTheme(context, mode, hubState.dynamicColor) },
                                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                                                ) {
                                                    Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Material You Dynamic Colour", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Sync wallpaper accent across mini-apps",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = hubState.dynamicColor,
                                                onCheckedChange = { StuffHubPrefs.setTheme(context, hubState.themeMode, it) }
                                            )
                                        }

                                        HorizontalDivider()

                                        Text("Surface Palette", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StuffSurfacePalette.entries.forEach { palette ->
                                                FilterChip(
                                                    selected = hubState.surfacePalette == palette,
                                                    onClick = { StuffHubPrefs.setSurfacePalette(context, palette) },
                                                    label = { Text(palette.label) },
                                                    shape = CircleShape
                                                )
                                            }
                                        }

                                        HorizontalDivider()

                                        Text("Liquid Glass", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Darkness", style = MaterialTheme.typography.bodySmall)
                                                Text("${(hubState.glassDarkness * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                            }
                                            Slider(
                                                value = hubState.glassDarkness,
                                                onValueChange = { StuffHubPrefs.setGlass(context, it, hubState.glassBlurDp) },
                                                valueRange = 0.15f..0.90f
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Blur", style = MaterialTheme.typography.bodySmall)
                                                Text("${hubState.glassBlurDp.toInt()} dp", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                            }
                                            Slider(
                                                value = hubState.glassBlurDp,
                                                onValueChange = { StuffHubPrefs.setGlass(context, hubState.glassDarkness, it) },
                                                valueRange = 0f..28f
                                            )
                                        }
                                        StuffLiquidGlassSurface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = CircleShape
                                        ) {
                                            Text(
                                                "Liquid Glass bar preview",
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                            )
                                        }

                                        HorizontalDivider()

                                        Text("Icon Shape", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            items(IconShape.entries) { shape ->
                                                val isSelected = launcherSettings.iconShape == shape
                                                Box(
                                                    modifier = Modifier
                                                        .size(56.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                                            else Color.Transparent
                                                        )
                                                        .clickable { viewModel.updateIconShape(shape) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(38.dp)
                                                            .clip(getIconShape(shape))
                                                            .background(
                                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                                else MaterialTheme.colorScheme.outline
                                                            )
                                                    )
                                                }
                                            }
                                        }

                                        HorizontalDivider()

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Home Wallpaper", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    if (launcherSettings.wallpaperUri != null) "Custom wallpaper active" else "Using theme background",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (launcherSettings.wallpaperUri != null) {
                                                    TextButton(onClick = { viewModel.updateWallpaper(null) }) {
                                                        Text("Reset", color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                                OutlinedButton(onClick = { photoPickerLauncher.launch(arrayOf("image/*")) }) {
                                                    Text("Pick")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.HOME_DOCK -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Show Bottom Dock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Turn off to remove the dock bar from the home screen",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = launcherSettings.showDock,
                                                onCheckedChange = { viewModel.setShowDock(it) }
                                            )
                                        }

                                        if (launcherSettings.showDock) {
                                            HorizontalDivider()
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "Dock Apps (${dockApps.size}/5)",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                TextButton(onClick = { viewModel.resetDockToDefault() }) {
                                                    Text("Reset Default")
                                                }
                                            }
                                            val currentDockIds = dockApps.map { it.appId }
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                allApps.forEach { app ->
                                                    val inDock = app.appId in currentDockIds
                                                    FilterChip(
                                                        selected = inDock,
                                                        onClick = {
                                                            val next = currentDockIds.toMutableList()
                                                            if (inDock) {
                                                                next.remove(app.appId)
                                                                viewModel.updateDockApps(next)
                                                            } else if (next.size < 5) {
                                                                next.add(app.appId)
                                                                viewModel.updateDockApps(next)
                                                            } else {
                                                                Toast.makeText(context, "Dock holds up to 5 apps", Toast.LENGTH_SHORT).show()
                                                            }
                                                        },
                                                        label = { Text(app.label) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionHeader("Dynamic Bottom Widgets")
                                Spacer(Modifier.height(8.dp))
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        WidgetToggleRow(
                                            title = "Weather Widget",
                                            subtitle = "Live local temperature and conditions",
                                            checked = launcherSettings.showWeatherWidget,
                                            onCheckedChange = { viewModel.setWidgetVisibility("weather", it) }
                                        )
                                        HorizontalDivider()
                                        WidgetToggleRow(
                                            title = "Music Widget",
                                            subtitle = "Now playing title with inline play/pause & skip",
                                            checked = launcherSettings.showMusicWidget,
                                            onCheckedChange = { viewModel.setWidgetVisibility("music", it) }
                                        )
                                        HorizontalDivider()
                                        WidgetToggleRow(
                                            title = "Calendar Widget",
                                            subtitle = "Next upcoming event across your calendars",
                                            checked = launcherSettings.showCalendarWidget,
                                            onCheckedChange = { viewModel.setWidgetVisibility("calendar", it) }
                                        )
                                        HorizontalDivider()
                                        WidgetToggleRow(
                                            title = "Notes Widget",
                                            subtitle = "Latest pinned or edited note snippet",
                                            checked = launcherSettings.showNotesWidget,
                                            onCheckedChange = { viewModel.setWidgetVisibility("notes", it) }
                                        )
                                        HorizontalDivider()
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.refreshLiveCards(forceWeather = true)
                                                Toast.makeText(context, "Refreshing bottom widgets…", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Text("Refresh Widgets Now")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.UPDATES -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(10.dp))
                                            Column {
                                                Text("Stuff Software Updates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    "Installed: v$versionName (Build $versionCode)",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        otaStatus?.let {
                                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                        }

                                        availableRelease?.let { rel ->
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(
                                                        "Update v${rel.versionName} (Build ${rel.versionCode})",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    if (rel.changelog.isNotBlank()) {
                                                        Text(rel.changelog, style = MaterialTheme.typography.bodySmall)
                                                    }
                                                }
                                            }
                                        }

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                enabled = !checkingOta,
                                                onClick = {
                                                    checkingOta = true
                                                    otaStatus = "Checking ${hubState.otaBaseUrl}…"
                                                    scope.launch {
                                                        val res = StuffOtaUpdater.checkForUpdate(context)
                                                        checkingOta = false
                                                        res.onSuccess { rel ->
                                                            availableRelease = rel
                                                            otaStatus = if (rel != null) {
                                                                "Update v${rel.versionName} available!"
                                                            } else {
                                                                "Your Stuff build (v$versionName) is up to date."
                                                            }
                                                        }.onFailure { err ->
                                                            otaStatus = "Check failed: ${err.message}"
                                                        }
                                                    }
                                                }
                                            ) {
                                                Text("Check for Updates")
                                            }
                                            availableRelease?.let { rel ->
                                                Button(
                                                    onClick = {
                                                        otaStatus = "Downloading & extracting v${rel.versionName}…"
                                                        scope.launch {
                                                            StuffOtaUpdater.downloadAndInstall(context, rel)
                                                                .onSuccess { otaStatus = "Installer ready for v${rel.versionName}." }
                                                                .onFailure {
                                                                    otaStatus = "Install failed: ${it.message}"
                                                                    Toast.makeText(context, "Install failed: ${it.message}", Toast.LENGTH_LONG).show()
                                                                }
                                                        }
                                                    }
                                                ) {
                                                    Text("Download & Install v${rel.versionName}")
                                                }
                                            }
                                        }

                                        HorizontalDivider()

                                        Text("OTA Update Server", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        OutlinedTextField(
                                            value = editingOtaUrl,
                                            onValueChange = { editingOtaUrl = it },
                                            label = { Text("Server URL") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    StuffHubPrefs.setOtaBaseUrl(context, editingOtaUrl)
                                                    Toast.makeText(context, "OTA server URL saved", Toast.LENGTH_SHORT).show()
                                                }
                                            ) {
                                                Text("Save URL")
                                            }
                                            TextButton(
                                                onClick = {
                                                    val defUrl = "https://ota-wogongzuo.cloud.run"
                                                    editingOtaUrl = defUrl
                                                    StuffHubPrefs.setOtaBaseUrl(context, defUrl)
                                                }
                                            ) {
                                                Text("Reset Default")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.APPS_ISOLATION -> {
                        val filteredApps = remember(allMiniApps, appFilterQuery) {
                            val q = appFilterQuery.trim()
                            allMiniApps.filter { it.id != "settings" }.filter { app ->
                                q.isBlank() || app.name.contains(q, ignoreCase = true) || app.id.contains(q, ignoreCase = true)
                            }
                        }
                        Column(Modifier.fillMaxSize()) {
                            OutlinedTextField(
                                value = appFilterQuery,
                                onValueChange = { appFilterQuery = it },
                                placeholder = { Text("Search mini-apps…") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (appFilterQuery.isNotEmpty()) {
                                        IconButton(onClick = { appFilterQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item {
                                    Text(
                                        "Isolated mini-apps run in their own :iso_<app> process so native crashes or OOMs won't affect other windows.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                items(filteredApps, key = { "iso_${it.id}" }) { app ->
                                    val isIso = app.id in hubState.isolatedAppIds
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(app.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                                Text(
                                                    text = if (isIso) "Isolated (:iso_${app.id})" else "Shared main process",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = isIso,
                                                onCheckedChange = { enabled ->
                                                    MiniAppWindowLauncher.closeMiniAppTask(context, app.id)
                                                    StuffHubPrefs.setIsolated(context, app.id, enabled)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.PERMISSIONS -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                SettingsSectionHeader("System Services Shortcuts")
                                Spacer(Modifier.height(8.dp))
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            "Quick links to Android system settings for Stuff's bundled services.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } }) {
                                                Text("Keyboard")
                                            }
                                            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }) {
                                                Text("Accessibility")
                                            }
                                            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }) {
                                                Text("Usage Stats")
                                            }
                                            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }) {
                                                Text("Notifications")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                        )
                                                    }
                                                }
                                            ) {
                                                Text("OS App Info")
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionHeader("Mini-App Permissions")
                            }

                            items(allMiniApps.filter { it.permissionGroups.isNotEmpty() }, key = { "perm_${it.id}" }) { app ->
                                val expanded = expandedPermAppId == app.id
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { expandedPermAppId = if (expanded) null else app.id }
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(app.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                            Icon(
                                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null
                                            )
                                        }
                                        if (expanded) {
                                            Column(
                                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                app.permissionGroups.forEachIndexed { index, group ->
                                                    if (index > 0) HorizontalDivider()
                                                    val decision = hubState.permissionDecisions[app.id]?.get(group.id)
                                                        ?: InternalPermissionDecision.UNSET
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(group.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            listOf(
                                                                InternalPermissionDecision.ALLOW to "Allow",
                                                                InternalPermissionDecision.UNSET to "Ask",
                                                                InternalPermissionDecision.DENY to "Deny"
                                                            ).forEach { (d, lbl) ->
                                                                FilterChip(
                                                                    selected = decision == d,
                                                                    onClick = { StuffHubPrefs.setPermissionDecision(context, app.id, group, d) },
                                                                    label = { Text(lbl) }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.CLEANUP -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            item {
                                LegacyStandaloneCleanupCard()
                            }
                        }
                    }

                    SettingsSection.ABOUT -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        AboutRow("App Name", "Stuff")
                                        HorizontalDivider()
                                        AboutRow("Package", context.packageName)
                                        HorizontalDivider()
                                        AboutRow("Version", "v$versionName (Build $versionCode)")
                                        HorizontalDivider()
                                        AboutRow("Bundled Mini-Apps", "${allMiniApps.size}")
                                        HorizontalDivider()
                                        AboutRow("OTA Host", hubState.otaBaseUrl)
                                        HorizontalDivider()
                                        AboutRow("Source Repo", "github.com/itselii938/stuff")
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.MAIN -> Unit
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsGroupCard(
    entries: List<SettingsCategoryEntry>,
    onSelect: (SettingsSection) -> Unit
) {
    if (entries.isEmpty()) return
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth()) {
            entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(entry.section) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = entry.badgeColor.copy(alpha = 0.16f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                tint = entry.badgeColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            entry.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

private val LEGACY_STANDALONE_PACKAGES = listOf(
    "com.yilai.ai" to "ShallowSeek",
    "com.yilai.ai.worker" to "Worker",
    "com.yilai.appstore" to "App Store (Standalone)",
    "com.yilai.calculator" to "Calculator",
    "com.yilai.camera" to "Camera",
    "com.yilai.che1" to "车",
    "com.yilai.clock" to "Clock",
    "com.yilai.fanyi" to "Translate",
    "com.yilai.files" to "Files",
    "com.yilai.hotspot" to "Hotspot",
    "com.yilai.keyboard" to "The Keyboard",
    "com.yilai.lan" to "Lan Browser",
    "com.yilai.launcher" to "Launcher",
    "com.yilai.pao" to "跑",
    "com.yilai.particles" to "Particles",
    "com.yilai.photos" to "Photos",
    "com.yilai.revenge" to "Revenge",
    "com.yilai.screentime" to "Screen Time",
    "com.yilai.towerdefense" to "TD",
    "com.yilai.towerdefense2" to "TD2"
)

@Composable
private fun LegacyStandaloneCleanupCard() {
    val context = LocalContext.current
    var installedLegacy by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        val pm = context.packageManager
        installedLegacy = LEGACY_STANDALONE_PACKAGES.filter { (pkg, _) ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Old Standalone Apps", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { refreshTick++ }) { Text("Refresh") }
            }
            if (installedLegacy.isEmpty()) {
                Text(
                    "No duplicate standalone apps found on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Uninstall legacy standalone apps so Stuff is the single copy on your phone:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                installedLegacy.forEach { (pkg, name) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        ) {
                            Text("Uninstall")
                        }
                    }
                }
            }
        }
    }
}
