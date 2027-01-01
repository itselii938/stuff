package com.eli.learn.ui

import android.media.MediaPlayer
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.eli.learn.data.LearnRepoState
import com.eli.learn.data.LearnRepository
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnDeck
import com.eli.learn.domain.StudyMode
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffImmersionStore
import com.yilai.stuff.core.StuffNavTab
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffOfflineBanner
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffStateView
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private enum class LearnNavTab(val id: String, val label: String) {
    DECKS("decks", "Decks"),
    STUDY("study", "Study"),
    BROWSE("browse", "Browse"),
    STATS("stats", "Stats")
}

@Composable
fun LearnScreen(
    repository: LearnRepository,
    initialTab: String = LearnNavTab.DECKS.id,
    onTabChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val loadState by repository.loadState.collectAsState()
    val decks by repository.decks.collectAsState()
    val cards by repository.cards.collectAsState()
    val progressMap by repository.progressMap.collectAsState()
    val prefs by repository.prefs.collectAsState()
    val stats by repository.stats.collectAsState()
    val singleCharHints by repository.singleCharHints.collectAsState()
    val canUndo by repository.canUndo.collectAsState()
    val immersion by StuffImmersionStore.stateFlow.collectAsState()

    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    var studyMode by remember { mutableStateOf(StudyMode.FLASHCARDS) }
    var browseQuery by remember { mutableStateOf("") }
    var browseFilter by remember { mutableStateOf(BrowseFilter.ALL) }
    var showSettings by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<LearnCard?>(null) }
    var showNewCardDialog by remember { mutableStateOf(false) }
    var ttsOffline by remember { mutableStateOf(false) }
    var importDeniedMessage by remember { mutableStateOf<String?>(null) }

    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                ttsOffline = true
            } else {
                val res = engine?.setLanguage(Locale.SIMPLIFIED_CHINESE) ?: TextToSpeech.LANG_MISSING_DATA
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    ttsOffline = true
                }
            }
        }
        engine
    }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val activeDeck = decks.firstOrNull { it.id == prefs.activeDeckId } ?: decks.firstOrNull()
    val activeDeckLang = activeDeck?.lang ?: if (prefs.activeLang == "ko") "ko" else "zh"

    LaunchedEffect(tts, activeDeckLang) {
        runCatching {
            val locale = if (activeDeckLang == "ko") Locale.KOREAN else Locale.SIMPLIFIED_CHINESE
            val res = tts.setLanguage(locale)
            ttsOffline = (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED)
        }
    }

    DisposableEffect(tts) {
        onDispose {
            runCatching { tts.stop(); tts.shutdown() }
            runCatching { mediaPlayer?.release() }
        }
    }

    fun playAudio(card: LearnCard, rate: Float) {
        val path = card.audioPath
        if (!path.isNullOrBlank() && File(path).exists()) {
            runCatching {
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(path)
                    prepare()
                    start()
                }
                return
            }
        }
        runCatching {
            val locale = if (card.lang == "ko") Locale.KOREAN else Locale.SIMPLIFIED_CHINESE
            val res = tts.setLanguage(locale)
            val missing = (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED)
            ttsOffline = missing
            if (missing) {
                return@runCatching
            }
            tts.setSpeechRate(rate)
            tts.speak(card.front, TextToSpeech.QUEUE_FLUSH, null, card.id)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importDeniedMessage = null
        var fileName = "deck.csv"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) fileName = c.getString(0) ?: fileName
            }
        }
        scope.launch {
            val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (stream == null) {
                importDeniedMessage = "Permission to read the selected deck file was denied."
                return@launch
            }
            val lang = if (prefs.activeLang == "ko") "ko" else "zh"
            repository.importDeckStream(stream, fileName, lang)
                .onSuccess { count ->
                    // The imported deck only shows under the Custom tab, so land the user there.
                    repository.updatePrefs { it.copy(activeLang = "custom") }
                    val cardsLabel = if (count == 1) "1 card" else "$count cards"
                    Toast.makeText(context, "Imported $cardsLabel", Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_LONG).show()
                }
        }
    }

    val navTabs = remember {
        listOf(
            StuffNavTab(LearnNavTab.DECKS.id, LearnNavTab.DECKS.label, Icons.Rounded.CollectionsBookmark),
            StuffNavTab(LearnNavTab.STUDY.id, LearnNavTab.STUDY.label, Icons.Rounded.Style),
            StuffNavTab(LearnNavTab.BROWSE.id, LearnNavTab.BROWSE.label, Icons.Rounded.Search),
            StuffNavTab(LearnNavTab.STATS.id, LearnNavTab.STATS.label, Icons.Rounded.BarChart)
        )
    }

    val activeDeckId = activeDeck?.id ?: "zh_hsk_1"
    val decksTabDeck: LearnDeck? = remember(decks, prefs.activeLang, prefs.activeDeckId) {
        val visible = if (prefs.activeLang == "custom") {
            decks.filter { !it.isBuiltIn }
        } else {
            decks.filter { it.isBuiltIn && it.lang == prefs.activeLang }
        }
        visible.firstOrNull { it.id == prefs.activeDeckId } ?: visible.firstOrNull()
    }
    val queue = remember(cards, progressMap, prefs, activeDeckId) {
        repository.studyQueueForDeck(activeDeckId)
    }
    val deckPool = remember(cards, activeDeckId) {
        cards.filter { it.deckId == activeDeckId }
    }
    val browseMatches = remember(cards, progressMap, browseQuery, browseFilter) {
        filterBrowseCards(cards, progressMap, browseQuery, browseFilter)
    }

    val screenState = when (val s = loadState) {
        LearnRepoState.Loading -> StuffScreenState.Loading
        is LearnRepoState.Error -> StuffScreenState.Error(s.message) { repository.loadAsync() }
        LearnRepoState.Ready -> StuffScreenState.Ready
    }

    val subtitle: String? = if (loadState != LearnRepoState.Ready) null else when (selectedTab) {
        LearnNavTab.DECKS.id -> decksTabDeck?.title
            ?: if (prefs.activeLang == "custom") "No custom decks" else "No decks yet"
        LearnNavTab.STUDY.id -> activeDeck?.let { "${it.title} · ${queue.size} left" } ?: "No deck selected"
        LearnNavTab.BROWSE.id -> if (cards.isEmpty()) "No cards yet" else "${cards.size} cards"
        else -> if (stats.streakDays > 0) "${stats.streakDays} day streak" else "No streak yet"
    }
    val browseSearch = if (selectedTab == LearnNavTab.BROWSE.id) {
        StuffSearchSpec(
            query = browseQuery,
            onQueryChange = { browseQuery = it },
            placeholder = "Search cards"
        )
    } else {
        null
    }

    StuffMiniAppScreen(
        title = "Learn",
        subtitle = subtitle,
        search = browseSearch,
        actions = {
            StuffGlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Study settings",
                onClick = { showSettings = true }
            )
        },
        bottomBar = {
            StuffFloatingNavBar(
                tabs = navTabs,
                selectedId = selectedTab,
                onSelect = { tab ->
                    if (tab != LearnNavTab.BROWSE.id) focusManager.clearFocus()
                    selectedTab = tab
                    onTabChanged(tab)
                }
            )
        },
        state = screenState
    ) {
        if (ttsOffline) {
            item(key = "tts_offline") {
                StuffOfflineBanner("No speech voice installed. Add one in Android text to speech settings.")
            }
        }
        importDeniedMessage?.let { msg ->
            item(key = "import_denied") {
                StuffStateView(
                    state = StuffScreenState.Denied(
                        message = msg,
                        onGrant = { importLauncher.launch(arrayOf("*/*")) }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
            }
        }

        when (selectedTab) {
            LearnNavTab.DECKS.id -> decksTabItems(
                decks = decks,
                activeDeck = decksTabDeck,
                prefs = prefs,
                stats = stats,
                onSelectLang = { lang ->
                    val nextDeck = when (lang) {
                        "custom" -> decks.firstOrNull { !it.isBuiltIn }?.id ?: prefs.activeDeckId
                        "ko" -> if (prefs.activeDeckId.startsWith("ko_")) prefs.activeDeckId else "ko_topik_1"
                        else -> if (prefs.activeDeckId.startsWith("zh_")) prefs.activeDeckId else "zh_hsk_1"
                    }
                    repository.updatePrefs { it.copy(activeLang = lang, activeDeckId = nextDeck) }
                },
                onStudyDeck = { deck ->
                    repository.updatePrefs { it.copy(activeDeckId = deck.id) }
                    selectedTab = LearnNavTab.STUDY.id
                    onTabChanged(selectedTab)
                },
                onUnlockDeck = { id -> repository.unlockDeck(id) },
                onImportClick = { importLauncher.launch(arrayOf("*/*")) },
                onNewCardClick = { showNewCardDialog = true }
            )

            LearnNavTab.STUDY.id -> studyTabItems(
                deckTitle = activeDeck?.title ?: "Deck",
                queue = queue,
                pool = deckPool,
                progressMap = progressMap,
                prefs = prefs,
                singleCharHints = singleCharHints,
                studyMode = studyMode,
                canUndo = canUndo,
                mutedWords = immersion.mutedWords,
                onModeChange = { studyMode = it },
                onPlayAudio = ::playAudio,
                onRate = repository::reviewCard,
                onUndo = repository::undoLastReview,
                onBury = repository::buryCardToday,
                onSuspend = repository::toggleSuspend,
                onMuteImmersion = { word ->
                    val normalized = word.trim().lowercase()
                    val wasMuted = normalized in immersion.mutedWords
                    StuffImmersionStore.toggleMutedWord(context, word)
                    val msg = if (wasMuted) {
                        "Unmuted $word in UI word immersion"
                    } else {
                        "Muted $word in UI word immersion"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                onEditCard = { card -> editingCard = card },
                onOpenDecks = {
                    selectedTab = LearnNavTab.DECKS.id
                    onTabChanged(selectedTab)
                }
            )

            LearnNavTab.BROWSE.id -> browseTabItems(
                matches = browseMatches,
                progressMap = progressMap,
                query = browseQuery,
                filter = browseFilter,
                onFilterChange = { browseFilter = it },
                onCardClick = { card -> editingCard = card }
            )

            LearnNavTab.STATS.id -> statsTabItems(
                stats = stats,
                decks = decks
            )
        }
    }

    if (showSettings) {
        LearnSettingsSheet(
            prefs = prefs,
            onUpdatePrefs = repository::updatePrefs,
            onDismiss = { showSettings = false }
        )
    }

    if (showNewCardDialog || editingCard != null) {
        val target = editingCard
        CardEditorSheet(
            initialCard = target,
            initialProgress = target?.let { progressMap[it.id] },
            defaultLang = prefs.activeLang,
            defaultDeckId = activeDeckId,
            onSaveCard = repository::addOrUpdateCustomCard,
            onToggleSuspend = repository::toggleSuspend,
            onResetProgress = repository::resetCard,
            onDismiss = {
                showNewCardDialog = false
                editingCard = null
            }
        )
    }
}