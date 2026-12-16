package com.eli.clock.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun StopwatchScreen(viewModel: StopwatchViewModel = viewModel()) {
    val elapsedTime by viewModel.elapsedTime.collectAsState()
    val isRunning by viewModel.isRunning.collectAsState()
    val laps by viewModel.laps.collectAsState()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = StuffSpace.gutter),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(56.dp))

        Text(
            text = viewModel.formatTime(elapsedTime),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 80.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(48.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedButton(
                onClick = { if (isRunning) viewModel.lap(context) else viewModel.reset(context) },
                enabled = isRunning || elapsedTime > 0L,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = StuffRadii.largeShape
            ) {
                Text(if (isRunning) "Lap" else "Reset")
            }
            Button(
                onClick = { if (isRunning) viewModel.pause(context) else viewModel.start(context) },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = StuffRadii.largeShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    contentColor = if (isRunning) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(if (isRunning) "Pause" else if (elapsedTime > 0) "Resume" else "Start")
            }
        }

        Spacer(modifier = Modifier.height(48.dp))

        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = StuffRadii.largeShape
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = StuffSpace.gutter, vertical = StuffSpace.gapTight)
            ) {
                itemsIndexed(laps) { index, lapTime ->
                    val lapNumber = laps.size - index
                    StuffListRow(
                        title = "Lap $lapNumber",
                        trailing = {
                            Text(
                                viewModel.formatTime(lapTime),
                                style = StuffType.body.copy(fontFeatureSettings = "tnum")
                            )
                        },
                        onClick = {}
                    )
                }
            }
        }
    }
}
