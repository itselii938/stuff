package com.blooket.td2.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.blooket.td2.sync.CleanModelInfo

@Composable
fun ModelSelectionDialog(
    models: List<CleanModelInfo>,
    currentFilename: String,
    onModelSelected: (CleanModelInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Champions", "Sunny Meadow", "Abandoned Mine", "Crossroads", "Lost Desert")

    val filteredModels = remember(selectedFilter, models) {
        when (selectedFilter) {
            "Champions" -> models.filter { it.isChampion }
            "Sunny Meadow" -> models.filter { it.mapName.equals("Sunny Meadow", ignoreCase = true) }
            "Abandoned Mine" -> models.filter { it.mapName.equals("Abandoned Mine", ignoreCase = true) }
            "Crossroads" -> models.filter { it.mapName.equals("Crossroads", ignoreCase = true) }
            "Lost Desert" -> models.filter { it.mapName.equals("Lost Desert", ignoreCase = true) }
            else -> models
        }
    }

    val animatedBorder = rememberAnimatedCyberpunkBrush(durationMillis = 8000)

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111424)),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 2.dp,
                    brush = animatedBorder,
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "🧠 Neural Champions Vault",
                            color = Color(0xFF00FFCC),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Select trained neuroevolution agent",
                            color = Color(0xFF8892B0),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .background(Color(0xFF22283E), RoundedCornerShape(12.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("✕", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Filter Chips Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(filters) { filter ->
                        val isSelected = filter == selectedFilter
                        Box(
                            modifier = Modifier
                                .background(
                                    color = if (isSelected) Color(0xFF00FFCC) else Color(0xFF1E2235),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedFilter = filter }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = filter,
                                color = if (isSelected) Color(0xFF0D0F18) else Color(0xFFCCCCCC),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFF22283E), thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))

                // Models List
                if (filteredModels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No models found for '$selectedFilter'",
                            color = Color(0xFF8892B0),
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                    ) {
                        items(filteredModels) { model ->
                            val isActive = model.filename == currentFilename
                            val badgeColor = when {
                                model.badge.contains("RECORD") -> Color(0xFFFFD700) // Gold
                                model.badge.contains("CHAMPION") -> Color(0xFF00FFCC) // Neon Mint
                                model.badge.contains("CHECKPOINT") -> Color(0xFFAA88FF) // Purple
                                model.badge.contains("VARIANT") -> Color(0xFFFF5E7E) // Pink
                                else -> Color(0xFF8892B0) // Muted Grey
                            }

                            val diffColor = when (model.difficulty.lowercase()) {
                                "nightmare" -> Color(0xFFFF416C)
                                "hard" -> Color(0xFFFF9900)
                                "normal" -> Color(0xFF00B4D8)
                                else -> Color(0xFF00FFCC)
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        color = if (isActive) Color(0xFF1B243B) else Color(0xFF161A2C),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .border(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) Color(0xFF00FFCC) else Color(0xFF252B42),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        onModelSelected(model)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Row 1: Map Name & Difficulty Tag on Left | Badges on Right
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        // Left: Map Name & Difficulty
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            Text(
                                                text = "${model.mapIcon} ${model.mapName}",
                                                color = Color.White,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.width(6.dp))

                                            // Difficulty Pill
                                            Box(
                                                modifier = Modifier
                                                    .background(
                                                        diffColor.copy(alpha = 0.15f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .border(
                                                        0.8.dp,
                                                        diffColor.copy(alpha = 0.4f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = model.difficulty.replaceFirstChar { it.uppercase() },
                                                    color = diffColor,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        // Right: Status Badge & Optional ACTIVE indicator
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            // Non-wrapping badge capsule
                                            Box(
                                                modifier = Modifier
                                                    .background(
                                                        badgeColor.copy(alpha = 0.15f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        badgeColor.copy(alpha = 0.5f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                            ) {
                                                Text(
                                                    text = model.badge,
                                                    color = badgeColor,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            if (isActive) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .background(
                                                            Color(0xFF00FFCC),
                                                            RoundedCornerShape(6.dp)
                                                        )
                                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = "ACTIVE",
                                                        color = Color(0xFF0D0F18),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Black,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    // Row 2: Subtitle statistics
                                    Text(
                                        text = model.statsSubtitle,
                                        color = Color(0xFFA0AEC0),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
