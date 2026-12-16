package com.eli.clock.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.core.StuffRadii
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
                    style = StuffType.label,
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
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = secondsFormat.format(currentTime),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 20.dp, start = 4.dp)
                    )
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                nextAlarm?.let { alarm ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = StuffRadii.mediumShape
                    ) {
                        Text(
                            text = "Next alarm: ${String.format(Locale.UK, "%02d:%02d", alarm.hour, alarm.minute)}",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = StuffType.body,
                            color = MaterialTheme.colorScheme.onSurface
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
                    .padding(horizontal = StuffSpace.gutter)
                    .padding(bottom = 120.dp)
            ) {
                StuffSectionLabel("World clocks")
                Spacer(modifier = Modifier.height(StuffSpace.gapTight))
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
    StuffListRow(
        title = worldClock.cityName,
        subtitle = timeZone.displayName,
        trailing = {
            Text(
                text = timeFormat.format(calendar.time),
                style = StuffType.title,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        onClick = {}
    )
}
