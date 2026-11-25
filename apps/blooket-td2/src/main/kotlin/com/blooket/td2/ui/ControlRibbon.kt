package com.blooket.td2.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blooket.td2.data.AgentDecision
import com.blooket.td2.data.LiveGameState

@Composable
fun ControlRibbon(
    gameState: LiveGameState,
    decision: AgentDecision?,
    activeModelId: String,
    availableModels: List<String>,
    isAutoPilot: Boolean,
    onToggleAutoPilot: (Boolean) -> Unit,
    onModelSelected: (String) -> Unit,
    onManualDoneClicked: () -> Unit,
    onResetBoardClicked: () -> Unit,
    onSpeedMultiplierClicked: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(true) }
    var showModelMenu by remember { mutableStateOf(false) }
    var currentSpeed by remember { mutableStateOf(1.0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .background(
                    color = Color(0xDD121420),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // Header Row: Model selector, Collapse button, Auto-Pilot toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Map / Model selector pill
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(Color(0xFF2A2D40), RoundedCornerShape(8.dp))
                            .clickable { showModelMenu = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "🧠 ${activeModelId.take(18)}",
                            color = Color(0xFF00FFCC),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    DropdownMenu(
                        expanded = showModelMenu,
                        onDismissRequest = { showModelMenu = false }
                    ) {
                        availableModels.forEach { modelName ->
                            DropdownMenuItem(
                                text = { Text(modelName, fontSize = 13.sp) },
                                onClick = {
                                    onModelSelected(modelName)
                                    showModelMenu = false
                                }
                            )
                        }
                    }
                }

                // Stats badge: Round, Coins, Lives
                Text(
                    text = "R${gameState.round} • $${gameState.coins} • ♥${gameState.lives}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                // Auto-Pilot toggle
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isAutoPilot) "AUTO" else "HUD",
                        color = if (isAutoPilot) Color(0xFF00FFCC) else Color(0xFFAAAAAA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Switch(
                        checked = isAutoPilot,
                        onCheckedChange = onToggleAutoPilot,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF00FFCC),
                            checkedTrackColor = Color(0xFF005544)
                        )
                    )
                }

                // Expand / Minimize toggle
                Text(
                    text = if (isExpanded) "▲" else "▼",
                    color = Color(0xFFAAAAAA),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { isExpanded = !isExpanded }
                        .padding(4.dp)
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    // Recommendation line
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val recommendationText = when (decision) {
                            is AgentDecision.Place -> {
                                val affordStr = if (decision.isAffordable) "Ready" else "Saving"
                                "👉 Place ${decision.blookName} at (${decision.row}, ${decision.col}) • $${decision.cost} ($affordStr)"
                            }
                            is AgentDecision.Upgrade -> {
                                val affordStr = if (decision.isAffordable) "Ready" else "Saving"
                                "⬆️ Upgrade ${decision.blookName} to T${decision.nextTier} at (${decision.row}, ${decision.col}) • $${decision.cost} ($affordStr)"
                            }
                            is AgentDecision.ChangeTarget -> {
                                "🎯 Set ${decision.blookName} at (${decision.row}, ${decision.col}) to mode ${decision.newTargetMode}"
                            }
                            is AgentDecision.Sell -> {
                                "💰 Sell ${decision.blookName} at (${decision.row}, ${decision.col}) for +$${decision.refund}"
                            }
                            is AgentDecision.Pass -> {
                                "⏸️ ${decision.reason}"
                            }
                            null -> "Waiting for game..."
                        }

                        Text(
                            text = recommendationText,
                            color = when (decision) {
                                is AgentDecision.Place -> if (decision.isAffordable) Color(0xFF00FFCC) else Color(0xFFFF9900)
                                is AgentDecision.Upgrade -> if (decision.isAffordable) Color(0xFFFFD700) else Color(0xFFFF8800)
                                is AgentDecision.Sell -> Color(0xFFFF4466)
                                else -> Color.White
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        // Manual Done button
                        Button(
                            onClick = onManualDoneClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF225544)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            Text("✓ Done", fontSize = 11.sp, color = Color.White)
                        }

                        // Reset button
                        Button(
                            onClick = onResetBoardClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF442222)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            Text("↺", fontSize = 11.sp, color = Color.White)
                        }

                        // Speed button
                        Button(
                            onClick = {
                                val nextSpeed = when (currentSpeed) {
                                    1.0f -> 2.0f
                                    2.0f -> 4.0f
                                    else -> 1.0f
                                }
                                currentSpeed = nextSpeed
                                onSpeedMultiplierClicked(nextSpeed)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333355)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            Text("${currentSpeed.toInt()}x", fontSize = 11.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
