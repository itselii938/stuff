package com.eli.towerdefense.ui

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import com.eli.towerdefense.core.model.BranchId
import com.eli.towerdefense.core.model.EnemyId
import com.eli.towerdefense.core.model.MapCatalog
import com.eli.towerdefense.core.model.TowerCatalog
import com.eli.towerdefense.domain.BattleCommand
import com.eli.towerdefense.domain.SelectedObstacleSnapshot
import com.eli.towerdefense.domain.SelectedTowerSnapshot
import com.eli.towerdefense.domain.TowerDefenseDomain
import com.eli.towerdefense.gl.BattlefieldFragment
import com.eli.towerdefense.gl.BattlefieldSession
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffPopup
import com.yilai.stuff.core.StuffRadii

@Composable
internal fun BattlefieldScreen(
    mapIndex: Int,
    onExitToMenu: () -> Unit,
    onOpenNextMap: (Int) -> Unit
) {
    val context = LocalContext.current
    val hud by BattlefieldSession.hudState.collectAsState()
    var sandboxEnemyIndex by remember { mutableIntStateOf(0) }
    var sandboxDrawerOpen by remember { mutableStateOf(false) }

    BackHandler {
        if (hud.placementTowerId != null || hud.selectedTower != null || hud.selectedObstacle != null) {
            BattlefieldSession.send(BattleCommand.ClearSelection)
        } else {
            BattlefieldSession.send(BattleCommand.SetPaused(!hud.isPaused))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val containerId = View.generateViewId()
                FragmentContainerView(ctx).apply {
                    id = containerId
                    post {
                        val fm = (ctx as? FragmentActivity)?.supportFragmentManager
                        if (fm != null && fm.findFragmentById(containerId) == null) {
                            BattlefieldSession.requestedMapIndex = mapIndex
                            fm.beginTransaction()
                                .replace(containerId, BattlefieldFragment())
                                .commitNowAllowingStateLoss()
                        }
                    }
                }
            }
        )

        // Top HUD bar: left status pill, right action circles
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StuffLiquidGlassSurface(
                shape = StuffRadii.pillShape,
                variant = StuffGlassVariant.REGULAR
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Lives",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("${hud.lives}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = if (hud.isSandbox && hud.sandboxInfiniteCash) "\$INF" else "\$${hud.cash}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (hud.isSandbox) "Wave ${hud.currentWave}" else "W${hud.currentWave}/${hud.totalWaves}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hud.isSandbox) {
                    StuffLiquidGlassSurface(
                        shape = StuffRadii.pillShape,
                        variant = StuffGlassVariant.REGULAR,
                        modifier = Modifier
                            .clip(StuffRadii.pillShape)
                            .clickable { sandboxDrawerOpen = !sandboxDrawerOpen }
                    ) {
                        Text(
                            text = "Spawn",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    StuffGlassIconButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = if (hud.isWaveActive) "Wave active" else "Call wave",
                        onClick = { BattlefieldSession.send(BattleCommand.StartOrCallWave) }
                    )
                }
                StuffGlassIconButton(
                    icon = Icons.Rounded.FastForward,
                    contentDescription = "Speed ${hud.speedMultiplier}x",
                    onClick = { BattlefieldSession.send(BattleCommand.ToggleSpeed) }
                )
                StuffGlassIconButton(
                    icon = Icons.Rounded.Pause,
                    contentDescription = "Pause",
                    onClick = { BattlefieldSession.send(BattleCommand.SetPaused(true)) }
                )
            }
        }

        // Sandbox drawer
        if (hud.isSandbox && sandboxDrawerOpen) {
            val enemies = EnemyId.entries
            val chosen = enemies[sandboxEnemyIndex % enemies.size]
            StuffLiquidGlassSurface(
                shape = StuffRadii.largeShape,
                variant = StuffGlassVariant.REGULAR,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 64.dp, end = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Sandbox spawner", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { sandboxEnemyIndex = (sandboxEnemyIndex + 1) % enemies.size }) {
                        Text("Enemy: ${chosen.displayName}")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { BattlefieldSession.send(BattleCommand.SpawnSandboxEnemy(chosen, 6, 0.7f)) }) {
                            Text("Send x6")
                        }
                        OutlinedButton(onClick = { BattlefieldSession.send(BattleCommand.ToggleSandboxCash) }) {
                            Text(if (hud.sandboxInfiniteCash) "Cash: INF" else "Cash: Normal")
                        }
                    }
                }
            }
        }

        // Bottom dock + contextual inspector
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            hud.selectedTower?.let { tower ->
                TowerInspectorCard(
                    tower = tower,
                    cash = hud.cash,
                    infiniteCash = hud.isSandbox && hud.sandboxInfiniteCash
                )
            }

            hud.selectedObstacle?.let { obs ->
                ObstacleClearCard(
                    obstacle = obs,
                    cash = hud.cash,
                    infiniteCash = hud.isSandbox && hud.sandboxInfiniteCash
                )
            }

            if (hud.placementTowerId != null) {
                Surface(
                    shape = StuffRadii.pillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tap a build pad to place ${hud.placementTowerId!!.displayName}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { BattlefieldSession.send(BattleCommand.ClearSelection) }) {
                            Text("Cancel")
                        }
                    }
                }
            }

            StuffLiquidGlassSurface(
                shape = StuffRadii.largeShape,
                variant = StuffGlassVariant.REGULAR
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TowerCatalog.ORDERED.forEach { def ->
                        val selected = hud.placementTowerId == def.id
                        val affordable = (hud.isSandbox && hud.sandboxInfiniteCash) || hud.cash >= def.baseCost
                        Surface(
                            shape = StuffRadii.mediumShape,
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                            },
                            modifier = Modifier
                                .clip(StuffRadii.mediumShape)
                                .clickable {
                                    BattlefieldSession.send(BattleCommand.SelectPlacement(def.id))
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                TowerVectorIcon(
                                    towerId = def.id,
                                    tint = if (affordable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                Text(
                                    text = def.id.displayName.substringBefore(' '),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (affordable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "\$${def.baseCost}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (affordable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (hud.isPaused && !hud.isWin && !hud.isLose) {
        StuffPopup(
            onDismissRequest = { BattlefieldSession.send(BattleCommand.SetPaused(false)) },
            title = "Paused",
            message = "${hud.mapName} · Wave ${hud.currentWave}/${hud.totalWaves}",
            primaryLabel = "Resume",
            onPrimaryClick = { BattlefieldSession.send(BattleCommand.SetPaused(false)) },
            secondaryLabel = "Restart",
            onSecondaryClick = { BattlefieldSession.send(BattleCommand.RestartMap) },
            tertiaryLabel = "Operations menu",
            onTertiaryClick = onExitToMenu
        )
    }

    if (hud.isWin) {
        val nextIdx = remember(hud.mapIndex) { TowerDefenseDomain.nextCampaignMapIndex(hud.mapIndex) }
        StuffPopup(
            onDismissRequest = onExitToMenu,
            title = "Operation complete",
            message = "${hud.mapName} cleared with ${hud.lives} lives (${hud.earnedStars}/3 stars).",
            primaryLabel = if (nextIdx != null) "Next operation" else "Operations menu",
            onPrimaryClick = {
                if (nextIdx != null) {
                    BattlefieldSession.send(BattleCommand.LoadMap(nextIdx))
                    onOpenNextMap(nextIdx)
                } else {
                    onExitToMenu()
                }
            },
            secondaryLabel = "Replay",
            onSecondaryClick = { BattlefieldSession.send(BattleCommand.RestartMap) },
            tertiaryLabel = "Operations menu",
            onTertiaryClick = onExitToMenu
        )
    }

    if (hud.isLose) {
        StuffPopup(
            onDismissRequest = onExitToMenu,
            title = "Base breached",
            message = "Defenses fell on Wave ${hud.currentWave} of ${hud.mapName}.",
            primaryLabel = "Retry operation",
            onPrimaryClick = { BattlefieldSession.send(BattleCommand.RestartMap) },
            secondaryLabel = "Operations menu",
            onSecondaryClick = onExitToMenu
        )
    }
}

@Composable
private fun TowerInspectorCard(
    tower: SelectedTowerSnapshot,
    cash: Int,
    infiniteCash: Boolean
) {
    StuffLiquidGlassSurface(
        shape = StuffRadii.largeShape,
        variant = StuffGlassVariant.REGULAR,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TowerVectorIcon(
                    towerId = tower.towerId,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${tower.displayName} (Tier ${tower.tier})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Kills ${tower.kills} · Target ${tower.priority.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { BattlefieldSession.send(BattleCommand.CyclePriority) }) {
                    Text(tower.priority.label)
                }
                IconButton(onClick = { BattlefieldSession.send(BattleCommand.ClearSelection) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close inspector", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (tower.canUpgradeStandard && tower.standardUpgradeCost != null) {
                    val canAfford = infiniteCash || cash >= tower.standardUpgradeCost
                    Button(
                        onClick = { BattlefieldSession.send(BattleCommand.UpgradeSelected(BranchId.NONE)) },
                        enabled = canAfford
                    ) {
                        Icon(Icons.Rounded.Upgrade, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Upgrade \$${tower.standardUpgradeCost}")
                    }
                }
                if (tower.branchA != null && tower.branchACost != null) {
                    val canAfford = infiniteCash || cash >= tower.branchACost
                    Button(
                        onClick = { BattlefieldSession.send(BattleCommand.UpgradeSelected(tower.branchA)) },
                        enabled = canAfford
                    ) {
                        Text("${tower.branchA.displayName} \$${tower.branchACost}")
                    }
                }
                if (tower.branchB != null && tower.branchBCost != null) {
                    val canAfford = infiniteCash || cash >= tower.branchBCost
                    Button(
                        onClick = { BattlefieldSession.send(BattleCommand.UpgradeSelected(tower.branchB)) },
                        enabled = canAfford
                    ) {
                        Text("${tower.branchB.displayName} \$${tower.branchBCost}")
                    }
                }
                OutlinedButton(onClick = { BattlefieldSession.send(BattleCommand.SellSelected) }) {
                    Icon(Icons.Rounded.Sell, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sell +\$${tower.sellRefund}")
                }
            }
        }
    }
}

@Composable
private fun ObstacleClearCard(
    obstacle: SelectedObstacleSnapshot,
    cash: Int,
    infiniteCash: Boolean
) {
    val canAfford = infiniteCash || cash >= obstacle.clearCost
    StuffLiquidGlassSurface(
        shape = StuffRadii.largeShape,
        variant = StuffGlassVariant.REGULAR,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Blocked build pad", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Clear obstacle for \$${obstacle.clearCost}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                onClick = { BattlefieldSession.send(BattleCommand.ClearSelectedObstacle) },
                enabled = canAfford
            ) {
                Text("Clear \$${obstacle.clearCost}")
            }
            IconButton(onClick = { BattlefieldSession.send(BattleCommand.ClearSelection) }) {
                Icon(Icons.Rounded.Close, contentDescription = "Close")
            }
        }
    }
}
