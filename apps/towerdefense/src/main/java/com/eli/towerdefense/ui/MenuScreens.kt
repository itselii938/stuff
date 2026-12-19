package com.eli.towerdefense.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.towerdefense.core.model.EnemyCatalog
import com.eli.towerdefense.core.model.GameSettings
import com.eli.towerdefense.core.model.MapCatalog
import com.eli.towerdefense.core.model.MapDefinition
import com.eli.towerdefense.core.model.MapProgress
import com.eli.towerdefense.core.model.TowerCatalog
import com.eli.towerdefense.domain.TowerDefenseDomain
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffPopup
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSectionLabel

internal object TowerDefensePrefs {
    private const val PREF_NAME = "tower_defense_v3"

    fun loadProgressMap(context: Context): Map<Int, MapProgress> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return MapCatalog.MAPS.associate { map ->
            map.index to MapProgress(
                beaten = prefs.getBoolean("map_beaten_${map.index}", false),
                stars = prefs.getInt("map_stars_${map.index}", 0),
                bestWave = prefs.getInt("map_wave_${map.index}", 0),
                bestLives = prefs.getInt("map_lives_${map.index}", 0)
            )
        }
    }

    fun isMapUnlocked(mapIndex: Int, progress: Map<Int, MapProgress>): Boolean {
        val map = MapCatalog.MAPS.firstOrNull { it.index == mapIndex } ?: return true
        if (map.isSandbox) return true
        val prev = MapCatalog.previousCampaignMapIndex(mapIndex) ?: return true
        return progress[prev]?.beaten == true
    }

    fun loadSettings(context: Context): GameSettings {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return GameSettings(
            sfxVolume = prefs.getFloat("set_sfx", 0.85f).coerceIn(0f, 1f),
            musicVolume = prefs.getFloat("set_bgm", 0.65f).coerceIn(0f, 1f),
            hapticsEnabled = prefs.getBoolean("set_haptics", true),
            panicButtonEnabled = prefs.getBoolean("set_panic", true),
            autoStartWaves = prefs.getBoolean("set_autowave", false)
        )
    }

    fun saveSettings(context: Context, settings: GameSettings) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat("set_sfx", settings.sfxVolume.coerceIn(0f, 1f))
            .putFloat("set_bgm", settings.musicVolume.coerceIn(0f, 1f))
            .putBoolean("set_haptics", settings.hapticsEnabled)
            .putBoolean("set_panic", settings.panicButtonEnabled)
            .putBoolean("set_autowave", settings.autoStartWaves)
            .apply()
    }

    fun resetProgress(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val ed = prefs.edit()
        for (i in 0 until 40) {
            ed.remove("map_beaten_$i")
            ed.remove("map_stars_$i")
            ed.remove("map_wave_$i")
            ed.remove("map_lives_$i")
        }
        ed.apply()
    }
}

