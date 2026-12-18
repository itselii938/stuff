package com.eli.learn.ui

import android.net.Uri
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.learn.data.LearnRepository
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnDeckEngine
import com.eli.learn.domain.ReviewQuality
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffImmersionStore
import com.yilai.stuff.core.StuffNavTab
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import java.util.Locale

private enum class LearnTab(val id: String, val label: String) {
    CARDS("cards", "Cards"),
    QUIZ("quiz", "Quiz"),
    LISTEN("listen", "Listen"),
    IMMERSION("immersion", "Immerse")
}

@Composable
fun LearnScreen(
    repository: LearnRepository,
    initialTab: String = LearnTab.CARDS.id,
    onTabChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val cards by repository.cards.collectAsState()
    val immersion by StuffImmersionStore.stateFlow.collectAsState()
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    var selectedLang by remember { mutableStateOf(immersion.targetLang) }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = if (selectedLang == "ko") Locale.KOREAN else Locale.SIMPLIFIED_CHINESE
            }
        }
        instance
    }
    DisposableEffect(tts) {
        onDispose {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    fun speak(card: LearnCard) {
        runCatching {
            tts.language = if (card.lang == "ko") Locale.KOREAN else Locale.SIMPLIFIED_CHINESE
            tts.speak(card.front, TextToSpeech.QUEUE_FLUSH, null, card.id)
        }
    }

    val navTabs = remember {
        listOf(
            StuffNavTab(LearnTab.CARDS.id, LearnTab.CARDS.label, Icons.Rounded.Style),
            StuffNavTab(LearnTab.QUIZ.id, LearnTab.QUIZ.label, Icons.Rounded.Quiz),
            StuffNavTab(LearnTab.LISTEN.id, LearnTab.LISTEN.label, Icons.Rounded.Headphones),
            StuffNavTab(LearnTab.IMMERSION.id, LearnTab.IMMERSION.label, Icons.Rounded.Translate)
        )
    }

    val langCards = remember(cards, selectedLang) {
        cards.filter { it.lang == selectedLang }
    }
    val dueCards = remember(cards, selectedLang) {
        LearnDeckEngine.dueCards(cards, selectedLang, System.currentTimeMillis())
    }

    Box(modifier = Modifier.fillMaxSize()) {
        StuffMiniAppScreen(
            title = "Learn",
            subtitle = if (selectedLang == "ko") {
                "Korean (Hangul) · ${dueCards.size} due"
            } else {
                "Mandarin HSK · ${dueCards.size} due"
            }
        ) {
            item(key = "lang_switch") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedLang == "zh",
                        onClick = { selectedLang = "zh" },
                        label = { Text("Mandarin") }
                    )
                    FilterChip(
                        selected = selectedLang == "ko",
                        onClick = { selectedLang = "ko" },
                        label = { Text("Korean (Hangul)") }
                    )
                }
            }

            when (selectedTab) {
                LearnTab.CARDS.id -> {
                    item(key = "cards_mode") {
                        FlashcardsSection(
                            dueCards = dueCards,
                            onSpeak = ::speak,
                            onRate = { id, q -> repository.review(id, q) }
                        )
                    }
                }
                LearnTab.QUIZ.id -> {
                    item(key = "quiz_mode") {
                        QuizSection(
                            pool = langCards,
                            onRate = { id, q -> repository.review(id, q) }
                        )
                    }
                }
                LearnTab.LISTEN.id -> {
                    item(key = "listen_mode") {
                        ListeningSection(
                            pool = langCards,
                            onSpeak = ::speak,
                            onRate = { id, q -> repository.review(id, q) }
                        )
                    }
                }
                LearnTab.IMMERSION.id -> {
                    item(key = "immersion_mode") {
                        ImmersionAndImportSection(
                            lang = selectedLang,
                            totalCards = langCards.size,
                            masteredCount = langCards.count { it.intervalDays >= 3 },
                            onImport = { uri ->
                                val raw = runCatching {
                                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                }.getOrNull()
                                if (raw.isNullOrBlank()) {
                                    Toast.makeText(context, "Could not read deck file", Toast.LENGTH_SHORT).show()
                                } else {
                                    val isCsv = uri.toString().endsWith(".csv", ignoreCase = true) ||
                                        !raw.trimStart().startsWith("[")
                                    val count = repository.importDeck(raw, isCsv, selectedLang)
                                    Toast.makeText(
                                        context,
                                        if (count > 0) "Imported $count cards" else "No valid cards found",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
            }

            item(key = "nav_spacer") {
                Spacer(Modifier.height(76.dp))
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            StuffFloatingNavBar(
                tabs = navTabs,
                selectedId = selectedTab,
                onSelect = { tab ->
                    selectedTab = tab
                    onTabChanged(tab)
                }
            )
        }
    }
}

@Composable
private fun FlashcardsSection(
    dueCards: List<LearnCard>,
    onSpeak: (LearnCard) -> Unit,
    onRate: (String, ReviewQuality) -> Unit
) {
    val current = dueCards.firstOrNull()
    if (current == null) {
        StuffStateView(
            state = StuffScreenState.Empty(
                glyph = Icons.Rounded.Style,
                message = "All caught up for now. Switch to Quiz or Listen to keep practicing."
            ),
            modifier = Modifier.fillMaxWidth()
        )
        return
    }
    var revealed by remember(current.id) { mutableStateOf(false) }
    StuffCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = current.front,
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (current.reading.isNotBlank() && current.lang != "ko") {
                Text(
                    text = current.reading,
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = { onSpeak(current) }, shape = StuffRadii.pillShape) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null)
                Spacer(Modifier.height(0.dp))
                Text(" Listen", modifier = Modifier.padding(start = 6.dp))
            }
            if (revealed) {
                Text(
                    text = current.back,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (current.example.isNotBlank()) {
                    Text(
                        text = current.example,
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReviewQuality.entries.forEach { q ->
                        OutlinedButton(
                            onClick = {
                                revealed = false
                                onRate(current.id, q)
                            },
                            shape = StuffRadii.pillShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(q.label, maxLines = 1)
                        }
                    }
                }
            } else {
                Button(
                    onClick = { revealed = true },
                    shape = StuffRadii.pillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Reveal")
                }
            }
        }
    }
}

@Composable
private fun QuizSection(
    pool: List<LearnCard>,
    onRate: (String, ReviewQuality) -> Unit
) {
    if (pool.isEmpty()) return
    var index by remember(pool.size) { mutableIntStateOf(0) }
    var typedMode by remember { mutableStateOf(false) }
    var typedAnswer by remember(index) { mutableStateOf("") }
    var feedback by remember(index) { mutableStateOf<String?>(null) }

    val target = pool[index % pool.size]
    val choices = remember(target.id, pool.size) {
        LearnDeckEngine.buildQuizChoices(target, pool)
    }

    StuffCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Quiz", style = StuffType.title)
            FilterChip(
                selected = typedMode,
                onClick = { typedMode = !typedMode },
                label = { Text(if (typedMode) "Recall" else "4-choice") }
            )
        }
        Text(
            text = target.front,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        if (!typedMode) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { choice ->
                    OutlinedButton(
                        onClick = {
                            val ok = choice.equals(target.back, ignoreCase = true)
                            feedback = if (ok) "Correct: ${target.back}" else "Answer: ${target.back}"
                            onRate(target.id, if (ok) ReviewQuality.GOOD else ReviewQuality.AGAIN)
                        },
                        shape = StuffRadii.pillShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(choice)
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = typedAnswer,
                onValueChange = { typedAnswer = it },
                label = { Text("Type English meaning") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val ok = typedAnswer.trim().equals(target.back.trim(), ignoreCase = true)
                    feedback = if (ok) "Correct: ${target.back}" else "Answer: ${target.back}"
                    onRate(target.id, if (ok) ReviewQuality.EASY else ReviewQuality.AGAIN)
                },
                shape = StuffRadii.pillShape
            ) {
                Text("Check")
            }
        }
        feedback?.let { msg ->
            Text(msg, style = StuffType.body, color = MaterialTheme.colorScheme.primary)
            OutlinedButton(
                onClick = { index = (index + 1) % pool.size },
                shape = StuffRadii.pillShape
            ) {
                Text("Next")
            }
        }
    }
}

@Composable
private fun ListeningSection(
    pool: List<LearnCard>,
    onSpeak: (LearnCard) -> Unit,
    onRate: (String, ReviewQuality) -> Unit
) {
    if (pool.isEmpty()) return
    var index by remember(pool.size) { mutableIntStateOf(0) }
    var revealed by remember(index) { mutableStateOf(false) }
    val target = pool[index % pool.size]

    StuffCard {
        Text("Listening drill", style = StuffType.title)
        Text(
            "Tap Play to hear the word, then reveal or grade yourself.",
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = { onSpeak(target) },
            shape = StuffRadii.pillShape
        ) {
            Icon(Icons.Rounded.VolumeUp, contentDescription = null)
            Text(" Play audio", modifier = Modifier.padding(start = 6.dp))
        }
        if (revealed) {
            Text(target.front, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text(target.back, style = StuffType.body, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onRate(target.id, ReviewQuality.AGAIN)
                        index = (index + 1) % pool.size
                    },
                    shape = StuffRadii.pillShape
                ) { Text("Missed") }
                Button(
                    onClick = {
                        onRate(target.id, ReviewQuality.GOOD)
                        index = (index + 1) % pool.size
                    },
                    shape = StuffRadii.pillShape
                ) { Text("Got it") }
            }
        } else {
            OutlinedButton(
                onClick = { revealed = true },
                shape = StuffRadii.pillShape
            ) { Text("Show card") }
        }
    }
}

@Composable
private fun ImmersionAndImportSection(
    lang: String,
    totalCards: Int,
    masteredCount: Int,
    onImport: (Uri) -> Unit
) {
    val context = LocalContext.current
    val immersion by StuffImmersionStore.stateFlow.collectAsState()
    val docLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImport(uri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StuffListRow(
            title = "UI word immersion",
            subtitle = "Replace learned words in Stuff UI ($masteredCount / $totalCards mastered)",
            trailing = {
                Switch(
                    checked = immersion.enabled,
                    onCheckedChange = { enabled ->
                        StuffImmersionStore.setConfig(context, enabled = enabled, targetLang = lang)
                    }
                )
            }
        )
        StuffCard {
            Text("Immersion intensity", style = StuffType.body, fontWeight = FontWeight.Medium)
            Slider(
                value = immersion.intensity,
                onValueChange = { v ->
                    StuffImmersionStore.setConfig(context, intensity = v, targetLang = lang)
                },
                valueRange = 0f..1f
            )
            Text(
                "${(immersion.intensity * 100).toInt()}% of mastered words replaced. PIN pads, vaults, URLs, and paths are always excluded.",
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        StuffListRow(
            title = "Import deck (JSON / CSV)",
            subtitle = "Add custom vocabulary cards to this profile",
            onClick = { docLauncher.launch(arrayOf("application/json", "text/csv", "text/plain")) }
        )
    }
}
