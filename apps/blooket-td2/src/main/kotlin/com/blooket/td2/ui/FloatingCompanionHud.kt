package com.blooket.td2.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blooket.td2.data.AgentDecision
import com.blooket.td2.data.LiveGameState
import com.blooket.td2.sync.CleanModelInfo
import kotlin.math.roundToInt

@Composable
fun FloatingCompanionHud(
    gameState: LiveGameState,
    decision: AgentDecision?,
    activeModel: CleanModelInfo?,
    isAutoPilot: Boolean,
    onToggleAutoPilot: (Boolean) -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onLaunchTargetSet: () -> Unit,
    onLaunchSoloTD2: () -> Unit,
    onManualDoneClicked: () -> Unit,
    onResetBoardClicked: () -> Unit,
    onSpeedMultiplierClicked: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    var currentSpeed by remember { mutableStateOf(1.0f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .padding(top = 6.dp, end = 48.dp)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .wrapContentSize()
    ) {
        if (!isExpanded) {
            // === MINIMIZED ULTRA-COMPACT GAMER PILL (Zero Obstruction & Draggable) ===
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Color(0xF217191C), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(0x338AB4F8), RoundedCornerShape(20.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            // Safe clamp to keep pill within screen bounds
                            offsetX = (offsetX + dragAmount.x).coerceIn(-500f, 50f)
                            offsetY = (offsetY + dragAmount.y).coerceIn(-10f, 1100f)
                        }
                    }
                    .clickable { isExpanded = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                // Map & Model short tag
                Text(
                    text = activeModel?.let { "${it.mapName} · ${it.difficulty.replaceFirstChar { c -> c.uppercase() }}" } ?: "TD2",
                    color = Color(0xFF8AB4F8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.width(6.dp))

                // Short recommendation tag or standby status
                val shortRec = if (gameState.isActive) {
                    when (decision) {
                        is AgentDecision.Place -> "Place ${decision.blookName.take(10)} (${decision.row},${decision.col})"
                        is AgentDecision.Upgrade -> "Upgrade ${decision.blookName.take(10)} T${decision.nextTier}"
                        is AgentDecision.Sell -> "Sell"
                        is AgentDecision.ChangeTarget -> "Retarget"
                        is AgentDecision.Pass -> "Wait"
                        null -> "Thinking"
                    }
                } else {
                    when (gameState.screenPhase) {
                        "LOGIN" -> "Log in"
                        "SET_PAGE" -> "Set target"
                        "SOLO_SELECT" -> "Solo select"
                        else -> "Standby"
                    }
                }

                Text(
                    text = shortRec,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Mode pill
                Box(
                    modifier = Modifier
                        .background(
                            if (isAutoPilot) Color(0xFF8AB4F8) else Color(0xFF30343C),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isAutoPilot) "AUTO" else "HUD",
                        color = if (isAutoPilot) Color(0xFF101215) else Color(0xFFB4BAC3),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text("▾", color = Color(0xFF8AB4F8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            // === EXPANDED GAMING CONTROLLER HUD ===
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut() + slideOutVertically()
            ) {
                Column(
                    modifier = Modifier
                        .width(360.dp)
                        .background(Color(0xF51A1C20), RoundedCornerShape(20.dp))
                        .border(1.dp, Color(0x338AB4F8), RoundedCornerShape(20.dp))
                        .padding(14.dp)
                ) {
                    // Top Bar: Model selector, Quick Actions, Collapse button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Clickable Model Badge -> Opens Custom Gaming Dialog
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .background(Color(0xFF262A31), RoundedCornerShape(10.dp))
                                .border(1.dp, Color(0x668AB4F8), RoundedCornerShape(10.dp))
                                .clickable { onOpenModelPicker() }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = activeModel?.let { "${it.mapName} · ${it.difficulty.replaceFirstChar { c -> c.uppercase() }}" } ?: "Select model",
                                color = Color(0xFF8AB4F8),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("▾", color = Color(0xFF8AB4F8), fontSize = 11.sp)
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Help / Quick Set Launcher / Close
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF30343C), RoundedCornerShape(8.dp))
                                    .clickable { onLaunchTargetSet() }
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                            ) {
                                Text("Set", color = Color(0xFF8AB4F8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }

                            Spacer(modifier = Modifier.width(5.dp))

                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF30343C), RoundedCornerShape(8.dp))
                                    .clickable { onOpenOnboarding() }
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                            ) {
                                Text("?", color = Color.White, fontSize = 10.sp)
                            }

                            Spacer(modifier = Modifier.width(5.dp))

                            // Minimize button with large easy touch target
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .background(Color(0xFF30343C), RoundedCornerShape(10.dp))
                                    .clickable { isExpanded = false }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text("Close", color = Color(0xFF8AB4F8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Stats & Auto-Pilot Toggle Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "R${gameState.round} · $${gameState.coins} · ${gameState.lives} lives",
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isAutoPilot) "Auto play" else "HUD",
                                color = if (isAutoPilot) Color(0xFF8AB4F8) else Color(0xFFA0AEC0),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Switch(
                                checked = isAutoPilot,
                                onCheckedChange = onToggleAutoPilot,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF8AB4F8),
                                    checkedTrackColor = Color(0xFF2E4A6B)
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Decision Card
                    val recText = if (gameState.isActive) {
                        when (decision) {
                            is AgentDecision.Place -> {
                                val status = if (decision.isAffordable) "ready" else "saving coins"
                                "Build ${decision.blookName} at (${decision.row}, ${decision.col}) · $${decision.cost} · $status"
                            }
                            is AgentDecision.Upgrade -> {
                                val status = if (decision.isAffordable) "ready" else "saving coins"
                                "Upgrade ${decision.blookName} to T${decision.nextTier} at (${decision.row}, ${decision.col}) · $${decision.cost} · $status"
                            }
                            is AgentDecision.ChangeTarget -> {
                                "Set ${decision.blookName} (${decision.row}, ${decision.col}) to ${decision.newTargetMode}"
                            }
                            is AgentDecision.Sell -> {
                                "Sell ${decision.blookName} at (${decision.row}, ${decision.col}) for +$${decision.refund}"
                            }
                            is AgentDecision.Pass -> decision.reason
                            null -> "Waiting for game state."
                        }
                    } else {
                        "Launch Tower Defense 2 to start."
                    }

                    val recColor = if (gameState.isActive) {
                        when (decision) {
                            is AgentDecision.Place -> if (decision.isAffordable) Color(0xFF8AB4F8) else Color(0xFFE0A64B)
                            is AgentDecision.Upgrade -> if (decision.isAffordable) Color(0xFF8AB4F8) else Color(0xFFE0A64B)
                            is AgentDecision.Sell -> Color(0xFFE07A8A)
                            else -> Color.White
                        }
                    } else {
                        Color(0xFF9AA0A6)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF22252A), RoundedCornerShape(12.dp))
                            .border(1.dp, recColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = recText,
                            color = recColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Quick Action: Launch Solo TD2 Set
                    Button(
                        onClick = onLaunchSoloTD2,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B4C63)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(36.dp)
                    ) {
                        Text("Open TD2 solo game", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Action Controls: Done, Reset, Speed
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onManualDoneClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E4D3A)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Placed", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Button(
                            onClick = onResetBoardClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A3033)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Reset", fontSize = 11.sp, color = Color(0xFFE0A6A6))
                        }

                        Spacer(modifier = Modifier.width(6.dp))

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
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF30343C)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("${currentSpeed.toInt()}x", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8AB4F8))
                        }
                    }
                }
            }
        }
    }
}
