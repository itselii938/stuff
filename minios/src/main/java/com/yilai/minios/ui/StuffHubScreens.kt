package com.yilai.minios.ui

import android.app.usage.StorageStatsManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffMotion
import com.yilai.stuff.core.StuffSurfacePalette
import com.yilai.stuff.core.StuffAccent
import com.yilai.stuff.core.stuffColorScheme
import com.yilai.stuff.core.launchFilePicker
import android.content.Context
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.minios.LauncherViewModel
import com.yilai.minios.data.IconShape
import com.yilai.minios.ui.shapes.getIconShape
import com.yilai.minios.ui.components.AppIcon
import androidx.compose.ui.res.painterResource
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.MiniAppController
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.StuffThemeMode
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) "%.1f MB".format(mb) else "${bytes / 1024} KB"
}

private data class OnboardingGroup(
    val title: String,
    val subtitle: String,
    val permissions: List<String>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StuffOnboardingScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableStateOf(0) }
    var telemetryOptIn by remember {
        mutableStateOf(com.yilai.stuff.core.StuffChannels.current.isUsageOptedIn(context))
    }

    val groups = remember {
        listOf(
            OnboardingGroup(
                title = "Notifications",
                subtitle = "Alarms, timers, run tracking, and background status",
                permissions = StuffPermissionGroup.NOTIFICATIONS.androidPermissions
            ),
            OnboardingGroup(
                title = "Camera, Microphone & Media",
                subtitle = "Camera, Photos, Files, and voice input in ShallowFind",
                permissions = StuffPermissionGroup.CAMERA.androidPermissions +
                    StuffPermissionGroup.MICROPHONE.androidPermissions +
                    StuffPermissionGroup.MEDIA.androidPermissions
            ),
            OnboardingGroup(
                title = "Location, Nearby & Activity",
                subtitle = "GPS tracking in Pao, Wi-Fi Hotspot, and BLE peers",
                permissions = StuffPermissionGroup.LOCATION.androidPermissions +
                    StuffPermissionGroup.NEARBY_BLUETOOTH.androidPermissions +
                    StuffPermissionGroup.ACTIVITY_RECOGNITION.androidPermissions
            ),
            OnboardingGroup(
                title = "Contacts, Calendar & Phone/SMS",
                subtitle = "Optional, used by ShallowFind AI tools",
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                text = "Welcome to ${com.yilai.stuff.core.StuffChannels.current.appLabel}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "All optional.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 140.dp),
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
                                    if (Environment.isExternalStorageManager()) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Files")
                                    } else {
                                        Text("All Files")
                                    }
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

                item {
                    RestoreCard(
                        title = "Restore from a backup",
                        body = "From another phone or an older backup.",
                    )
                }

                if (com.yilai.stuff.core.StuffChannels.current.reportsUsage) {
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
                                Text("Usage insights", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Weekly summary of opens and crashes. Anonymous.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (telemetryOptIn) {
                                        Button(onClick = { telemetryOptIn = true }, shape = RoundedCornerShape(20.dp)) {
                                            Text("Share anonymously", fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        OutlinedButton(onClick = { telemetryOptIn = true }, shape = RoundedCornerShape(20.dp)) {
                                            Text("Share anonymously", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    if (!telemetryOptIn) {
                                        Button(onClick = { telemetryOptIn = false }, shape = RoundedCornerShape(20.dp)) {
                                            Text("Keep local", fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        OutlinedButton(onClick = { telemetryOptIn = false }, shape = RoundedCornerShape(20.dp)) {
                                            Text("Keep local")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floats over the list instead of sitting on a bar at the bottom.
        Button(
            onClick = {
                val versionName = runCatching {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                }.getOrDefault("")
                val minor = com.yilai.stuff.core.StuffVersionUtil.minorKey(versionName)
                if (minor.isNotBlank()) {
                    StuffHubPrefs.setLastSeenMinor(context, minor)
                }
                StuffHubPrefs.setOnboardingDone(context, true)
                com.yilai.stuff.core.StuffChannels.current.setUsageOptedIn(context, telemetryOptIn)
                onComplete()
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .fillMaxWidth()
                .height(56.dp)
                .shadow(elevation = 24.dp, shape = RoundedCornerShape(28.dp), clip = false),
            shape = RoundedCornerShape(28.dp)
        ) {
            Text(
                "Enter ${com.yilai.stuff.core.StuffChannels.current.appLabel}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        }
    }
}

private enum class SettingsSection(val title: String) {
    MAIN("Settings"),
    ACCOUNT("Stuff account"),
    PROFILES("Profiles"),
    APPEARANCE("Appearance"),
    HOME_DOCK("Home & search"),
    SEARCH_SETTINGS("Search settings"),
    AI_FEATURES("AI features"),
    UPDATES("Software update"),
    APPS_ISOLATION("Apps & process isolation"),
    PERMISSIONS("Stuff permissions"),
    CLEANUP("Storage"),
    PRIVACY("Privacy policy"),
    ABOUT("About Stuff"),
    DEVELOPER("Developer options"),
    SUPERHUB("SuperHub"),
    CONNECTIONS("Connections")
}

internal data class StuffSettingsSearchEntry(
    val sectionName: String,
    val title: String,
    val keywords: String
)

private val searchableSettingsCatalog = listOf(
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.ACCOUNT.name,
        title = "Stuff account",
        keywords = "account sign in profile name contact card password biometrics ai features"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.PROFILES.name,
        title = "Profiles",
        keywords = "profiles users admin standard guest switch lock log out pin inactivity timeout device shared"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.APPEARANCE.name,
        title = "Appearance & wallpaper",
        keywords = "appearance theme mode system light dark material you dynamic colour wallpaper accent palette icon shape liquid glass blur"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.CONNECTIONS.name,
        title = "Connections",
        keywords = "connections hotspot wifi wi-fi bluetooth proxy sharing internet androidshare"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.SUPERHUB.name,
        title = "SuperHub",
        keywords = "superhub edge tray staging handle left right side floating"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.HOME_DOCK.name,
        title = "Home & search",
        keywords = "home dock search widgets grid columns rows icon size"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.SEARCH_SETTINGS.name,
        title = "Search settings",
        keywords = "search settings order arrange reorder apps files superhub"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.AI_FEATURES.name,
        title = "AI features",
        keywords = "ai features shallowfind quota usage hourly weekly limit miniapp"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.UPDATES.name,
        title = "Software update",
        keywords = "software updates beta ota auto update download version changelog"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.PERMISSIONS.name,
        title = "Stuff permissions",
        keywords = "stuff permissions broker accessibility keyboard notifications"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.CLEANUP.name,
        title = "Storage",
        keywords = "storage mini apps size cache permissions enable disable backup restore export import json file"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.PRIVACY.name,
        title = "Privacy policy",
        keywords = "privacy policy data local telemetry"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.ABOUT.name,
        title = "About Stuff",
        keywords = "about version build github"
    ),
    StuffSettingsSearchEntry(
        sectionName = SettingsSection.ABOUT.name,
        title = "Stuff manual",
        keywords = "manual guide help docs handbook instructions how to"
    )
)

internal fun searchStuffSettings(query: String): List<StuffSettingsSearchEntry> {
    val q = query.trim()
    if (q.isBlank()) return emptyList()
    return searchableSettingsCatalog.filter { entry ->
        entry.title.contains(q, ignoreCase = true) ||
            entry.keywords.contains(q, ignoreCase = true)
    }.sortedWith(
        compareBy<StuffSettingsSearchEntry> { !it.title.startsWith(q, ignoreCase = true) }
            .thenBy { it.title.lowercase() }
    )
}

/**
 * Search reaches inside each submenu, not just row titles, so a query like
 * "isolated" or "dark" still surfaces the right section.
 */
private object SettingsDeepIndex {
    private val terms: Map<SettingsSection, String> = mapOf(
        SettingsSection.PROFILES to "profiles users admin standard guest switch lock log out pin timeout inactivity",
        SettingsSection.CONNECTIONS to "connections hotspot wifi wi-fi bluetooth proxy sharing internet androidshare name password",
        SettingsSection.APPEARANCE to "theme mode system light dark material you dynamic colour wallpaper accent palette paper ink cobalt racing green burnt ember oxblood aged brass squircle circle icon shape liquid glass blur clear solid transparency translucent",
        SettingsSection.HOME_DOCK to "dock home search widgets grid columns rows icon size badges notification bottom widget toggle layout",
        SettingsSection.SEARCH_SETTINGS to "search settings order arrange reorder apps superhub files notes",
        SettingsSection.AI_FEATURES to "ai features shallowfind quota usage hourly weekly limit miniapp per app",
        SettingsSection.UPDATES to "update version changelog download install preparing progress check for updates ota over the air new build",
        SettingsSection.APPS_ISOLATION to "isolation isolated process sandbox memory crash restart per app mini app isolate",
        SettingsSection.PERMISSIONS to "permission broker accessibility keyboard notifications camera microphone location contacts sms storage granted denied allow",
        SettingsSection.CLEANUP to "storage cleanup cache clear legacy standalone duplicates remove uninstall free space miniapp permissions",
        SettingsSection.PRIVACY to "privacy policy data telemetry local anonymous collection consent",
        SettingsSection.ABOUT to "about version build package github repository source mini apps developer options tap seven manual guide help",
        SettingsSection.DEVELOPER to "developer options process isolation ota server url host wake log debug advanced",
        SettingsSection.SUPERHUB to "superhub edge tray staging handle left right side floating"
    )

    fun matches(section: SettingsSection, query: String): Boolean {
        val hay = terms[section] ?: return false
        return query.split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .any { hay.contains(it, ignoreCase = true) }
    }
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
fun StuffWhatsNewScreen(
    versionName: String,
    onContinue: () -> Unit
) {
    val minor = remember(versionName) { com.yilai.stuff.core.StuffVersionUtil.minorKey(versionName) }
    val highlights = remember {
        listOf(
            "Boot chain & Profiles" to "Separate Admin, Standard, and Guest spaces with PIN lock and scoped recovery.",
            "Dynamic Island & Shade" to "Cutout-wrapping pill with live controls, plus 1:1 shade dismiss from anywhere.",
            "Third-Party Widgets" to "Resize, move, configure, and pick widgets directly on Home.",
            "Learn & Sideloading" to "New Learn miniapp with UI word immersion, plus sandboxed sideloaded miniapps."
        )
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text(
                        text = "What's new in ${minor.ifBlank { versionName }}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                item {
                    Text(
                        text = "Highlights from this release.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(highlights.size) { index ->
                    val (title, body) = highlights[index]
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Button(
                onClick = onContinue,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Text("Continue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StuffHubSettingsScreen(
    viewModel: LauncherViewModel,
    onBack: () -> Unit,
    initialSection: String? = null,
    initialManual: Boolean = false,
    initialManualAnchor: String? = null,
    intentNonce: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hubState by StuffHubPrefs.stateFlow.collectAsState()
    var showShareThemeDialog by remember { mutableStateOf(false) }
    var showImportThemeDialog by remember { mutableStateOf(false) }
    var importThemeCode by remember { mutableStateOf("") }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    if (showShareThemeDialog) {
        val code = remember { com.yilai.stuff.core.StuffProfileSync.sharedCode(context) }
        val qr = remember(code) { com.yilai.minios.stuffThemeQrBitmap(code) }
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showShareThemeDialog = false },
            title = "Share this look",
            primaryLabel = "Copy code",
            onPrimaryClick = {
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(code))
                android.widget.Toast.makeText(context, "Theme code copied", android.widget.Toast.LENGTH_SHORT).show()
                showShareThemeDialog = false
            },
            secondaryLabel = "Close",
            onSecondaryClick = { showShareThemeDialog = false },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (qr != null) {
                    Image(
                        bitmap = qr.asImageBitmap(),
                        contentDescription = "Theme QR code",
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp))
                    )
                }
                Text(
                    code,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (showImportThemeDialog) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showImportThemeDialog = false },
            title = "Import a look",
            primaryLabel = "Apply",
            onPrimaryClick = {
                val ok = com.yilai.stuff.core.StuffProfileSync.applySharedCode(context, importThemeCode)
                android.widget.Toast.makeText(
                    context,
                    if (ok) "Look applied" else "That code is not a valid theme",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                if (ok) {
                    importThemeCode = ""
                    showImportThemeDialog = false
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showImportThemeDialog = false },
        ) {
            OutlinedTextField(
                value = importThemeCode,
                onValueChange = { importThemeCode = it },
                label = { Text("Theme code") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
        }
    }
    val launcherSettings by viewModel.settings.collectAsState()
    val allApps by viewModel.allApps.collectAsState()
    val dockApps by viewModel.dockApps.collectAsState()
    val allMiniApps = remember { MiniAppRegistry.allApps }

    var activeSectionName by rememberSaveable { mutableStateOf(SettingsSection.MAIN.name) }
    var manualOpen by rememberSaveable { mutableStateOf(initialManual) }
    var manualAnchor by rememberSaveable { mutableStateOf(initialManualAnchor) }
    var backupOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialSection, intentNonce) {
        if (!initialSection.isNullOrBlank()) {
            val parsed = runCatching { SettingsSection.valueOf(initialSection) }.getOrNull()
            if (parsed != null) activeSectionName = parsed.name
        }
    }
    LaunchedEffect(initialManual, initialManualAnchor, intentNonce) {
        if (initialManual) {
            activeSectionName = SettingsSection.ABOUT.name
            manualAnchor = initialManualAnchor
            manualOpen = true
        }
    }
    val activeSection = remember(activeSectionName) {
        val parsed = runCatching { SettingsSection.valueOf(activeSectionName) }.getOrDefault(SettingsSection.MAIN)
        if (!com.yilai.stuff.core.StuffChannels.current.offersSelfUpdate && parsed == SettingsSection.UPDATES) {
            SettingsSection.MAIN
        } else {
            parsed
        }
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var devOptionsUnlocked by rememberSaveable {
        mutableStateOf(launcherSettings.isDevOptionsUnlocked || hubState.devOptionsUnlocked)
    }
    LaunchedEffect(launcherSettings.isDevOptionsUnlocked, hubState.devOptionsUnlocked) {
        if (launcherSettings.isDevOptionsUnlocked || hubState.devOptionsUnlocked) {
            devOptionsUnlocked = true
            if (!hubState.devOptionsUnlocked) {
                StuffHubPrefs.setDevOptionsUnlocked(context, true)
            }
        }
    }
    var devTapCount by remember(activeSection) { mutableStateOf(0) }
    var devStatusNotice by remember(activeSection) { mutableStateOf<String?>(null) }
    var appFilterQuery by rememberSaveable { mutableStateOf("") }

    var expandedPermAppId by remember { mutableStateOf<String?>(null) }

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

    var showWidgetPicker by remember { mutableStateOf(false) }
    StuffWidgetPickerHost(
        visible = showWidgetPicker,
        viewModel = viewModel,
        onDismiss = { showWidgetPicker = false }
    )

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

    BackHandler(enabled = activeSection != SettingsSection.MAIN || backupOpen || manualOpen) {
        when {
            activeSection == SettingsSection.CLEANUP && backupOpen -> backupOpen = false
            activeSection == SettingsSection.ABOUT && manualOpen -> manualOpen = false
            else -> activeSectionName = when (activeSection) {
                SettingsSection.SUPERHUB -> SettingsSection.APPEARANCE.name
                SettingsSection.SEARCH_SETTINGS -> SettingsSection.HOME_DOCK.name
                SettingsSection.AI_FEATURES -> SettingsSection.ACCOUNT.name
                else -> SettingsSection.MAIN.name
            }
        }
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
        versionName,
        hubState.isolatedAppIds.size,
        allMiniApps.size,
        devOptionsUnlocked
    ) {
        listOfNotNull(
            SettingsCategoryEntry(
                section = SettingsSection.ACCOUNT,
                title = "Stuff account",
                subtitle = "",
                icon = Icons.Rounded.Person,
                badgeColor = Color(0xFF4F46E5),
                keywords = "account sign in profile name contact card password biometrics ai features"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.PROFILES,
                title = "Profiles",
                subtitle = "",
                icon = Icons.Rounded.Group,
                badgeColor = Color(0xFF0284C7),
                keywords = "profiles users admin standard guest switch lock log out pin timeout inactivity"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.APPEARANCE,
                title = "Appearance & wallpaper",
                subtitle = "",
                icon = Icons.Rounded.Palette,
                badgeColor = Color(0xFF00897B),
                keywords = "theme dark light system dynamic colour color wallpaper icon shape squircle"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.CONNECTIONS,
                title = "Connections",
                subtitle = "",
                icon = Icons.Rounded.Wifi,
                badgeColor = Color(0xFF5E35B1),
                keywords = "connections hotspot wifi wi-fi bluetooth proxy sharing internet androidshare"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.HOME_DOCK,
                title = "Home & search",
                subtitle = "",
                icon = Icons.Rounded.Home,
                badgeColor = Color(0xFF1E88E5),
                keywords = "home dock search widgets weather music calendar notes"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.PERMISSIONS,
                title = "Stuff permissions",
                subtitle = "",
                icon = Icons.Rounded.Shield,
                badgeColor = Color(0xFFFB8C00),
                keywords = "permissions broker accessibility usage keyboard notifications app info"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.CLEANUP,
                title = "Storage",
                subtitle = "",
                icon = Icons.Rounded.CleaningServices,
                badgeColor = Color(0xFFE53935),
                keywords = "storage data cache size permissions disable enable mini apps dormant cleanup legacy standalone apps uninstall duplicates"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.PRIVACY,
                title = "Privacy policy",
                subtitle = "",
                icon = Icons.Rounded.Lock,
                badgeColor = Color(0xFF2E7D5B),
                keywords = "privacy policy data local telemetry deepseek update model anonymous"
            ),
            if (com.yilai.stuff.core.StuffChannels.current.offersSelfUpdate) SettingsCategoryEntry(
                section = SettingsSection.UPDATES,
                title = "Software update",
                subtitle = "",
                icon = Icons.Rounded.SystemUpdate,
                badgeColor = Color(0xFF43A047),
                keywords = "software updates ota auto update download zip version server url release changelog"
            ) else null,
            SettingsCategoryEntry(
                section = SettingsSection.ABOUT,
                title = "About Stuff",
                subtitle = "",
                icon = Icons.Rounded.Info,
                badgeColor = Color(0xFF546E7A),
                keywords = "about version build github repository miniapps"
            )
        ) + if (devOptionsUnlocked) {
            listOf(
                SettingsCategoryEntry(
                    section = SettingsSection.DEVELOPER,
                    title = "Developer options",
                    subtitle = "",
                    icon = Icons.Rounded.Code,
                    badgeColor = Color(0xFF37474F),
                    keywords = "developer options process isolation ota server url wake log debug advanced"
                )
            )
        } else {
            emptyList()
        }
    }

    if (activeSection == SettingsSection.MAIN) {
        val q = searchQuery.trim()
        val installedApps by viewModel.allApps.collectAsState()
        val settingHits = remember(q, allEntries) {
            if (q.isBlank()) {
                emptyList()
            } else {
                val catalogSections = searchStuffSettings(q).map { it.sectionName }.toSet()
                allEntries.filter { entry ->
                    entry.title.contains(q, ignoreCase = true) ||
                        entry.subtitle.contains(q, ignoreCase = true) ||
                        entry.keywords.contains(q, ignoreCase = true) ||
                        entry.section.name in catalogSections ||
                        SettingsDeepIndex.matches(entry.section, q)
                }
            }
        }
        val appHits = remember(q, installedApps) {
            if (q.isBlank()) {
                emptyList()
            } else {
                installedApps
                    .filter { it.label.contains(q, ignoreCase = true) }
                    .sortedWith(
                        compareBy<com.yilai.minios.model.AppInfo> {
                            !it.label.startsWith(q, ignoreCase = true)
                        }.thenBy { it.label.lowercase() }
                    )
            }
        }
        val launchFirstHit: () -> Unit = {
            settingHits.firstOrNull()?.let { activeSectionName = it.section.name }
                ?: appHits.firstOrNull()?.let { viewModel.launchApp(context, it) }
        }

        val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
            .asPaddingValues().calculateTopPadding()
        val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
            .asPaddingValues().calculateBottomPadding()

        val imeVisible = androidx.compose.foundation.layout.WindowInsets.ime
            .getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        var isSearchBarFocused by remember { mutableStateOf(false) }
        var wasImeVisible by remember { mutableStateOf(false) }
        LaunchedEffect(imeVisible) {
            if (wasImeVisible && !imeVisible && isSearchBarFocused) {
                focusManager.clearFocus()
            }
            wasImeVisible = imeVisible
        }
        val settingsSearchWidth by animateFloatAsState(
            targetValue = if (isSearchBarFocused || searchQuery.isNotEmpty()) 1f else 0.56f,
            animationSpec = com.yilai.stuff.core.StuffSprings.spatial(),
            label = "settingsSearchWidth"
        )

        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
        ) { _ ->
            com.yilai.stuff.core.StuffGlassHost(
                modifier = Modifier.fillMaxSize(),
                overlay = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(
                                androidx.compose.foundation.layout.WindowInsets.navigationBars.union(
                                    androidx.compose.foundation.layout.WindowInsets.ime
                                )
                            )
                    ) {
                        StuffFloatingSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "Search settings and apps",
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(settingsSearchWidth)
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .onFocusChanged { isSearchBarFocused = it.isFocused },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input.ImeAction.Search
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onSearch = { launchFirstHit() },
                                onDone = { launchFirstHit() }
                            )
                        )
                    }
                }
            ) { glassSource ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().then(glassSource),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topInset + 12.dp,
                        bottom = bottomInset + 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Column(
                            modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 20.dp)
                        ) {
                            Text(
                                "Settings",
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    }
                    if (q.isBlank()) {
                        items(allEntries) { entry ->
                            SettingsEntryCard(
                                entry = entry,
                                onSelect = { activeSectionName = entry.section.name }
                            )
                        }
                    } else if (settingHits.isEmpty() && appHits.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "No matches",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(settingHits, key = { "setting:" + it.section.name }) { entry ->
                            SettingsEntryCard(
                                entry = entry,
                                onSelect = { activeSectionName = entry.section.name }
                            )
                        }
                        items(appHits, key = { "app:" + it.uniqueKey }) { app ->
                            HubSearchResultRow(
                                label = app.label,
                                kind = null,
                                onClick = { viewModel.launchApp(context, app) },
                                icon = {
                                    AppIcon(
                                        app = app,
                                        modifier = Modifier.size(36.dp),
                                        iconShape = launcherSettings.iconShape,
                                        showLabel = false,
                                        enableDrag = false,
                                        onClick = {}
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    val sectionPadding = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = topInset + 68.dp,
        bottom = bottomInset + 24.dp
    )

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        overlay = {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.yilai.stuff.core.StuffFloatingTopBar(
                    title = activeSection.title,
                    onBack = {
                        when {
                            activeSection == SettingsSection.CLEANUP && backupOpen -> backupOpen = false
                            activeSection == SettingsSection.ABOUT && manualOpen -> manualOpen = false
                            else -> activeSectionName = when (activeSection) {
                                SettingsSection.SUPERHUB -> SettingsSection.APPEARANCE.name
                                SettingsSection.SEARCH_SETTINGS -> SettingsSection.HOME_DOCK.name
                                SettingsSection.AI_FEATURES -> SettingsSection.ACCOUNT.name
                                else -> SettingsSection.MAIN.name
                            }
                        }
                    }
                )
                if (activeSection == SettingsSection.APPS_ISOLATION) {
                    StuffFloatingSearchBar(
                        query = appFilterQuery,
                        onQueryChange = { appFilterQuery = it },
                        placeholder = "Search mini-apps…",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    ) { glassSource ->
        Box(modifier = glassSource.fillMaxSize()) {
            when (activeSection) {
                    SettingsSection.ACCOUNT -> {
                        StuffAccountSubmenu(
                            hubState = hubState,
                            contentPadding = sectionPadding,
                            onOpenAiFeatures = { activeSectionName = SettingsSection.AI_FEATURES.name },
                            onToggleAi = { StuffHubPrefs.setAiFeaturesEnabled(context, it) }
                        )
                    }

                    SettingsSection.PROFILES -> {
                        StuffProfilesSettingsContent(contentPadding = sectionPadding)
                    }

                    SettingsSection.APPEARANCE -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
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

                                        Text("Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        val previewDark = when (hubState.themeMode) {
                                            StuffThemeMode.SYSTEM -> isSystemInDarkTheme()
                                            StuffThemeMode.LIGHT -> false
                                            StuffThemeMode.DARK -> true
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            StuffAccent.entries.forEach { accent ->
                                                val scheme = stuffColorScheme(previewDark, accent)
                                                val selected = hubState.accent == accent && !hubState.dynamicColor
                                                Column(
                                                    modifier = Modifier
                                                        .width(150.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(scheme.background)
                                                        .border(
                                                            width = if (selected) 2.dp else 1.dp,
                                                            color = if (selected) scheme.primary else scheme.surfaceVariant,
                                                            shape = RoundedCornerShape(16.dp)
                                                        )
                                                        .clickable {
                                                            StuffHubPrefs.setAccent(context, accent)
                                                            StuffHubPrefs.setTheme(context, hubState.themeMode, false)
                                                        }
                                                        .padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .height(26.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(scheme.primary)
                                                    )
                                                    Box(
                                                        Modifier
                                                            .width(64.dp)
                                                            .height(14.dp)
                                                            .clip(RoundedCornerShape(7.dp))
                                                            .background(scheme.primaryContainer)
                                                    )
                                                    Text(
                                                        accent.label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = scheme.onBackground,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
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
                                                    when {
                                                        launcherSettings.useParticlesWallpaper -> "Interactive theme particles active"
                                                        launcherSettings.wallpaperUri != null -> "Custom wallpaper active"
                                                        else -> "Using theme background"
                                                    },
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
                                                OutlinedButton(onClick = { photoPickerLauncher.launchFilePicker(context, arrayOf("image/*")) }) {
                                                    Text("Pick")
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
                                                Text("Particles Live Wallpaper", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Particles that react to touch",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = launcherSettings.useParticlesWallpaper,
                                                onCheckedChange = { viewModel.setUseParticlesWallpaper(it) }
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                LiquidGlassSettingsCard(
                                    darkness = hubState.glassDarkness,
                                    blurDp = hubState.glassBlurDp,
                                    onDarknessChange = { value ->
                                        StuffHubPrefs.setGlass(context, value, hubState.glassBlurDp)
                                    },
                                    onBlurChange = { value ->
                                        StuffHubPrefs.setGlass(context, hubState.glassDarkness, value)
                                    }
                                )
                            }

                            item {
                                val notifAccess = com.yilai.stuff.core.StuffNotificationStore.hasNotificationAccess(context)
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text("Mini-OS Shell", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Unified Status Bar & Live Capsules", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Replaces the status bar with Live Capsules and a split shade",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = hubState.unifiedStatusBarEnabled,
                                                onCheckedChange = { StuffHubPrefs.setUnifiedStatusBar(context, it) }
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { activeSectionName = SettingsSection.SUPERHUB.name }
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text("SuperHub Edge Tray", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                    Text(
                                                        "Floating ${if (hubState.superHubOnLeft) "left" else "right"}-edge staging tray • Tap for options",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = "SuperHub options",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = hubState.superHubEnabled,
                                                onCheckedChange = { StuffHubPrefs.setSuperHubEnabled(context, it) }
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Dynamic Island", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Replaces the live capsules with a pill at the cutout",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = hubState.dynamicIslandEnabled,
                                                onCheckedChange = { StuffHubPrefs.setDynamicIsland(context, it) }
                                            )
                                        }
                                        if (hubState.dynamicIslandEnabled) {
                                            var islandY by remember(hubState.dynamicIslandOffsetY) {
                                                mutableFloatStateOf(
                                                    hubState.dynamicIslandOffsetY.coerceIn(
                                                        com.yilai.stuff.core.StuffIslandGeometry.NUDGE_RANGE.start,
                                                        com.yilai.stuff.core.StuffIslandGeometry.NUDGE_RANGE.endInclusive
                                                    )
                                                )
                                            }
                                            LaunchedEffect(hubState.dynamicIslandOffsetY) {
                                                androidx.compose.runtime.snapshotFlow { islandY }
                                                    .distinctUntilChanged()
                                                    .drop(1)
                                                    .sample(90)
                                                    .distinctUntilChanged()
                                                    .collect { y ->
                                                        StuffHubPrefs.setDynamicIslandGeometry(context, y, 1f, 34f)
                                                    }
                                            }
                                            Text("Idle look", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilterChip(
                                                    selected = !hubState.dynamicIslandIdlePill,
                                                    onClick = { StuffHubPrefs.setDynamicIslandIdlePill(context, false) },
                                                    label = { Text("Hidden") }
                                                )
                                                FilterChip(
                                                    selected = hubState.dynamicIslandIdlePill,
                                                    onClick = { StuffHubPrefs.setDynamicIslandIdlePill(context, true) },
                                                    label = { Text("Pill") }
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Vertical nudge", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                if (kotlin.math.abs(islandY) > 0.25f) {
                                                    TextButton(onClick = {
                                                        islandY = 0f
                                                        StuffHubPrefs.setDynamicIslandGeometry(context, 0f, 1f, 34f)
                                                    }) {
                                                        Text("Reset")
                                                    }
                                                }
                                            }
                                            Text(
                                                "Wraps the camera cutout automatically. Nudge slightly if your device reports it off.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Slider(
                                                value = islandY,
                                                onValueChange = { islandY = it },
                                                onValueChangeFinished = {
                                                    StuffHubPrefs.setDynamicIslandGeometry(context, islandY, 1f, 34f)
                                                },
                                                valueRange = com.yilai.stuff.core.StuffIslandGeometry.NUDGE_RANGE
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Resume where you left off", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Two backs in a row and the app reopens on that screen",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = hubState.resumeWhereYouLeftOff,
                                                onCheckedChange = { StuffHubPrefs.setResumeWhereYouLeftOff(context, it) }
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { com.yilai.stuff.core.StuffNotificationStore.openNotificationAccessSettings(context) }
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Notification Access", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    if (notifAccess) "Connected (showing Stuff + external app notifications)"
                                                    else "Stuff notifications only. Tap to allow all apps",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Share This Look", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Send this look to another phone.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(onClick = { showShareThemeDialog = true }) { Text("Share") }
                                            OutlinedButton(onClick = { showImportThemeDialog = true }) { Text("Import") }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.CONNECTIONS -> {
                        val hostActivity = context as? androidx.activity.ComponentActivity
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (hostActivity != null) {
                                item {
                                    com.eli.hotspot.HotspotConnectionsPanel(activity = hostActivity)
                                }
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text("System connections", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(android.provider.Settings.Panel.ACTION_WIFI))
                                                }
                                            }) { Text("Wi-Fi") }
                                            OutlinedButton(onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                                                }
                                            }) { Text("Bluetooth") }
                                        }
                                        OutlinedButton(onClick = {
                                            runCatching {
                                                context.startActivity(Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
                                            }
                                        }) { Text("More connection settings") }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.SUPERHUB -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                                Text("Enable SuperHub Edge Tray", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Show the floating edge handle across all mini-apps",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Switch(
                                                checked = hubState.superHubEnabled,
                                                onCheckedChange = { StuffHubPrefs.setSuperHubEnabled(context, it) }
                                            )
                                        }
                                    }
                                }
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Handle Side", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Choose which screen edge hosts the SuperHub handle",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                            SegmentedButton(
                                                selected = hubState.superHubOnLeft,
                                                onClick = { StuffHubPrefs.setSuperHubOnLeft(context, true) },
                                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                                            ) { Text("Left") }
                                            SegmentedButton(
                                                selected = !hubState.superHubOnLeft,
                                                onClick = { StuffHubPrefs.setSuperHubOnLeft(context, false) },
                                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                                            ) { Text("Right") }
                                        }
                                    }
                                }
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Tips", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "• Long-press any photo or item and tap the handle with a second finger to stage it.\n" +
                                                "• Drag the handle up or down to move it; tapping opens SuperHub aligned with the handle.\n" +
                                                "• Drag anywhere inside the SuperHub window to reposition it.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.HOME_DOCK -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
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
                                                Text("Home Screen Pages", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Swipe left/right between ${launcherSettings.homePageCount} page${if (launcherSettings.homePageCount == 1) "" else "s"}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = { viewModel.setHomePageCount((launcherSettings.homePageCount - 1).coerceAtLeast(1)) },
                                                    enabled = launcherSettings.homePageCount > 1,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                ) { Text("-") }
                                                Text(
                                                    "${launcherSettings.homePageCount}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp)
                                                )
                                                OutlinedButton(
                                                    onClick = { viewModel.setHomePageCount((launcherSettings.homePageCount + 1).coerceAtMost(6)) },
                                                    enabled = launcherSettings.homePageCount < 6,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                ) { Text("+") }
                                            }
                                        }

                                        HorizontalDivider()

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
                                SettingsSectionHeader("Widgets")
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
                                        val thirdPartyWidgets = launcherSettings.widgetPositions
                                            .filter { it.id.startsWith("aw:") }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "App Widgets",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    if (thirdPartyWidgets.isEmpty()) "Widgets from other apps"
                                                    else "${thirdPartyWidgets.size} on the home screen",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            TextButton(onClick = { showWidgetPicker = true }) {
                                                Text("Add widget")
                                            }
                                        }
                                        thirdPartyWidgets.forEach { pos ->
                                            val appWidgetId = pos.id.removePrefix("aw:").toIntOrNull()
                                            if (appWidgetId != null) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        com.yilai.minios.AppWidgetBridge.widgetLabel(context, appWidgetId),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1
                                                    )
                                                    TextButton(onClick = { viewModel.removeAppWidget(appWidgetId) }) {
                                                        Text("Remove")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(4.dp))
                                SettingsSectionHeader("Search")
                                Spacer(Modifier.height(8.dp))
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { activeSectionName = SettingsSection.SEARCH_SETTINGS.name }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Search settings", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(
                                                "Rearrange the order of sections in App Drawer search",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "Search settings",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.SEARCH_SETTINGS -> {
                        SearchSettingsSubmenu(
                            order = hubState.searchSectionOrder,
                            contentPadding = sectionPadding,
                            onOrderChanged = { StuffHubPrefs.setSearchSectionOrder(context, it) }
                        )
                    }

                    SettingsSection.AI_FEATURES -> {
                        AiFeaturesSubmenu(
                            hubState = hubState,
                            allMiniApps = allMiniApps,
                            contentPadding = sectionPadding,
                            onToggleMaster = { StuffHubPrefs.setAiFeaturesEnabled(context, it) },
                            onToggleApp = { appId, enabled -> StuffHubPrefs.setAiAppEnabled(context, appId, enabled) }
                        )
                    }

                    SettingsSection.UPDATES -> {
                        AdminPadlockGate(
                            contentPadding = sectionPadding,
                            sectionTitle = "Software update",
                        ) {
                            // Supplied by the channel. Stable has no panel, so there is nothing here
                            // and no update code in that build at all.
                            com.yilai.stuff.core.StuffChannels.current.updatePanel?.invoke(
                                versionName,
                                sectionPadding,
                                { activeSectionName = SettingsSection.PRIVACY.name }
                            )
                        }
                    }

                    SettingsSection.APPS_ISOLATION -> {
                        AdminPadlockGate(
                            contentPadding = sectionPadding,
                            sectionTitle = "Apps & process isolation",
                        ) {
                        val filteredApps = remember(allMiniApps, appFilterQuery) {
                            val q = appFilterQuery.trim()
                            MiniAppRegistry.userFacingApps().filter { app ->
                                q.isBlank() || app.name.contains(q, ignoreCase = true) || app.id.contains(q, ignoreCase = true)
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = topInset + 124.dp,
                                bottom = bottomInset + 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                                item {
                                    Text(
                                        "Each runs in its own process, so a crash can't take other windows down.",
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
                        val permContext = LocalContext.current
                        var grantTick by remember { mutableStateOf(0) }
                        var showGranted by remember { mutableStateOf(false) }
                        val grantLauncher = rememberLauncherForActivityResult(
                            ActivityResultContracts.RequestMultiplePermissions()
                        ) { grantTick++ }
                        val grantedFlags = remember(grantTick) {
                            StuffPermissionGroup.values().associateWith { group ->
                                group.androidPermissions.all { StuffPermissionBroker.isOsGranted(permContext, it) }
                            }
                        }
                        val pending = StuffPermissionGroup.values().filter { grantedFlags[it] != true }
                        val settled = StuffPermissionGroup.values().filter { grantedFlags[it] == true }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                SettingsSectionHeader(if (pending.isEmpty()) "All permissions granted" else "Needs attention")
                                Spacer(Modifier.height(8.dp))
                            }

                            if (pending.isEmpty()) {
                                item {
                                    Text(
                                        "Nothing waiting.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                items(pending, key = { "pending_${it.id}" }) { group ->
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    group.label,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    group.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    runCatching {
                                                        grantLauncher.launch(group.androidPermissions.toTypedArray())
                                                    }
                                                }
                                            ) {
                                                Text("Allow")
                                            }
                                        }
                                    }
                                }
                            }

                            if (settled.isNotEmpty()) {
                                item {
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        )
                                    ) {
                                        Column(Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showGranted = !showGranted }
                                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "Allowed",
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    "${settled.size} of ${StuffPermissionGroup.values().size}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = if (showGranted) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            if (showGranted) {
                                                settled.forEach { group ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            Icons.Default.CheckCircle,
                                                            contentDescription = null,
                                                            tint = Color(0xFF7E9B86),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(Modifier.width(10.dp))
                                                        Text(
                                                            group.label,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.height(6.dp))
                                            }
                                        }
                                    }
                                }
                            }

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
                                Text(
                                    "Per-app switches are in Storage.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    SettingsSection.CLEANUP -> {
                        if (backupOpen) {
                            StuffBackupContent(
                                contentPadding = sectionPadding,
                                onClose = { backupOpen = false }
                            )
                            return@Box
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item { StuffStorageCard() }

                            item {
                                com.yilai.minios.sideload.StuffSideloadSettingsCard(
                                    defaultIconRes = com.yilai.stuff.core.MiniAppRegistry.byId("settings")?.iconRes ?: 0,
                                    onAppsChanged = { viewModel.refreshApps() }
                                )
                            }

                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { backupOpen = true }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "Backup",
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                "Export to a file, or restore one",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            item {
                                SettingsSectionHeader("Mini apps")
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Removes it from home, dock and drawer, stops its services and disables its components.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            items(
                                MiniAppRegistry.userFacingApps(),
                                key = { "manage_${it.id}" }
                            ) { app ->
                                val expanded = expandedPermAppId == app.id
                                val enabled = app.id !in hubState.disabledAppIds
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
                                            Column(Modifier.weight(1f)) {
                                                Text(app.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                                Text(
                                                    if (enabled) "Enabled" else "Disabled",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                                )
                                            }
                                            Icon(
                                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null
                                            )
                                        }
                                        if (expanded) {
                                            Column(
                                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                HorizontalDivider()
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text("Enabled", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                        Text(
                                                            "Disabled apps never run, even in the background",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Switch(
                                                        checked = enabled,
                                                        onCheckedChange = { on ->
                                                            MiniAppController.setEnabled(context, app.id, on)
                                                            if (!on) Toast.makeText(context, "${app.name} disabled", Toast.LENGTH_SHORT).show()
                                                        }
                                                    )
                                                }

                                                if (app.permissionGroups.isNotEmpty()) {
                                                    HorizontalDivider()
                                                    Text(
                                                        "Permissions",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    app.permissionGroups.forEach { group ->
                                                        val allowed = hubState.permissionDecisions[app.id]?.get(group.id) == InternalPermissionDecision.ALLOW
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Column(Modifier.weight(1f)) {
                                                                Text(group.label, style = MaterialTheme.typography.bodyMedium)
                                                                Text(
                                                                    group.description,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                            Spacer(Modifier.width(12.dp))
                                                            Switch(
                                                                checked = allowed,
                                                                onCheckedChange = { on ->
                                                                    StuffHubPrefs.setPermissionDecision(
                                                                        context,
                                                                        app.id,
                                                                        group,
                                                                        if (on) InternalPermissionDecision.ALLOW else InternalPermissionDecision.DENY
                                                                    )
                                                                }
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        "Everything is denied until you allow it.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }

                                                if (app.capabilities.isNotEmpty()) {
                                                    HorizontalDivider()
                                                    Text(
                                                        "Capabilities",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    app.capabilities.forEach { capability ->
                                                        val granted = hubState.permissionDecisions[app.id]
                                                            ?.get(com.yilai.stuff.core.StuffCapabilities.key(capability)) ==
                                                            InternalPermissionDecision.ALLOW
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Column(Modifier.weight(1f)) {
                                                                Text(capability.label, style = MaterialTheme.typography.bodyMedium)
                                                                Text(
                                                                    capability.description,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                            Spacer(Modifier.width(12.dp))
                                                            Switch(
                                                                checked = granted,
                                                                onCheckedChange = { on ->
                                                                    com.yilai.stuff.core.StuffCapabilities.grant(
                                                                        context, app.id, capability, on
                                                                    )
                                                                }
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        "Off until you allow it, and revoking takes effect at once.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                SettingsSectionHeader("Cleanup")
                                Spacer(Modifier.height(8.dp))
                                LegacyStandaloneCleanupCard()
                            }
                        }
                    }

                    SettingsSection.PRIVACY -> {
                        val showsUsageReporting = com.yilai.stuff.core.StuffChannels.current.reportsUsage
                        var optedIn by remember {
                            mutableStateOf(com.yilai.stuff.core.StuffChannels.current.isUsageOptedIn(context))
                        }
                        PrivacyPolicyContent(showsUsageReporting, contentPadding = sectionPadding)
                    }

                    SettingsSection.ABOUT -> {
                        if (manualOpen) {
                            StuffManualContent(
                                contentPadding = sectionPadding,
                                initialAnchor = manualAnchor,
                                onDeepLink = { target ->
                                    if (target.startsWith("stuff://settings/")) {
                                        val sec = target.removePrefix("stuff://settings/")
                                        val parsed = runCatching { SettingsSection.valueOf(sec) }.getOrNull()
                                        if (parsed != null) {
                                            manualOpen = false
                                            manualAnchor = null
                                            activeSectionName = parsed.name
                                        }
                                    }
                                },
                                onClose = {
                                    manualOpen = false
                                    manualAnchor = null
                                }
                            )
                        } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "stuff-manual-tile") {
                                StuffManualTile(onOpen = { manualOpen = true })
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        AboutRow("App Name", com.yilai.stuff.core.StuffChannels.current.appLabel)
                                        HorizontalDivider()
                                        AboutRow("Channel", com.yilai.stuff.core.StuffChannels.current.sourceLabel)
                                        HorizontalDivider()
                                        AboutRow("Package", context.packageName)
                                        HorizontalDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (!devOptionsUnlocked) {
                                                        devTapCount++
                                                        if (devTapCount >= 8) {
                                                            devOptionsUnlocked = true
                                                            devTapCount = 0
                                                            devStatusNotice = "Developer options enabled"
                                                            viewModel.setDevOptionsUnlocked(true)
                                                            StuffHubPrefs.setDevOptionsUnlocked(context, true)
                                                            com.yilai.stuff.core.StuffChannels.current
                                                                .onDiscovery(context, "developer_options")
                                                        } else if (devTapCount >= 3) {
                                                            devStatusNotice = "${8 - devTapCount} more taps to enable Developer options"
                                                        }
                                                    } else {
                                                        devTapCount++
                                                        if (devTapCount >= 3) {
                                                            devStatusNotice = "Developer options already enabled"
                                                        }
                                                    }
                                                }
                                                .padding(vertical = 10.dp)
                                        ) {
                                            AboutRow("Version", "v$versionName (Build $versionCode)")
                                        }
                                        devStatusNotice?.let { notice ->
                                            Text(
                                                notice,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (devOptionsUnlocked) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        HorizontalDivider()
                                        AboutRow("Miniapps", "${allMiniApps.size}")
                                        HorizontalDivider()
                                        AboutRow("Source Repo", "github.com/itselii938/stuff")
                                        HorizontalDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                        val fileResult = runCatching {
                                                            val guideText = context.assets.open("sideloaded-agents.md")
                                                                .bufferedReader()
                                                                .use { it.readText() }
                                                            val cacheFile = java.io.File(context.cacheDir, "SIDELOADED_AGENTS.md")
                                                            cacheFile.writeText(guideText)
                                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                                context,
                                                                "${context.packageName}.fileprovider",
                                                                cacheFile
                                                            )
                                                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                                type = "text/markdown"
                                                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                                putExtra(android.content.Intent.EXTRA_SUBJECT, "SIDELOADED_AGENTS.md")
                                                                clipData = android.content.ClipData.newRawUri("SIDELOADED_AGENTS.md", uri)
                                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            }
                                                            sendIntent
                                                        }
                                                        val fallbackText = if (fileResult.isFailure) {
                                                            runCatching {
                                                                context.assets.open("sideloaded-agents.md")
                                                                    .bufferedReader()
                                                                    .use { it.readText() }
                                                            }.getOrNull()
                                                        } else null
                                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                            fileResult.onSuccess { sendIntent ->
                                                                com.yilai.stuff.core.StuffShareSheet.shareIntent(
                                                                    context,
                                                                    sendIntent,
                                                                    "Share SIDELOADED guide"
                                                                )
                                                            }.onFailure {
                                                                if (fallbackText != null) {
                                                                    com.yilai.stuff.core.StuffShareSheet.shareText(
                                                                        context,
                                                                        fallbackText,
                                                                        "SIDELOADED_AGENTS.md"
                                                                    )
                                                                } else {
                                                                    android.widget.Toast.makeText(
                                                                        context,
                                                                        "Could not share SIDELOADED guide",
                                                                        android.widget.Toast.LENGTH_SHORT
                                                                    ).show()
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                .padding(vertical = 10.dp)
                                        ) {
                                            AboutRow("Share SIDELOADED guide", "SIDELOADED_AGENTS.md")
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    SettingsSection.DEVELOPER -> {
                        AdminPadlockGate(
                            contentPadding = sectionPadding,
                            sectionTitle = "Developer options",
                        ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = sectionPadding,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Text(
                                        "Leave these alone unless you know what you're doing.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                            // Beta only. Stable's channel has no injector, so this slot is empty
                            // there and no crash-injecting code exists in that APK.
                            StuffChannels.current.developerExtras?.let { injector ->
                                item {
                                    Card(
                                        shape = RoundedCornerShape(20.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                    ) {
                                        Column(Modifier.padding(16.dp)) { injector() }
                                    }
                                }
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Animation length", style = MaterialTheme.typography.titleSmall)
                                        var animMenuOpen by remember { mutableStateOf(false) }
                                        Box {
                                            OutlinedButton(onClick = { animMenuOpen = true }) {
                                                Text(
                                                    if (hubState.animDurationScale == 1f) "1x (default)"
                                                    else "${hubState.animDurationScale}x"
                                                )
                                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                                            }
                                            DropdownMenu(
                                                expanded = animMenuOpen,
                                                onDismissRequest = { animMenuOpen = false }
                                            ) {
                                                listOf(0.25f, 0.5f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                                                    DropdownMenuItem(
                                                        text = { Text(if (v == 1f) "1x (default)" else "${v}x") },
                                                        onClick = {
                                                            StuffHubPrefs.setAnimDurationScale(context, v)
                                                            animMenuOpen = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        HorizontalDivider()
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Path-traced UI (beta)", style = MaterialTheme.typography.titleSmall)
                                            }
                                            Switch(
                                                checked = hubState.pathTracedUi,
                                                onCheckedChange = { StuffHubPrefs.setPathTracedUi(context, it) }
                                            )
                                        }
                                        if (hubState.pathTracedUi) {
                                            HorizontalDivider()
                                            Text("Light source", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "Drag to move the light.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            var lx by remember { mutableStateOf(hubState.pathLightX) }
                                            var ly by remember { mutableStateOf(hubState.pathLightY) }
                                            var lz by remember { mutableStateOf(hubState.pathLightZ) }
                                            val previewSlabs = remember {
                                                listOf(
                                                    // Folder row, then the second-row folder.
                                                    com.yilai.stuff.core.StuffSlabSpec(0.06f, 0.075f, 0.20f, 0.145f, 0.012f, 0.030f, glass = false, color = 0xFF26272E.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.31f, 0.075f, 0.45f, 0.145f, 0.012f, 0.030f, glass = false, color = 0xFF26272E.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.56f, 0.075f, 0.70f, 0.145f, 0.012f, 0.030f, glass = false, color = 0xFF26272E.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.81f, 0.075f, 0.95f, 0.145f, 0.012f, 0.030f, glass = false, color = 0xFF26272E.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.06f, 0.235f, 0.20f, 0.305f, 0.012f, 0.030f, glass = false, color = 0xFF26272E.toInt()),
                                                    // Two rows of widgets.
                                                    com.yilai.stuff.core.StuffSlabSpec(0.02f, 0.545f, 0.48f, 0.635f, 0.016f, 0.022f, glass = false, color = 0xFF1B1C22.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.52f, 0.545f, 0.98f, 0.635f, 0.016f, 0.022f, glass = false, color = 0xFF1B1C22.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.02f, 0.715f, 0.48f, 0.805f, 0.016f, 0.022f, glass = false, color = 0xFF1B1C22.toInt()),
                                                    com.yilai.stuff.core.StuffSlabSpec(0.52f, 0.715f, 0.98f, 0.805f, 0.016f, 0.022f, glass = false, color = 0xFF1B1C22.toInt()),
                                                    // Liquid Glass dock.
                                                    com.yilai.stuff.core.StuffSlabSpec(0.04f, 0.868f, 0.96f, 0.962f, 0.006f, 0.060f, glass = true, color = 0xFF8E98A8.toInt())
                                                )
                                            }
                                            Box(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .height(430.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    Modifier
                                                        .width(200.dp)
                                                        .height(430.dp)
                                                        .clip(RoundedCornerShape(20.dp))
                                                ) {
                                                    com.yilai.stuff.core.StuffPathTracedBackground(
                                                        modifier = Modifier.fillMaxSize(),
                                                        lightOverride = floatArrayOf(lx, ly, lz),
                                                        slabOverrides = previewSlabs
                                                    )
                                                    Canvas(Modifier.fillMaxSize()) {
                                                        val cx = lx * size.width
                                                        val cy = ly * size.height
                                                        drawCircle(Color(0x55FFD9A0), radius = 34.dp.toPx(), center = Offset(cx, cy))
                                                        drawCircle(Color(0xFFFFE2B0), radius = 10.dp.toPx(), center = Offset(cx, cy))
                                                    }
                                                    Box(
                                                        Modifier
                                                            .fillMaxSize()
                                                            .pointerInput(Unit) {
                                                                fun update(p: Offset) {
                                                                    lx = (p.x / size.width).coerceIn(0f, 1f)
                                                                    ly = (p.y / size.height).coerceIn(0f, 1f)
                                                                }
                                                                detectDragGestures(
                                                                    onDragStart = { update(it) },
                                                                    onDrag = { change, _ ->
                                                                        change.consume()
                                                                        update(change.position)
                                                                    },
                                                                    onDragEnd = {
                                                                        com.yilai.stuff.core.StuffHubPrefs.setPathLight(context, lx, ly, lz)
                                                                    },
                                                                    onDragCancel = {
                                                                        com.yilai.stuff.core.StuffHubPrefs.setPathLight(context, lx, ly, lz)
                                                                    }
                                                                )
                                                            }
                                                    )
                                                }
                                            }
                                            Text("Light height", style = MaterialTheme.typography.titleSmall)
                                            Slider(
                                                value = lz,
                                                onValueChange = { lz = it },
                                                onValueChangeFinished = {
                                                    com.yilai.stuff.core.StuffHubPrefs.setPathLight(context, lx, ly, lz)
                                                },
                                                valueRange = 0.15f..0.85f
                                            )
                                            val motionMode by com.yilai.stuff.core.StuffUiScene.motionMode.collectAsState()
                                            val sceneLights by com.yilai.stuff.core.StuffUiScene.lights.collectAsState()
                                            Text("Light motion", style = MaterialTheme.typography.titleSmall)
                                            androidx.compose.foundation.layout.FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                com.yilai.stuff.core.StuffLightMotionMode.entries.forEach { mode ->
                                                    FilterChip(
                                                        selected = motionMode == mode,
                                                        onClick = { com.yilai.stuff.core.StuffUiScene.setMotionMode(mode) },
                                                        label = { Text(mode.label) }
                                                    )
                                                }
                                            }
                                            Text("Light sources", style = MaterialTheme.typography.titleSmall)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                FilterChip(
                                                    selected = sceneLights.size == 1,
                                                    onClick = {
                                                        com.yilai.stuff.core.StuffUiScene.setLights(
                                                            listOf(com.yilai.stuff.core.StuffLightSpec(lx, ly, lz))
                                                        )
                                                    },
                                                    label = { Text("1 Key") }
                                                )
                                                FilterChip(
                                                    selected = sceneLights.size == 2,
                                                    onClick = {
                                                        com.yilai.stuff.core.StuffUiScene.setLights(
                                                            listOf(
                                                                com.yilai.stuff.core.StuffLightSpec(lx, ly, lz),
                                                                com.yilai.stuff.core.StuffLightSpec(0.82f, 0.78f, 0.42f, r = 0.65f, g = 0.90f, b = 1.45f, radius = 0.08f)
                                                            )
                                                        )
                                                    },
                                                    label = { Text("2 Key+Rim") }
                                                )
                                                FilterChip(
                                                    selected = sceneLights.size == 3,
                                                    onClick = {
                                                        com.yilai.stuff.core.StuffUiScene.setLights(
                                                            listOf(
                                                                com.yilai.stuff.core.StuffLightSpec(lx, ly, lz),
                                                                com.yilai.stuff.core.StuffLightSpec(0.82f, 0.78f, 0.42f, r = 0.65f, g = 0.90f, b = 1.45f, radius = 0.08f),
                                                                com.yilai.stuff.core.StuffLightSpec(0.18f, 0.80f, 0.36f, r = 1.25f, g = 0.70f, b = 0.95f, radius = 0.07f)
                                                            )
                                                        )
                                                    },
                                                    label = { Text("3 Studio") }
                                                )
                                            }
                                            var benchRunning by remember { mutableStateOf(false) }
                                            var benchResult by remember { mutableStateOf<com.yilai.stuff.core.PathTracerBenchmarkResult?>(null) }
                                            val benchScope = rememberCoroutineScope()
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                OutlinedButton(
                                                    enabled = !benchRunning,
                                                    onClick = {
                                                        benchRunning = true
                                                        benchScope.launch {
                                                            benchResult = com.yilai.stuff.core.runPathTracerBenchmark()
                                                            benchRunning = false
                                                        }
                                                    }
                                                ) {
                                                    Text(if (benchRunning) "Benchmarking..." else "Run benchmark (2 / 4 / 8 spp)")
                                                }
                                            }
                                            benchResult?.let { r ->
                                                Text(
                                                    "Result (${r.width}x${r.height}): 2 spp ${r.ms2Spp} ms/frame | 4 spp ${r.ms4Spp} ms/frame | 8 spp ${r.ms8Spp} ms/frame",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                            item {
                                SettingsEntryCard(
                                    entry = SettingsCategoryEntry(
                                        section = SettingsSection.APPS_ISOLATION,
                                        title = "Miniapp isolation",
                                        subtitle = "${hubState.isolatedAppIds.size} isolated out of ${MiniAppRegistry.userFacingApps().size} total",
                                        icon = Icons.Rounded.Apps,
                                        badgeColor = Color(0xFF5E35B1),
                                        keywords = ""
                                    ),
                                    onSelect = { activeSectionName = SettingsSection.APPS_ISOLATION.name }
                                )
                            }
                            if (com.yilai.stuff.core.StuffChannels.current.offersSelfUpdate) {
                                item {
                                    Card(
                                        shape = RoundedCornerShape(20.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                    ) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            AboutRow("Version", "v$versionName (Build $versionCode)")
                                        }
                                    }
                                }
                                item {
                                    var sendStatus by remember { mutableStateOf<String?>(null) }
                                    var sendDetail by remember { mutableStateOf<String?>(null) }
                                    var sendDetailsOpen by remember { mutableStateOf(false) }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                sendStatus = "Sending…"
                                                sendDetail = null
                                                sendDetailsOpen = false
                                                scope.launch {
                                                    sendStatus = com.yilai.stuff.core.StuffChannels.current
                                                        .sendUsageReportNow(context)
                                                        ?: "Usage insights is off"
                                                    sendDetail = null
                                                }
                                            },
                                            shape = RoundedCornerShape(20.dp)
                                        ) {
                                            Text("Send usage report now")
                                        }
                                        sendStatus?.let {
                                            Text(
                                                it,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        sendDetail?.let { detail ->
                                            TextButton(
                                                onClick = { sendDetailsOpen = !sendDetailsOpen },
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text(if (sendDetailsOpen) "Hide details" else "Details", style = MaterialTheme.typography.bodySmall)
                                            }
                                            if (sendDetailsOpen) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        detail,
                                                        modifier = Modifier.padding(12.dp),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

                    SettingsSection.MAIN -> Unit
                }
        }
    }
}

@Composable
private fun PrivacyPolicyContent(
    showsUsageReporting: Boolean,
    contentPadding: PaddingValues = PaddingValues(16.dp)
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showsUsageReporting) {
            item {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                var optedIn by remember {
                    mutableStateOf(com.yilai.stuff.core.StuffChannels.current.isUsageOptedIn(context))
                }
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Usage insights", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "App opens, crashes and device specs. Off by default.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = optedIn,
                            onCheckedChange = { checked ->
                                optedIn = checked
                                com.yilai.stuff.core.StuffChannels.current.setUsageOptedIn(context, checked)
                            }
                        )
                    }
                }
            }
        }
        item {
            Text(
                "What Stuff does with your data",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        item {
            Text(
                "Your data stays on this phone unless a feature you asked for needs the internet. " +
                    "No ads, no selling it, no training on your content.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            PrivacyBlock(
                "On the phone",
                "Messages, calls, photos, files, notes, contacts, calendar, location, clipboard, steps and the app list are read only when you use a mini-app or tool that needs them. Screen capture and camera run only when you start them. It all stays in the app's private storage."
            )
        }
        if (showsUsageReporting) {
            item {
                PrivacyBlock(
                    "Beta update checks",
                    "Update checks only run when you tap the button. The check sends the package name and version to the beta server, which sees your IP and keeps normal logs. The download comes from the same server."
                )
            }
        }
        item {
            PrivacyBlock(
                "AI chat and model downloads",
                "ShallowFind sends your prompt and any attachment to the endpoint you pick. The default is DeepSeek, so their policy covers that request. A local model keeps it on the phone. Don't paste secrets into a cloud chat."
            )
        }
        if (showsUsageReporting) {
            item {
                PrivacyBlock(
                    "Optional usage report",
                    "Off by default. It carries a random install ID, app version, device model, Android version, CPU type, RAM and storage, permission states, mini-app opens and foreground time, Tower Defense plays, egg IDs, crash summaries and update timing. Never messages, photos, contacts, location, clipboard, file names or chat text. Server rows are deleted after 90 days. Clearing app data makes a new install ID."
                )
            }
        }
        item {
            PrivacyBlock(
                "Other services you open",
                "Weather, maps, search, email and similar mini-apps talk to their own providers. Their policy applies, not Stuff's."
            )
        }
        item {
            PrivacyBlock(
                "Your controls",
                if (showsUsageReporting) {
                    "Permissions live in Android settings. The Privacy section has the usage report switch and beta update consent. Clearing app data wipes settings, local chat and the install ID. Uninstalling wipes the app's files."
                } else {
                    "Permissions live in Android settings. Clearing app data wipes settings and local chat. Uninstalling wipes the app's files."
                }
            )
        }
    }
}

@Composable
private fun PrivacyBlock(title: String, body: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
private fun SettingsEntryCard(
    entry: SettingsCategoryEntry,
    onSelect: () -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Normal
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

private fun searchSectionTitle(key: String): String = when (key) {
    "apps" -> "Apps"
    "superhub" -> "SuperHub"
    "files" -> "Files"
    "notes" -> "Notes"
    "settings" -> "Settings"
    "math" -> "Calculator"
    "ask_ai" -> "Ask ShallowFind"
    "web" -> "Search web"
    else -> key
}

@Composable
private fun SearchSettingsSubmenu(
    order: List<String>,
    contentPadding: PaddingValues,
    onOrderChanged: (List<String>) -> Unit
) {
    var localOrder by remember(order) { mutableStateOf(order) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    val itemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { 68.dp.toPx() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Drag the handle to reorder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    val def = com.yilai.stuff.core.StuffHubState.DEFAULT_SEARCH_SECTION_ORDER
                    localOrder = def
                    onOrderChanged(def)
                }) {
                    Text("Reset")
                }
            }
        }
        items(localOrder.size, key = { localOrder[it] }) { index ->
            val key = localOrder[index]
            val isDragging = draggingKey == key
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        shadowElevation = if (isDragging) 12f else 0f
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${index + 1}. ${searchSectionTitle(key)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = "Drag to reorder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(28.dp)
                            .pointerInput(key) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingKey = key
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val curIdx = localOrder.indexOf(key)
                                        if (curIdx >= 0) {
                                            if (dragOffsetY > itemHeightPx * 0.6f && curIdx < localOrder.lastIndex) {
                                                localOrder = localOrder.toMutableList().apply {
                                                    add(curIdx + 1, removeAt(curIdx))
                                                }
                                                dragOffsetY -= itemHeightPx
                                            } else if (dragOffsetY < -itemHeightPx * 0.6f && curIdx > 0) {
                                                localOrder = localOrder.toMutableList().apply {
                                                    add(curIdx - 1, removeAt(curIdx))
                                                }
                                                dragOffsetY += itemHeightPx
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggingKey = null
                                        dragOffsetY = 0f
                                        onOrderChanged(localOrder)
                                    },
                                    onDragCancel = {
                                        draggingKey = null
                                        dragOffsetY = 0f
                                    }
                                )
                            }
                    )
                }
            }
        }
    }
}

private fun formatQuotaTokens(n: Int): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format("%.1fk", n / 1_000.0)
    else -> n.toString()
}

private fun formatQuotaReset(seconds: Double): String {
    if (seconds <= 0) return ""
    val mins = (seconds / 60).toInt()
    val hours = mins / 60
    val days = hours / 24
    return when {
        days > 0 -> "${days}d ${hours % 24}h"
        hours > 0 -> "${hours}h ${mins % 60}m"
        else -> "${mins.coerceAtLeast(1)}m"
    }
}

@Composable
private fun AiFeaturesSubmenu(
    hubState: com.yilai.stuff.core.StuffHubState,
    allMiniApps: List<com.yilai.stuff.core.MiniAppSpec>,
    contentPadding: PaddingValues,
    onToggleMaster: (Boolean) -> Unit,
    onToggleApp: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        com.yilai.stuff.core.StuffAiBroker.refreshUsage(context)
    }

    val topApps = remember(hubState.aiWeeklyUsageByApp, allMiniApps) {
        hubState.aiWeeklyUsageByApp.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .take(3)
    }
    val weeklyDenominator = hubState.aiWeekLimit.takeIf { it > 0 }
        ?: hubState.aiWeeklyUsageByApp.values.sum().coerceAtLeast(1)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable AI features", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Shared ShallowFind backend for summaries, rewrites, and predictions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = hubState.aiFeaturesEnabled, onCheckedChange = onToggleMaster)
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Usage limits", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (hubState.aiFiveHourLimit <= 0 && hubState.aiWeekLimit <= 0) {
                        Text(
                            "Sign in to ShallowFind to sync hourly and weekly quota limits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        AiUsageBar(
                            label = "Hourly limit",
                            used = hubState.aiFiveHourTokens,
                            limit = hubState.aiFiveHourLimit,
                            resetInSeconds = hubState.aiFiveHourResetIn
                        )
                        AiUsageBar(
                            label = "Weekly limit",
                            used = hubState.aiWeekTokens,
                            limit = hubState.aiWeekLimit,
                            resetInSeconds = hubState.aiWeekResetIn
                        )
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Top quota-heavy mini-apps (weekly)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (topApps.isEmpty()) {
                        Text(
                            "No AI usage recorded this week yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        topApps.forEachIndexed { idx, (appId, tokens) ->
                            val label = allMiniApps.firstOrNull { it.id == appId }?.name ?: appId
                            val pct = ((tokens.toFloat() / weeklyDenominator) * 100f).coerceIn(0f, 100f)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${idx + 1}. $label",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "${formatQuotaTokens(tokens)} (${String.format("%.1f", pct)}%)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Per-app AI access", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    allMiniApps.forEachIndexed { idx, spec ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val enabled = spec.id !in hubState.aiDisabledAppIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(spec.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val appTokens = hubState.aiWeeklyUsageByApp[spec.id] ?: 0
                                if (appTokens > 0) {
                                    Text(
                                        "${formatQuotaTokens(appTokens)} tokens this week",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = enabled,
                                enabled = hubState.aiFeaturesEnabled,
                                onCheckedChange = { onToggleApp(spec.id, it) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiUsageBar(
    label: String,
    used: Int,
    limit: Int,
    resetInSeconds: Double
) {
    val pct = if (limit > 0) (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f) else 0f
    val reset = formatQuotaReset(resetInSeconds)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text(
                buildString {
                    append(String.format("%.1f%%", pct * 100f))
                    if (reset.isNotEmpty()) append(" • resets $reset")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { pct },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
        )
    }
}

@Composable
private fun StuffAccountSubmenu(
    hubState: com.yilai.stuff.core.StuffHubState,
    contentPadding: PaddingValues,
    onOpenAiFeatures: () -> Unit,
    onToggleAi: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val cardPrefs = remember { context.getSharedPreferences("stuff_my_contact_card", android.content.Context.MODE_PRIVATE) }
    var displayName by remember {
        mutableStateOf(
            hubState.accountDisplayName.ifBlank { cardPrefs.getString("name", "").orEmpty() }
        )
    }
    var cardPhone by remember { mutableStateOf(cardPrefs.getString("phone", "").orEmpty()) }
    var cardEmail by remember { mutableStateOf(cardPrefs.getString("email", "").orEmpty()) }
    var cardCompany by remember { mutableStateOf(cardPrefs.getString("company", "").orEmpty()) }

    var authUser by remember { mutableStateOf("") }
    var authPass by remember { mutableStateOf("") }
    var authBusy by remember { mutableStateOf(false) }
    var authMsg by remember { mutableStateOf<String?>(null) }
    var showRecover by remember { mutableStateOf(false) }
    var recoverCode by remember { mutableStateOf("") }
    var recoverPass by remember { mutableStateOf("") }
    var newRecoveryCode by remember { mutableStateOf<String?>(null) }

    var showChangePassword by remember { mutableStateOf(false) }
    var currentPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var passBusy by remember { mutableStateOf(false) }
    var passMsg by remember { mutableStateOf<String?>(null) }

    val signedInUser = hubState.aiAccountUsername.trim()
    val isSignedIn = signedInUser.isNotEmpty() && hubState.aiSessionToken.isNotBlank()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (isSignedIn) {
                        Text(
                            "Signed in as @$signedInUser",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val act = context as? androidx.fragment.app.FragmentActivity
                                    if (act != null) {
                                        val promptInfo = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                                            .setTitle("Verify identity")
                                            .setSubtitle("Authenticate to change your password")
                                            .setAllowedAuthenticators(
                                                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                                    androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                            )
                                            .build()
                                        val prompt = androidx.biometric.BiometricPrompt(
                                            act,
                                            androidx.core.content.ContextCompat.getMainExecutor(act),
                                            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                                    passMsg = null
                                                    currentPass = ""
                                                    newPass = ""
                                                    showChangePassword = true
                                                }
                                            }
                                        )
                                        prompt.authenticate(promptInfo)
                                    } else {
                                        showChangePassword = true
                                    }
                                }
                            ) { Text("Change password") }
                            TextButton(onClick = {
                                scope.launch { com.yilai.stuff.core.StuffAiBroker.signOut(context) }
                            }) { Text("Sign out") }
                        }
                    } else {
                        OutlinedTextField(
                            value = authUser,
                            onValueChange = { authUser = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (showRecover) {
                            OutlinedTextField(
                                value = recoverCode,
                                onValueChange = { recoverCode = it.uppercase() },
                                label = { Text("Recovery code") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = recoverPass,
                                onValueChange = { recoverPass = it },
                                label = { Text("New password") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = authPass,
                                onValueChange = { authPass = it },
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        authMsg?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (showRecover) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        authBusy = true
                                        authMsg = null
                                        scope.launch {
                                            val res = com.yilai.stuff.core.StuffAiBroker.recoverAccount(
                                                context = context,
                                                username = authUser,
                                                recoveryCode = recoverCode,
                                                newPassword = recoverPass,
                                                onRecoveryCode = { newRecoveryCode = it }
                                            )
                                            authBusy = false
                                            res.onFailure { authMsg = it.message ?: "Recovery failed" }
                                        }
                                    },
                                    enabled = !authBusy && authUser.isNotBlank() &&
                                        recoverCode.isNotBlank() && recoverPass.length >= 3
                                ) { Text(if (authBusy) "Recovering…" else "Recover account") }
                                TextButton(onClick = { showRecover = false; authMsg = null }) {
                                    Text("Back to sign in")
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        authBusy = true
                                        authMsg = null
                                        scope.launch {
                                            val res = com.yilai.stuff.core.StuffAiBroker.authenticate(
                                                context, authUser, authPass, isRegister = false,
                                                onRecoveryCode = { newRecoveryCode = it }
                                            )
                                            authBusy = false
                                            res.onFailure { authMsg = it.message ?: "Sign in failed" }
                                        }
                                    },
                                    enabled = !authBusy && authUser.isNotBlank() && authPass.isNotBlank()
                                ) { Text(if (authBusy) "Signing in…" else "Sign in") }
                                OutlinedButton(
                                    onClick = {
                                        authBusy = true
                                        authMsg = null
                                        scope.launch {
                                            val res = com.yilai.stuff.core.StuffAiBroker.authenticate(
                                                context, authUser, authPass, isRegister = true,
                                                onRecoveryCode = { newRecoveryCode = it }
                                            )
                                            authBusy = false
                                            res.onFailure { authMsg = it.message ?: "Registration failed" }
                                        }
                                    },
                                    enabled = !authBusy && authUser.isNotBlank() && authPass.isNotBlank()
                                ) { Text("Create account") }
                            }
                            TextButton(onClick = { showRecover = true; authMsg = null }) {
                                Text("Use a recovery code")
                            }
                        }

                    }
                        newRecoveryCode?.let { code ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Text(
                                "Recovery code",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                code,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Save this off the phone. It's the only way back in and won't be shown again.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = {
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                        as? android.content.ClipboardManager
                                    clipboard?.setPrimaryClip(
                                        android.content.ClipData.newPlainText("Stuff recovery code", code)
                                    )
                                    Toast.makeText(context, "Recovery code copied", Toast.LENGTH_SHORT).show()
                                }) { Text("Copy") }
                                TextButton(onClick = { newRecoveryCode = null }) { Text("I saved it") }
                            }
                        }
                }
            }
        }

        item {
            var devices by remember { mutableStateOf<List<com.yilai.stuff.core.StuffDevice>>(emptyList()) }
            var devicesLoading by remember { mutableStateOf(false) }
            var devicesReload by remember { mutableStateOf(0) }
            var pendingRevoke by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(signedInUser, devicesReload) {
                if (!isSignedIn) {
                    devices = emptyList()
                    return@LaunchedEffect
                }
                devicesLoading = true
                val listed = com.yilai.stuff.core.StuffAccountApi.listDevices(context)
                devices = listed?.devices.orEmpty()
                devicesLoading = false
                if (listed?.unauthorized == true) {
                    Toast.makeText(context, "Session expired, sign in again", Toast.LENGTH_SHORT).show()
                    com.yilai.stuff.core.StuffAiBroker.signOut(context)
                }
            }
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Devices", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (isSignedIn) {
                            TextButton(onClick = { devicesReload += 1 }) { Text("Refresh") }
                        }
                    }
                    when {
                        !isSignedIn -> Text(
                            "Sign in to see the devices attached to this account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        devicesLoading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        devices.isEmpty() -> Text(
                            "No devices have signed in yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> devices.forEachIndexed { index, device ->
                            if (index > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        device.alias + if (device.isThisDevice) " (this device)" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        buildString {
                                            append(device.platform)
                                            device.appVersion?.let { append(", ").append(it) }
                                            append(", ")
                                            append(if (device.online) "online now" else relativeSeen(device.lastSeen))
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                when {
                                    !device.hasToken -> Text(
                                        "Signed out",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    pendingRevoke == device.id -> Row {
                                        TextButton(onClick = {
                                            scope.launch {
                                                val ok = com.yilai.stuff.core.StuffAccountApi.revokeDevice(context, device.id)
                                                pendingRevoke = null
                                                devicesReload += 1
                                                if (!ok) {
                                                    Toast.makeText(context, "Could not sign that device out", Toast.LENGTH_SHORT).show()
                                                }
                                                if (device.isThisDevice && ok) {
                                                    com.yilai.stuff.core.StuffAiBroker.signOut(context)
                                                }
                                            }
                                        }) { Text("Confirm") }
                                        TextButton(onClick = { pendingRevoke = null }) { Text("Cancel") }
                                    }
                                    else -> TextButton(onClick = { pendingRevoke = device.id }) { Text("Sign out") }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Notifications", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    WidgetToggleRow(
                        title = "Stuff notifications",
                        subtitle = "Account alerts and messages sent to this device",
                        checked = hubState.pushEnabled,
                        onCheckedChange = { enabled ->
                            StuffHubPrefs.setPushEnabled(context, enabled)
                            if (enabled) {
                                val activity = context as? android.app.Activity
                                if (activity != null && !com.yilai.stuff.core.StuffPush.hasPostPermission(context)) {
                                    androidx.core.app.ActivityCompat.requestPermissions(
                                        activity,
                                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                                        9001
                                    )
                                }
                                scope.launch {
                                    com.yilai.stuff.core.StuffPush.registerDevice(context)
                                    com.yilai.stuff.core.StuffPush.schedule(context)
                                    com.yilai.stuff.core.StuffPush.pollNow(context)
                                }
                            } else {
                                com.yilai.stuff.core.StuffPush.cancel(context)
                            }
                        }
                    )
                    if (isSignedIn) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        var confirmSignOutAll by remember { mutableStateOf(false) }
                        if (confirmSignOutAll) {
                            Text(
                                "Revokes every device on @$signedInUser, including this phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val res = com.yilai.stuff.core.StuffAiBroker.signOutEverywhere(context)
                                            confirmSignOutAll = false
                                            res.onFailure {
                                                Toast.makeText(context, it.message ?: "Failed", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    )
                                ) { Text("Sign out everywhere") }
                                TextButton(onClick = { confirmSignOutAll = false }) { Text("Cancel") }
                            }
                        } else {
                            OutlinedButton(onClick = { confirmSignOutAll = true }) {
                                Text("Sign out every device")
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Look", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    WidgetToggleRow(
                        title = "Sync look across devices",
                        subtitle = "Theme, accent, palette and glass follow your account",
                        checked = hubState.profileSyncEnabled,
                        onCheckedChange = { enabled ->
                            StuffHubPrefs.setProfileSyncEnabled(context, enabled)
                            if (enabled && isSignedIn) {
                                scope.launch { com.yilai.stuff.core.StuffProfileSync.pull(context) }
                            }
                        }
                    )
                    if (isSignedIn && hubState.profileSyncEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        var syncMsg by remember { mutableStateOf<String?>(null) }
                        var syncing by remember { mutableStateOf(false) }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                enabled = !syncing,
                                onClick = {
                                    syncing = true
                                    syncMsg = null
                                    scope.launch {
                                        val pushed = runCatching { com.yilai.stuff.core.StuffProfileSync.push(context) }
                                            .getOrDefault(false)
                                        syncMsg = if (pushed) {
                                            "Pushed look to @$signedInUser"
                                        } else {
                                            "Could not reach the account"
                                        }
                                        syncing = false
                                    }
                                }
                            ) { Text(if (syncing) "Syncing..." else "Sync now") }
                            syncMsg?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Name & My Contact Card", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cardPhone,
                        onValueChange = { cardPhone = it },
                        label = { Text("Phone") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cardEmail,
                        onValueChange = { cardEmail = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cardCompany,
                        onValueChange = { cardCompany = it },
                        label = { Text("Company") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            cardPrefs.edit()
                                .putString("name", displayName.trim())
                                .putString("phone", cardPhone.trim())
                                .putString("email", cardEmail.trim())
                                .putString("company", cardCompany.trim())
                                .apply()
                            StuffHubPrefs.setAccountProfile(context, displayName = displayName.trim())
                            Toast.makeText(context, "Saved profile & contact card", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("Save") }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenAiFeatures)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("AI features", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                if (hubState.aiFeaturesEnabled) "Enabled • Tap for limits & per-app toggles"
                                else "Off • Tap for options",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "AI features options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = hubState.aiFeaturesEnabled,
                        onCheckedChange = onToggleAi
                    )
                }
            }
        }
    }

    if (showChangePassword) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showChangePassword = false },
            title = "Change password",
            primaryLabel = if (passBusy) "Updating..." else "Update",
            primaryEnabled = !passBusy && currentPass.isNotBlank() && newPass.isNotBlank(),
            onPrimaryClick = {
                passBusy = true
                passMsg = null
                scope.launch {
                    val res = com.yilai.stuff.core.StuffAiBroker.changePassword(context, currentPass, newPass)
                    passBusy = false
                    res.fold(
                        onSuccess = {
                            showChangePassword = false
                            Toast.makeText(context, "Password updated", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { passMsg = it.message ?: "Failed to update password" }
                    )
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showChangePassword = false },
        ) {
            OutlinedTextField(
                value = currentPass,
                onValueChange = { currentPass = it },
                label = { Text("Current password") },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = newPass,
                onValueChange = { newPass = it },
                label = { Text("New password") },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            passMsg?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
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
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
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

private fun relativeSeen(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return "never seen"
    val diff = (System.currentTimeMillis() / 1000L - epochSeconds).coerceAtLeast(0L)
    return when {
        diff < 60 -> "just now"
        diff < 3600 -> "${diff / 60} min ago"
        diff < 86_400 -> "${diff / 3600} h ago"
        diff < 604_800 -> "${diff / 86_400} d ago"
        else -> "${diff / 604_800} w ago"
    }
}

@Composable
private fun WidgetToggleRow(    title: String,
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
    "com.yilai.ai" to "ShallowFind",
    "com.yilai.calculator" to "Calculator",
    "com.yilai.camera" to "Camera",
    "com.yilai.che1" to "车",
    "com.yilai.clock" to "Clock",
    "com.yilai.files" to "Files",
    "com.yilai.hotspot" to "Hotspot",
    "com.yilai.keyboard" to "The Keyboard",
    "com.yilai.lan" to "Lan Browser",
    "com.yilai.launcher" to "Launcher",
    "com.yilai.pao" to "跑",
    "com.yilai.particles" to "Particles",
    "com.yilai.photos" to "Photos",
    "com.yilai.screentime" to "Screen Time",
    "com.yilai.towerdefense" to "TD",
)


private data class StuffStorageBreakdown(
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long
) {
    val total: Long get() = appBytes + dataBytes + cacheBytes
}

private fun readStuffStorage(context: android.content.Context): StuffStorageBreakdown {
    val fromSystem = runCatching {
        val statsManager = context.getSystemService(StorageStatsManager::class.java)
        val storageManager = context.getSystemService(StorageManager::class.java)
        val uuid = storageManager?.let { runCatching { StorageManager.UUID_DEFAULT }.getOrNull() }
        val stats = statsManager.queryStatsForUid(
            uuid ?: StorageManager.UUID_DEFAULT,
            Process.myUid()
        )
        StuffStorageBreakdown(stats.appBytes, stats.dataBytes, stats.cacheBytes)
    }.getOrNull()
    if (fromSystem != null) return fromSystem

    fun File.sizeRecursive(): Long =
        if (!exists()) 0L else walkTopDown().filter { it.isFile }.sumOf { it.length() }

    val dataDir = context.filesDir.parentFile
    val appBytes = runCatching { context.packageManager.getApplicationInfo(context.packageName, 0).sourceDir }
        .getOrNull()
        ?.let { java.io.File(it).length() }
        ?: 0L
    val cacheBytes = (context.cacheDir.sizeRecursive() + (context.externalCacheDir?.sizeRecursive() ?: 0L))
    val dataBytes = ((dataDir?.sizeRecursive() ?: 0L) - cacheBytes).coerceAtLeast(0L)
    return StuffStorageBreakdown(appBytes, dataBytes, cacheBytes)
}

@Composable
private fun StuffStorageCard() {
    val context = LocalContext.current
    var breakdown by remember { mutableStateOf<StuffStorageBreakdown?>(null) }
    LaunchedEffect(Unit) {
        breakdown = withContext(Dispatchers.IO) { readStuffStorage(context) }
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Stuff storage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            val current = breakdown
            if (current == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    formatBytes(current.total),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Normal
                )
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    StorageStat("App", current.appBytes)
                    StorageStat("Data", current.dataBytes)
                    StorageStat("Cache", current.cacheBytes)
                }
            }
        }
    }
}


@Composable
private fun LiquidGlassSettingsCard(
    darkness: Float,
    blurDp: Float,
    onDarknessChange: (Float) -> Unit,
    onBlurChange: (Float) -> Unit
) {
    var localDarkness by remember(darkness) { mutableStateOf(darkness) }
    var localBlur by remember(blurDp) { mutableStateOf(blurDp) }
    val solidPercent = (((localDarkness - 0.15f) / 0.75f) * 100f).toInt().coerceIn(0, 100)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Liquid Glass", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Pane", style = MaterialTheme.typography.bodyMedium)
                Text("$solidPercent% solid", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = localDarkness,
                onValueChange = { localDarkness = it },
                valueRange = 0.15f..0.90f,
                onValueChangeFinished = { onDarknessChange(localDarkness) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Clear", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Solid", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Blur", style = MaterialTheme.typography.bodyMedium)
                Text("${localBlur.toInt()} dp", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = localBlur,
                onValueChange = { localBlur = it },
                valueRange = 0f..30f,
                onValueChangeFinished = { onBlurChange(localBlur) }
            )
        }
    }
}

@Composable
private fun StorageStat(label: String, bytes: Long) {
    Column {
        Text(formatBytes(bytes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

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
                Text("Old individual apps", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { refreshTick++ }) { Text("Refresh") }
            }
            if (installedLegacy.isEmpty()) {
                Text(
                    "None found.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Uninstall the old standalone apps:",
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


/**
 * One row in the settings search list. Kept as a plain glass row so the bar stays the only
 * chrome on screen.
 */
@Composable
private fun HubSearchResultRow(
    label: String,
    kind: String?,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        icon()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (kind != null) {
                Text(
                    text = kind,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
