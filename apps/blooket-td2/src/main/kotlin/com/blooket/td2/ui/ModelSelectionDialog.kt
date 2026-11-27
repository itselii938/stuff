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

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1C20)),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0x338AB4F8), RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tower Defense models",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Choose a model for the selected map",
                            color = Color(0xFF9AA0A6),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .background(Color(0xFF30343C), RoundedCornerShape(10.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Close", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(filters) { filter ->
                        val isSelected = filter == selectedFilter
                        Box(
                            modifier = Modifier
                                .background(
                                    color = if (isSelected) Color(0x2E8AB4F8) else Color(0xFF262A31),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedFilter = filter }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = filter,
                                color = if (isSelected) Color(0xFF8AB4F8) else Color(0xFFCCCCCC),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Color(0xFF30343C), thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))

                if (filteredModels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No models for $selectedFilter",
                            color = Color(0xFF9AA0A6),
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
                                model.badge.contains("RECORD") -> Color(0xFFE0A64B)
                                model.badge.contains("CHAMPION") -> Color(0xFF7BC89A)
                                model.badge.contains("CHECKPOINT") -> Color(0xFFA99BE8)
                                model.badge.contains("VARIANT") -> Color(0xFFE07A8A)
                                else -> Color(0xFF9AA0A6)
                            }
                            val diffColor = when (model.difficulty.lowercase()) {
                                "nightmare" -> Color(0xFFE07A8A)
                                "hard" -> Color(0xFFE0A64B)
                                "normal" -> Color(0xFF8AB4F8)
                                else -> Color(0xFF7BC89A)
                            }
                            val badgeLabel = when {
                                model.badge.contains("RECORD") -> "Record"
                                model.badge.contains("CHAMPION") -> "Champion"
                                model.badge.contains("CHECKPOINT") -> "Checkpoint"
                                model.badge.contains("VARIANT") -> "Variant"
                                model.badge.contains("PARKED") -> "Parked"
                                else -> "Model"
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        color = if (isActive) Color(0xFF262A31) else Color(0xFF212429),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isActive) Color(0xFF8AB4F8) else Color(0xFF30343C),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onModelSelected(model)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            Text(
                                                text = model.mapName,
                                                color = Color.White,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.width(6.dp))

                                            Box(
                                                modifier = Modifier
                                                    .background(diffColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                                    .border(0.8.dp, diffColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = model.difficulty.replaceFirstChar { it.uppercase() },
                                                    color = diffColor,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            if (model.badge.isNotBlank()) {
                                                Box(
                                                    modifier = Modifier
                                                        .background(badgeColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                                        .border(1.dp, badgeColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = badgeLabel,
                                                        color = badgeColor,
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }

                                            if (isActive) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .background(Color(0x2E8AB4F8), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = "Active",
                                                        color = Color(0xFF8AB4F8),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = model.statsSubtitle,
                                        color = Color(0xFF9AA0A6),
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
