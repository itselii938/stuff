package com.yilai.stuff.channel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffStartupStage

/**
 * Developer options, beta only. Arms a crash at a chosen point in start-up so the recovery ladder
 * can be tested against a death that actually happened rather than an imagined one.
 */
@Composable
fun CrashInjectorPanel() {
    val context = LocalContext.current
    var layer by remember { mutableStateOf(StuffStartupStage.SHELL_COMPOSE) }
    var mode by remember { mutableStateOf(StuffCrashInjector.Mode.ONCE) }
    var layerMenu by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val armed = remember(refresh) { StuffCrashInjector.armedState(context) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text("Crash on purpose", style = MaterialTheme.typography.titleSmall)
        Text(
            "A real exception at the chosen point. Nothing catches it, nothing is exempt. " +
                "Every launch at process start leaves Stuff unable to open until the armed file is removed with adb.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // What the chosen point actually costs, so nobody arms a crash expecting a recoverable one.
        Text(
            "${layer.note} The recovery can reach level ${layer.onlyReaches} from here" +
                if (layer.onlyReaches == 0) "." else " before it has to stop.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton(onClick = { layerMenu = true }) {
                    Text(layer.label)
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = layerMenu, onDismissRequest = { layerMenu = false }) {
                    StuffStartupStage.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(option.label)
                                    Text(
                                        "survivable up to level ${option.onlyReaches}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = { layer = option; layerMenu = false }
                        )
                    }
                }
            }
            Box {
                OutlinedButton(onClick = { modeMenu = true }) {
                    Text(mode.label)
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                    StuffCrashInjector.Mode.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = { mode = option; modeMenu = false }
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                StuffCrashInjector.arm(context, layer, mode)
                refresh++
            }) { Text("Arm") }
            TextButton(onClick = {
                StuffCrashInjector.disarm(context)
                refresh++
            }) { Text("Disarm") }
        }

        // Crash reports already filed are remembered by hash and build, which is what stops a loop of
        // the same death from filling the server. Re-testing a submission means forgetting them.
        TextButton(onClick = {
            com.yilai.stuff.core.StuffChannels.current.clearSentCrashReports(context)
            refresh++
        }) { Text("Forget sent crash reports") }

        Text(
            armed?.let { "Armed: $it" } ?: "Not armed",
            style = MaterialTheme.typography.bodySmall,
            color = if (armed != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )

        val reported = StuffCrashInjector.report(context)
        if (reported != null) {
            Text(
                reported,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}