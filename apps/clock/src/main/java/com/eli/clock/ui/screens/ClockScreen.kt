package com.eli.clock.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ClockScreen(viewModel: ClockViewModel = viewModel()) {
    var currentTime by remember { mutableStateOf(Calendar.getInstance().time) }
    val nextAlarm by viewModel.nextAlarm.collectAsState()
    val worldClocks by viewModel.worldClocks.collectAsState()
    
    val timeFormat = SimpleDateFormat("HH:mm", Locale.UK)
    val secondsFormat = SimpleDateFormat("ss", Locale.UK)
    val dateFormat = SimpleDateFormat("EEEE, d MMMM", Locale.UK)

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = Calendar.getInstance().time
            delay(1000)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = dateFormat.format(currentTime).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 2.sp
                )
                
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = timeFormat.format(currentTime),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 100.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = secondsFormat.format(currentTime),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(bottom = 20.dp, start = 4.dp)
                    )
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                nextAlarm?.let { alarm ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            text = "Next Alarm: ${String.format(Locale.UK, "%02d:%02d", alarm.hour, alarm.minute)}",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // World Clocks Section
        if (worldClocks.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    "World Clocks",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                worldClocks.forEach { worldClock ->
                    WorldClockItem(worldClock)
                }
            }
        }
    }
}

@Composable
fun WorldClockItem(worldClock: com.eli.clock.data.WorldClock) {
    val timeZone = TimeZone.getTimeZone(worldClock.timeZoneId)
    val calendar = Calendar.getInstance(timeZone)
    val timeFormat = SimpleDateFormat("HH:mm", Locale.UK).apply {
        this.timeZone = timeZone
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(worldClock.cityName, style = MaterialTheme.typography.bodyLarge)
            Text(
                timeZone.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            timeFormat.format(calendar.time),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
    }
}
