package com.yilai.pao.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.yilai.pao.data.repository.SettingsRepository
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository
) {
    val savedApiKey by settingsRepository.deepSeekApiKeyFlow.collectAsState(initial = "")
    val savedModel by settingsRepository.deepSeekModelFlow.collectAsState(initial = "deepseek-chat")
    val savedVoiceCoaching by settingsRepository.voiceCoachingFlow.collectAsState(initial = true)
    val savedWeeklyGoal by settingsRepository.weeklyGoalFlow.collectAsState(initial = 25)
    val savedAiTone by settingsRepository.aiCoachToneFlow.collectAsState(initial = "Encouraging")
    val savedAutoPause by settingsRepository.autoPauseFlow.collectAsState(initial = true)
    val savedAutoTrim by settingsRepository.autoTrimFlow.collectAsState(initial = true)

    var apiKeyInput by remember { mutableStateOf("") }
    var isApiKeyVisible by remember { mutableStateOf(false) }
    var isSavedConfirmationVisible by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(savedApiKey) {
        apiKeyInput = savedApiKey
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = StuffSpace.gutter,
            end = StuffSpace.gutter,
            top = topInset + StuffSpace.header + StuffSpace.gap,
            bottom = bottomInset + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
    ) {
        item(key = "api_key") {
            StuffCard {
                CardTitle("DeepSeek API key")
                Text(
                    text = "Needed for coach insights and training trends.",
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = {
                        apiKeyInput = it
                        isSavedConfirmationVisible = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key") },
                    singleLine = true,
                    shape = StuffRadii.smallShape,
                    visualTransformation = if (isApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { isApiKeyVisible = !isApiKeyVisible }) {
                            Icon(
                                imageVector = if (isApiKeyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (isApiKeyVisible) "Hide key" else "Show key"
                            )
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isSavedConfirmationVisible) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Saved",
                                style = StuffType.secondary,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                settingsRepository.setDeepSeekApiKey(apiKeyInput)
                                isSavedConfirmationVisible = true
                            }
                        },
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Save key", style = StuffType.secondary)
                    }
                }
            }
        }

        item(key = "model") {
            StuffCard {
                CardTitle("Model")
                ChoiceRow(
                    label = "deepseek-chat",
                    subtitle = "Fast replies",
                    selected = savedModel == "deepseek-chat",
                    onSelect = { scope.launch { settingsRepository.setDeepSeekModel("deepseek-chat") } }
                )
                ChoiceRow(
                    label = "deepseek-reasoner",
                    subtitle = "Deeper reasoning",
                    selected = savedModel == "deepseek-reasoner",
                    onSelect = { scope.launch { settingsRepository.setDeepSeekModel("deepseek-reasoner") } }
                )
            }
        }

        item(key = "tone") {
            StuffCard {
                CardTitle("Coach tone")
                listOf(
                    Triple("Encouraging", "Encouraging", "Positive reinforcement"),
                    Triple("Analytical", "Analytical", "Data and biomechanics"),
                    Triple("Tough Love", "Tough love", "Push your limits")
                ).forEach { (value, label, subtitle) ->
                    ChoiceRow(
                        label = label,
                        subtitle = subtitle,
                        selected = savedAiTone == value,
                        onSelect = { scope.launch { settingsRepository.setAiCoachTone(value) } }
                    )
                }
            }
        }

        item(key = "units") {
            StuffCard {
                CardTitle("Units")
                ChoiceRow(
                    label = "Metric",
                    subtitle = "Kilometres and min/km",
                    selected = true,
                    onSelect = { scope.launch { settingsRepository.setUnitSystem("METRIC") } }
                )
            }
        }

        item(key = "weekly_goal") {
            StuffCard {
                CardTitle("Weekly distance goal")
                listOf(10, 25, 40, 60).forEach { goal ->
                    ChoiceRow(
                        label = "$goal km per week",
                        selected = savedWeeklyGoal == goal,
                        onSelect = { scope.launch { settingsRepository.setWeeklyGoal(goal) } }
                    )
                }
            }
        }

        item(key = "auto_trim") {
            ToggleCard(
                title = "Auto-trim start and end",
                subtitle = "Trims stationary time at the start and end of a finished run.",
                checked = savedAutoTrim,
                onCheckedChange = { checked -> scope.launch { settingsRepository.setAutoTrim(checked) } }
            )
        }

        item(key = "voice") {
            ToggleCard(
                title = "Voice coaching",
                subtitle = "Audio updates for pace, splits and distance.",
                checked = savedVoiceCoaching,
                onCheckedChange = { checked -> scope.launch { settingsRepository.setVoiceCoaching(checked) } }
            )
        }

        item(key = "auto_pause") {
            ToggleCard(
                title = "Auto-pause",
                subtitle = "Pauses tracking when you stop moving.",
                checked = savedAutoPause,
                onCheckedChange = { checked -> scope.launch { settingsRepository.setAutoPause(checked) } }
            )
        }
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text = text,
        style = StuffType.body,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
        )
        Column(modifier = Modifier.padding(start = StuffSpace.gapTight)) {
            Text(
                text = label,
                style = StuffType.body,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    StuffCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CardTitle(title)
                Text(
                    text = subtitle,
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}