package com.eli.clock.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun TimerScreen(viewModel: TimerViewModel = viewModel()) {
    val remainingTime by viewModel.remainingTime.collectAsState()
    val isRunning by viewModel.isRunning.collectAsState()
    val initialTime by viewModel.initialTime.collectAsState()
    val context = LocalContext.current

    var h by remember { mutableIntStateOf(0) }
    var m by remember { mutableIntStateOf(0) }
    var s by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = StuffSpace.gutter, vertical = StuffSpace.gap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (!isRunning && remainingTime == initialTime) {
            Text(
                text = "Set timer",
                style = StuffType.title,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(48.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                TimePickerUnit("h", h) { h = (h + it).coerceIn(0, 99) }
                Text(":", style = MaterialTheme.typography.displayMedium, modifier = Modifier.padding(bottom = 24.dp))
                TimePickerUnit("m", m) { m = (m + it).coerceIn(0, 59) }
                Text(":", style = MaterialTheme.typography.displayMedium, modifier = Modifier.padding(bottom = 24.dp))
                TimePickerUnit("s", s) { s = (s + it).coerceIn(0, 59) }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf(1, 5, 15, 60).forEach { mins ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            if (mins == 60) { h = 1; m = 0; s = 0 }
                            else { h = 0; m = mins; s = 0 }
                        },
                        label = { Text("${mins}m") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = {
                    viewModel.setTime(h, m, s)
                    viewModel.start(context)
                },
                enabled = (h > 0 || m > 0 || s > 0),
                modifier = Modifier.height(56.dp).fillMaxWidth(0.6f),
                shape = StuffRadii.largeShape
            ) {
                Text("Start timer", style = StuffType.title)
            }
        } else {
            // Countdown UI
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = viewModel.formatTime(remainingTime),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp)
                )
                LinearProgressIndicator(
                    progress = { if (initialTime > 0) (remainingTime.toFloat() / initialTime).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.width(240.dp).height(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    strokeCap = StrokeCap.Round
                )
            }

            Spacer(modifier = Modifier.height(64.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.cancel(context) },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = StuffRadii.largeShape
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { if (isRunning) viewModel.pause(context) else viewModel.start(context) },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = StuffRadii.largeShape
                ) {
                    Text(if (isRunning) "Pause" else "Resume")
                }
            }
        }
    }
}

@Composable
fun TimePickerUnit(label: String, value: Int, onValueChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
        IconButton(onClick = { onValueChange(1) }) {
            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Increase $label", modifier = Modifier.size(32.dp))
        }
        Text(
            text = String.format("%02d", value),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = StuffType.label,
            color = MaterialTheme.colorScheme.secondary
        )
        IconButton(onClick = { onValueChange(-1) }) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Decrease $label", modifier = Modifier.size(32.dp))
        }
    }
}