@Composable
internal fun MainMenuScreen(
    progress: Map<Int, MapProgress>,
    onQuickDeploy: (Int) -> Unit,
    onOpenMapSelect: (sandboxTab: Boolean) -> Unit,
    onOpenFieldManual: () -> Unit,
    onOpenSettings: () -> Unit,
    onBackToShell: () -> Unit
) {
    val summary = remember(progress) { TowerDefenseDomain.campaignOpsSummary(progress) }
    val nextOpIdx = remember(progress) { TowerDefenseDomain.nextPlayableCampaignIndex(progress) }
    val nextMap = remember(nextOpIdx) { MapCatalog.MAPS.first { it.index == nextOpIdx } }

    StuffMiniAppScreen(
        title = "Tower Defense",
        subtitle = "${summary.completedOps}/${summary.totalOps} Ops · ${summary.earnedStars}/${summary.maxStars} Stars",
        onBack = onBackToShell,
        state = StuffScreenState.Ready
    ) {
        item(key = "hero") {
            Card(
                shape = StuffRadii.largeShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StuffSectionLabel("Next operation")
                    Text(
                        text = nextMap.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${nextMap.waves.size} waves · ${nextMap.theme.label} · ${nextMap.subtitle}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StuffGlassPillButton(
                        label = "Deploy operation",
                        leadingIcon = Icons.Rounded.PlayArrow,
                        onClick = { onQuickDeploy(nextMap.index) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "nav_list") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StuffSectionLabel("Command")
                StuffListRow(
                    title = "Campaign operations",
                    subtitle = "${summary.completedOps} of ${summary.totalOps} cleared",
                    leading = { Icon(Icons.Rounded.Map, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { onOpenMapSelect(false) }
                )
                StuffListRow(
                    title = "Sandbox proving grounds",
                    subtitle = "Free-build testing with custom enemy spawns",
                    leading = { Icon(Icons.Rounded.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { onOpenMapSelect(true) }
                )
                StuffListRow(
                    title = "Field manual",
                    subtitle = "Towers, branches, and enemy Intel",
                    leading = { Icon(Icons.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = onOpenFieldManual
                )
                StuffListRow(
                    title = "Settings",
                    subtitle = "Audio, haptics, auto-wave, and panic button",
                    leading = { Icon(Icons.Rounded.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = onOpenSettings
                )
            }
        }
    }
}

@Composable
internal fun MapSelectScreen(
    progress: Map<Int, MapProgress>,
    initialSandboxTab: Boolean,
    onSelectMap: (Int) -> Unit,
    onBack: () -> Unit
) {
    var showSandbox by remember(initialSandboxTab) { mutableStateOf(initialSandboxTab) }
    val maps = remember(showSandbox) {
        val indices = if (showSandbox) TowerDefenseDomain.SANDBOX_INDICES else TowerDefenseDomain.CAMPAIGN_INDICES
        indices.mapNotNull { idx -> MapCatalog.MAPS.firstOrNull { it.index == idx } }
    }

    StuffMiniAppScreen(
        title = "Operations",
        subtitle = if (showSandbox) "Sandbox maps" else "${TowerDefenseDomain.CAMPAIGN_INDICES.size} campaign operations",
        onBack = onBack,
        state = StuffScreenState.Ready,
        bottomBar = {
            StuffFloatingPillRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                StuffGlassSegmentTab(
                    label = "Campaign",
                    selected = !showSandbox,
                    onClick = { showSandbox = false }
                )
                StuffGlassSegmentTab(
                    label = "Sandbox",
                    selected = showSandbox,
                    onClick = { showSandbox = true }
                )
            }
        }
    ) {
        items(maps, key = { it.index }) { map ->
            val unlocked = TowerDefensePrefs.isMapUnlocked(map.index, progress)
            val mapProg = progress[map.index] ?: MapProgress()
            MapSelectCard(
                map = map,
                unlocked = unlocked,
                stars = mapProg.stars,
                onClick = { if (unlocked) onSelectMap(map.index) }
            )
        }
    }
}

@Composable
private fun MapSelectCard(
    map: MapDefinition,
    unlocked: Boolean,
    stars: Int,
    onClick: () -> Unit
) {
    Card(
        shape = StuffRadii.mediumShape,
        colors = CardDefaults.cardColors(
            containerColor = if (unlocked) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .clip(StuffRadii.mediumShape)
            .clickable(enabled = unlocked, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = map.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (map.isSandbox) {
                        "Sandbox · ${map.theme.label}"
                    } else {
                        "${map.waves.size} waves · Difficulty ${map.difficulty} · ${map.theme.label}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = map.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
            Spacer(Modifier.width(12.dp))
            if (!unlocked) {
                Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (!map.isSandbox) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (s in 1..3) {
                        Icon(
                            imageVector = if (s <= stars) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = null,
                            tint = if (s <= stars) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FieldManualScreen(onBack: () -> Unit) {
    var showEnemies by remember { mutableStateOf(false) }

    StuffMiniAppScreen(
        title = "Field Manual",
        subtitle = if (showEnemies) "Hostile units" else "Defense towers",
        onBack = onBack,
        state = StuffScreenState.Ready,
        bottomBar = {
            StuffFloatingPillRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                StuffGlassSegmentTab(label = "Towers", selected = !showEnemies, onClick = { showEnemies = false })
                StuffGlassSegmentTab(label = "Enemies", selected = showEnemies, onClick = { showEnemies = true })
            }
        }
    ) {
        if (!showEnemies) {
            items(TowerCatalog.ORDERED, key = { it.id.name }) { def ->
                Card(
                    shape = StuffRadii.mediumShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 5.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = StuffRadii.smallShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            TowerVectorIcon(
                                towerId = def.id,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${def.id.displayName} · \$${def.baseCost}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(def.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "Tier 4: ${def.branchA.branch.displayName} / ${def.branchB.branch.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        } else {
            items(EnemyCatalog.ORDERED, key = { it.id.name }) { def ->
                Card(
                    shape = StuffRadii.mediumShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 5.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${def.id.displayName} · HP ${def.maxHp.toInt()} · +\$${def.reward}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(def.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TdSettingsScreen(
    initialSettings: GameSettings,
    onSettingsChanged: (GameSettings) -> Unit,
    onResetProgress: () -> Unit,
    onBack: () -> Unit
) {
    var settings by remember(initialSettings) { mutableStateOf(initialSettings) }
    var showResetConfirm by remember { mutableStateOf(false) }

    fun update(next: GameSettings) {
        settings = next
        onSettingsChanged(next)
    }

    StuffMiniAppScreen(
        title = "Settings",
        subtitle = "Tower Defense preferences",
        onBack = onBack,
        state = StuffScreenState.Ready
    ) {
        item(key = "settings_body") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    shape = StuffRadii.mediumShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("SFX volume (${(settings.sfxVolume * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                        Slider(
                            value = settings.sfxVolume,
                            onValueChange = { update(settings.copy(sfxVolume = it)) }
                        )
                        Text("Music volume (${(settings.musicVolume * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                        Slider(
                            value = settings.musicVolume,
                            onValueChange = { update(settings.copy(musicVolume = it)) }
                        )
                    }
                }

                SettingSwitchRow("Haptics", "Vibrate on placements and boss alerts", settings.hapticsEnabled) {
                    update(settings.copy(hapticsEnabled = it))
                }
                SettingSwitchRow("Auto-start waves", "Automatically begin next wave after short countdown", settings.autoStartWaves) {
                    update(settings.copy(autoStartWaves = it))
                }
                SettingSwitchRow("Panic button", "Volume Down hides the game immediately", settings.panicButtonEnabled) {
                    update(settings.copy(panicButtonEnabled = it))
                }

                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reset campaign progress", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showResetConfirm) {
        StuffPopup(
            onDismissRequest = { showResetConfirm = false },
            title = "Reset campaign progress?",
            message = "All cleared operations and earned stars will be cleared.",
            primaryLabel = "Reset",
            destructive = true,
            onPrimaryClick = {
                showResetConfirm = false
                onResetProgress()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showResetConfirm = false }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        shape = StuffRadii.mediumShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
