package com.eli.clock.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eli.clock.ui.theme.ClockTheme
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun MoneyCountingScreen(viewModel: MoneyCountingViewModel = viewModel()) {
    val isRateSet by viewModel.isRateSet.collectAsState()
    val elapsedTime by viewModel.elapsedTime.collectAsState()
    val isRunning by viewModel.isRunning.collectAsState()
    val earnRate by viewModel.earnRate.collectAsState()
    val history by viewModel.history.collectAsState()
    val totalEarned by viewModel.totalEarned.collectAsState()
    val targetGoal by viewModel.targetGoal.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(modifier = Modifier.height(48.dp))
        
        if (!isRateSet) {
            RateInput(onStart = { rate, target, tax ->
                viewModel.setEarnRate(rate, target, tax)
                viewModel.start()
            })
        } else {
            val currentEarned = viewModel.calculateMoney(elapsedTime, earnRate)
            val cents = (currentEarned * 100).toLong()
            
            StopwatchWithMoney(
                time = viewModel.formatTime(elapsedTime),
                cents = cents,
                isRunning = isRunning,
                targetGoal = targetGoal,
                onStart = { viewModel.start() },
                onPause = { viewModel.pause() },
                onReset = { viewModel.reset() }
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        // History and Aggregation
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(32.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Total Recorded", style = MaterialTheme.typography.titleMedium)
                    Text(
                        String.format(Locale.UK, "$%.2f", totalEarned),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(history) { session ->
                        SessionItem(
                            session = session,
                            onToggle = { viewModel.toggleSession(session) },
                            onDelete = { viewModel.deleteSession(session) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SessionItem(
    session: com.eli.clock.data.MoneySession,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = SimpleDateFormat("d MMM, HH:mm", Locale.UK)
    
    ListItem(
        headlineContent = {
            Text(
                String.format(Locale.UK, "$%.2f", session.totalEarned),
                style = MaterialTheme.typography.titleMedium,
                textDecoration = if (session.isExcluded) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                color = if (session.isExcluded) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            Text(dateFormat.format(Date(session.startTime)))
        },
        trailingContent = {
            Row {
                IconButton(onClick = onToggle) {
                    Icon(
                        if (session.isExcluded) Icons.Default.Add 
                        else Icons.Default.Clear, 
                        contentDescription = "Toggle"
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
    )
}

@Composable
fun RateInput(onStart: (Double, Double?, Double) -> Unit) {
    var rateText by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("") }
    var taxText by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    Text(
        text = "Work Session Setup",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.primary
    )
    
    Spacer(modifier = Modifier.height(24.dp))

    OutlinedTextField(
        value = rateText,
        onValueChange = { rateText = it; isError = false },
        label = { Text("Rate per hour ($)") },
        isError = isError,
        supportingText = if (isError) {
            { Text("Enter a rate greater than 0") }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(12.dp))

    OutlinedTextField(
        value = targetText,
        onValueChange = { targetText = it },
        label = { Text("Target Goal ($) (Optional)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(12.dp))

    OutlinedTextField(
        value = taxText,
        onValueChange = { taxText = it },
        label = { Text("Tax Rate (%) (Optional)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(modifier = Modifier.height(32.dp))

    Button(
        onClick = {
            val rate = rateText.toDoubleOrNull()
            if (rate != null && rate > 0) {
                onStart(rate, targetText.toDoubleOrNull(), taxText.toDoubleOrNull() ?: 0.0)
            } else {
                isError = true
            }
        },
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = CircleShape
    ) {
        Text("Start Work Session")
    }
}

@Composable
fun StopwatchWithMoney(
    time: String,
    cents: Long,
    isRunning: Boolean,
    targetGoal: Double?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit
) {
    val earned = cents / 100.0
    val progress = if (targetGoal != null && targetGoal > 0) (earned / targetGoal).toFloat().coerceIn(0f, 1f) else null

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
            targetState = time,
            transitionSpec = {
                fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(150))
            },
            label = "TimeAnimation"
        ) { targetTime ->
            Text(
                text = targetTime,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        AnimatedContent(
            targetState = cents,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInVertically { height -> height } + fadeIn()) togetherWith
                            (slideOutVertically { height -> -height } + fadeOut())
                } else {
                    fadeIn() togetherWith fadeOut()
                }.using(
                    SizeTransform(clip = false)
                )
            },
            label = "MoneyAnimation"
        ) { targetCents ->
            Text(
                text = String.format(Locale.UK, "$%.2f", targetCents / 100.0),
                style = MaterialTheme.typography.displayMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.secondary
            )
        }

        progress?.let {
            Spacer(modifier = Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { it },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = if (it >= 1f) androidx.compose.ui.graphics.Color.Green else MaterialTheme.colorScheme.primary,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            Text(
                "Goal: $${String.format(Locale.UK, "%.2f", targetGoal)}",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Text("Stop/Save")
            }
            Button(
                onClick = { if (isRunning) onPause() else onStart() },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary,
                    contentColor = if (isRunning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(if (isRunning) "Pause" else "Resume")
            }
        }
    }
}
