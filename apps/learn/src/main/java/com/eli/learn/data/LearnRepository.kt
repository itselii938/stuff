package com.eli.learn.data

import android.content.Context
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.CardState
import com.eli.learn.domain.FsrsScheduler
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnCardStoreLogic
import com.eli.learn.domain.LearnDeck
import com.eli.learn.domain.LearnParsers
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.LearnQueueBuilder
import com.eli.learn.domain.LearnReviewEvent
import com.eli.learn.domain.LearnStatsCalculator
import com.eli.learn.domain.LearnStatsSnapshot
import com.eli.learn.domain.PinyinDisplayMode
import com.eli.learn.domain.ReviewQuality
import com.yilai.stuff.core.StuffImmersionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

sealed interface LearnRepoState {
    data object Loading : LearnRepoState
    data class Error(val message: String) : LearnRepoState
    data object Ready : LearnRepoState
}

class LearnRepository(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val learnDir = File(appContext.filesDir, "learn").apply { mkdirs() }
    private val progressFile = File(learnDir, "progress.json")
    private val reviewLogFile = File(learnDir, "review_log.jsonl")
    private val customDecksFile = File(learnDir, "custom_decks.json")
    private val customCardsFile = File(learnDir, "custom_cards.json")
    private val cardOverridesFile = File(learnDir, "card_overrides.json")
    private val prefsFile = File(learnDir, "prefs.json")
    private val ioMutex = Mutex()

    private val _loadState = MutableStateFlow<LearnRepoState>(LearnRepoState.Loading)
    val loadState: StateFlow<LearnRepoState> = _loadState.asStateFlow()

    private val _cards = MutableStateFlow<List<LearnCard>>(emptyList())
    val cards: StateFlow<List<LearnCard>> = _cards.asStateFlow()

    private val _progressMap = MutableStateFlow<Map<String, CardProgress>>(emptyMap())
    val progressMap: StateFlow<Map<String, CardProgress>> = _progressMap.asStateFlow()

    private val _decks = MutableStateFlow<List<LearnDeck>>(emptyList())
    val decks: StateFlow<List<LearnDeck>> = _decks.asStateFlow()

    private val _prefs = MutableStateFlow(LearnPrefs())
    val prefs: StateFlow<LearnPrefs> = _prefs.asStateFlow()

    private val _stats = MutableStateFlow(
        LearnStatsSnapshot(0, 0, 0, 0, 0, 0, 0, 0, List(84) { 0 })
    )
    val stats: StateFlow<LearnStatsSnapshot> = _stats.asStateFlow()

    private val _singleCharHints = MutableStateFlow<Map<String, String>>(emptyMap())
    val singleCharHints: StateFlow<Map<String, String>> = _singleCharHints.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val undoStack = ArrayDeque<LearnReviewEvent>()
    private var reviewEvents = mutableListOf<LearnReviewEvent>()
    private var lastReviewedCardId: String? = null
    private var builtInCards: List<LearnCard> = emptyList()
    private var cardOverrides: Map<String, LearnCard> = emptyMap()
    private var customCardsList: List<LearnCard> = emptyList()
    private var customDecksMeta = mutableListOf<Pair<String, Pair<String, String>>>() // id -> (title, lang)

    init {
        loadAsync()
    }

    fun loadAsync() {
        _loadState.value = LearnRepoState.Loading
        scope.launch {
            runCatching {
                val loadedPrefs = readPrefs()
                val hsk = appContext.assets.open("decks/hsk_1_6.dat").use {
                    LearnParsers.parseTsvGzip(it, lang = "zh", deckPrefix = "zh_hsk")
                }
                val topik = appContext.assets.open("decks/topik_1_6.dat").use {
                    LearnParsers.parseTsvGzip(it, lang = "ko", deckPrefix = "ko_topik")
                }
                val loadedBuiltIn = hsk + topik
                val loadedDecksMeta = readCustomDecksMeta().toMutableList()
                val loadedOverrides = readCardOverrides()
                val loadedCustom = readCustomCards()
                builtInCards = loadedBuiltIn
                customDecksMeta = loadedDecksMeta
                cardOverrides = loadedOverrides
                customCardsList = loadedCustom
                val allCards = LearnCardStoreLogic.mergeCards(loadedBuiltIn, loadedOverrides, loadedCustom)
                val progress = readProgress()
                reviewEvents = readReviewEvents().toMutableList()
                val charHints = buildMap<String, String> {
                    hsk.forEach { c ->
                        if (c.front.length == 1 && !containsKey(c.front)) {
                            put(c.front, c.back.substringBefore(';').take(24))
                        }
                    }
                }
                Triple(loadedPrefs, allCards, Pair(progress, charHints))
            }.onSuccess { (loadedPrefs, allCards, pair) ->
                val (progress, charHints) = pair
                _prefs.value = loadedPrefs
                _cards.value = allCards
                _progressMap.value = progress
                _singleCharHints.value = charHints
                recomputeDerived(allCards, progress, loadedPrefs)
                syncImmersion(allCards, progress)
                _loadState.value = LearnRepoState.Ready
            }.onFailure { err ->
                _loadState.value = LearnRepoState.Error(err.message ?: "Failed to load study decks")
            }
        }
    }

    fun updatePrefs(transform: (LearnPrefs) -> LearnPrefs) {
        val next = transform(_prefs.value)
        _prefs.value = next
        scope.launch { writePrefs(next) }
        recomputeDerived(_cards.value, _progressMap.value, next)
    }

    fun unlockDeck(deckId: String) {
        updatePrefs { it.copy(unlockedLevelsOverride = it.unlockedLevelsOverride + deckId) }
    }

    fun reviewCard(cardId: String, quality: ReviewQuality) {
        val now = System.currentTimeMillis()
        val prev = _progressMap.value[cardId] ?: CardProgress(cardId)
        val next = FsrsScheduler.schedule(prev, quality, now, _prefs.value.targetRetention)
        val event = LearnReviewEvent(cardId, quality, now, prev)
        undoStack.addLast(event)
        if (undoStack.size > 20) undoStack.removeFirst()
        _canUndo.value = undoStack.isNotEmpty()
        reviewEvents.add(event)
        lastReviewedCardId = cardId

        val updatedMap = _progressMap.value.toMutableMap().apply { put(cardId, next) }
        _progressMap.value = updatedMap
        recomputeDerived(_cards.value, updatedMap, _prefs.value)
        val cardsSnapshot = _cards.value
        scope.launch {
            ioMutex.withLock {
                writeProgress(updatedMap)
                appendReviewEvent(event)
            }
            syncImmersion(cardsSnapshot, updatedMap)
        }
    }

    fun undoLastReview() {
        val last = undoStack.removeLastOrNull() ?: return
        _canUndo.value = undoStack.isNotEmpty()
        val updatedMap = _progressMap.value.toMutableMap()
        if (last.previous.reps == 0 && last.previous.state == CardState.NEW) {
            updatedMap.remove(last.cardId)
        } else {
            updatedMap[last.cardId] = last.previous
        }
        reviewEvents = LearnCardStoreLogic.removeReviewEvent(reviewEvents, last.cardId, last.timestampMs).toMutableList()
        val eventsSnapshot = reviewEvents.toList()
        lastReviewedCardId = null
        _progressMap.value = updatedMap
        recomputeDerived(_cards.value, updatedMap, _prefs.value)
        val cardsSnapshot = _cards.value
        scope.launch {
            ioMutex.withLock {
                writeProgress(updatedMap)
                writeReviewEvents(eventsSnapshot)
            }
            syncImmersion(cardsSnapshot, updatedMap)
        }
    }

    fun buryCardToday(cardId: String) {
        val today = FsrsScheduler.epochDay(System.currentTimeMillis())
        val prev = _progressMap.value[cardId] ?: CardProgress(cardId)
        updateCardProgress(cardId, prev.copy(buriedUntilDay = today))
    }

    fun toggleSuspend(cardId: String) {
        val prev = _progressMap.value[cardId] ?: CardProgress(cardId)
        updateCardProgress(cardId, prev.copy(suspended = !prev.suspended))
    }

    fun resetCard(cardId: String) {
        val updated = _progressMap.value.toMutableMap().apply { remove(cardId) }
        _progressMap.value = updated
        recomputeDerived(_cards.value, updated, _prefs.value)
        scope.launch {
            writeProgress(updated)
            syncImmersion(_cards.value, updated)
        }
    }

    private fun updateCardProgress(cardId: String, next: CardProgress) {
        val updated = _progressMap.value.toMutableMap().apply { put(cardId, next) }
        _progressMap.value = updated
        recomputeDerived(_cards.value, updated, _prefs.value)
        scope.launch { writeProgress(updated) }
    }

    fun addOrUpdateCustomCard(card: LearnCard) {
        val outcome = LearnCardStoreLogic.applyCardEdit(
            card = card,
            builtInCards = builtInCards,
            currentOverrides = cardOverrides,
            currentCustomCards = customCardsList
        )
        if (outcome.isBuiltInOverride) {
            cardOverrides = outcome.nextOverrides
            val overridesSnapshot = cardOverrides
            val all = LearnCardStoreLogic.mergeCards(builtInCards, cardOverrides, customCardsList)
            _cards.value = all
            recomputeDerived(all, _progressMap.value, _prefs.value)
            scope.launch {
                ioMutex.withLock {
                    writeCardOverrides(overridesSnapshot)
                }
            }
        } else {
            val deckId = outcome.updatedCard.deckId
            val metaChanged = if (customDecksMeta.none { it.first == deckId }) {
                customDecksMeta.add(deckId to ("Custom (${outcome.updatedCard.lang.uppercase()})" to outcome.updatedCard.lang))
                true
            } else {
                false
            }
            val metaSnapshot = customDecksMeta.toList()
            customCardsList = outcome.nextCustomCards
            val customSnapshot = customCardsList
            val all = LearnCardStoreLogic.mergeCards(builtInCards, cardOverrides, customCardsList)
            _cards.value = all
            recomputeDerived(all, _progressMap.value, _prefs.value)
            scope.launch {
                ioMutex.withLock {
                    if (metaChanged) writeCustomDecksMeta(metaSnapshot)
                    writeCustomCards(customSnapshot)
                }
            }
        }
    }

    suspend fun importDeckStream(
        input: InputStream,
        fileName: String,
        lang: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            runCatching {
                val deckId = "imp_${System.currentTimeMillis()}"
                val cleanName = fileName.substringBeforeLast('.').ifBlank { "Imported Deck" }
                val importedCards: List<LearnCard>
                val deckTitle: String

                if (fileName.endsWith(".apkg", ignoreCase = true)) {
                    val mediaDir = File(learnDir, "media/$deckId")
                    val res = AnkiApkgImporter.importApkg(
                        input = input,
                        deckId = deckId,
                        fallbackTitle = cleanName,
                        lang = lang,
                        tempDir = appContext.cacheDir,
                        mediaDestDir = mediaDir
                    )
                    deckTitle = res.deckTitle
                    importedCards = res.cards
                } else {
                    val raw = readTextBounded(input, MAX_TEXT_IMPORT_BYTES)
                    deckTitle = cleanName
                    importedCards = if (raw.trimStart().startsWith("[")) {
                        LearnParsers.parseJsonDeck(raw, deckId, lang)
                    } else {
                        LearnParsers.parseCsvOrTsvDeck(raw, deckId, lang)
                    }
                }
                check(importedCards.isNotEmpty()) { "No valid cards found in $fileName" }
                customDecksMeta.add(deckId to (deckTitle to lang))
                val metaSnapshot = customDecksMeta.toList()
                writeCustomDecksMeta(metaSnapshot)
                val prevCustom = readCustomCards()
                val combinedCustom = prevCustom + importedCards
                writeCustomCards(combinedCustom)
                customCardsList = combinedCustom
                val all = LearnCardStoreLogic.mergeCards(builtInCards, cardOverrides, customCardsList)
                _cards.value = all
                recomputeDerived(all, _progressMap.value, _prefs.value)
                updatePrefs { it.copy(activeDeckId = deckId) }
                importedCards.size
            }
        }
    }

    fun studyQueueForDeck(deckId: String, nowMs: Long = System.currentTimeMillis()): List<LearnCard> {
        val deckCards = _cards.value.filter { it.deckId == deckId }
        return LearnQueueBuilder.buildQueue(
            deckCards = deckCards,
            progressMap = _progressMap.value,
            reviewEvents = reviewEvents,
            prefs = _prefs.value,
            nowMs = nowMs,
            lastReviewedCardId = lastReviewedCardId
        )
    }

    private fun recomputeDerived(
        allCards: List<LearnCard>,
        progress: Map<String, CardProgress>,
        prefsNow: LearnPrefs
    ) {
        val now = System.currentTimeMillis()
        val today = FsrsScheduler.epochDay(now)
        val byDeck = allCards.groupBy { it.deckId }

        fun buildBuiltIn(lang: String, prefix: String, label: String): List<LearnDeck> {
            var prevKnown = 0
            var prevTotal = 0
            return (1..6).map { lvl ->
                val id = "${prefix}_$lvl"
                val list = byDeck[id].orEmpty()
                val unlocked = FsrsScheduler.isLevelUnlocked(lvl, prevKnown, prevTotal, id, prefsNow.unlockedLevelsOverride)
                val counts = LearnCardStoreLogic.computeDeckCounts(list, progress, today, now)
                prevKnown = counts.knownCount
                prevTotal = list.size
                LearnDeck(
                    id = id,
                    title = "$label $lvl",
                    lang = lang,
                    level = lvl,
                    isBuiltIn = true,
                    isUnlocked = unlocked,
                    totalCount = list.size,
                    newCount = counts.newCount,
                    learningCount = counts.learningCount,
                    dueCount = counts.dueCount,
                    knownCount = counts.knownCount
                )
            }
        }

        val hskDecks = buildBuiltIn("zh", "zh_hsk", "HSK")
        val topikDecks = buildBuiltIn("ko", "ko_topik", "TOPIK")
        val customDecks = customDecksMeta.map { (id, meta) ->
            val list = byDeck[id].orEmpty()
            val counts = LearnCardStoreLogic.computeDeckCounts(list, progress, today, now)
            LearnDeck(
                id, meta.first, meta.second, 1, false, true, list.size,
                counts.newCount, counts.learningCount, counts.dueCount, counts.knownCount
            )
        }
        _decks.value = hskDecks + topikDecks + customDecks
        _stats.value = LearnStatsCalculator.compute(allCards, progress, reviewEvents, now)
    }

    private fun syncImmersion(allCards: List<LearnCard>, progress: Map<String, CardProgress>) {
        val zh = buildMap<String, String> {
            allCards.forEach { c ->
                if (c.lang == "zh" && progress[c.id]?.isKnown == true) {
                    val en = c.back.substringBefore(';').substringBefore(',').trim().lowercase()
                    if (en.matches(Regex("[a-z]{2,}"))) put(en, c.front)
                }
            }
        }
        val ko = buildMap<String, String> {
            allCards.forEach { c ->
                if (c.lang == "ko" && progress[c.id]?.isKnown == true) {
                    val en = c.back.substringBefore(';').substringBefore(',').trim().lowercase()
                    if (en.matches(Regex("[a-z]{2,}"))) put(en, c.front)
                }
            }
        }
        StuffImmersionStore.updateLearnedWords(appContext, "zh", zh)
        StuffImmersionStore.updateLearnedWords(appContext, "ko", ko)
    }

    private fun writeAtomic(target: File, content: String) {
        val parent = target.parentFile ?: learnDir
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    private fun readTextBounded(input: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        input.use { stream ->
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    error("Deck file exceeds maximum allowed size (${maxBytes / (1024 * 1024)} MB)")
                }
                out.write(buf, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun cardToJson(c: LearnCard): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("deckId", c.deckId)
        put("lang", c.lang)
        put("level", c.level)
        put("front", c.front)
        put("reading", c.reading)
        put("pos", c.pos)
        put("back", c.back)
        put("example", c.example)
        if (!c.audioPath.isNullOrBlank()) put("audioPath", c.audioPath)
        if (c.tags.isNotEmpty()) put("tags", JSONArray(c.tags))
    }

    private fun jsonToCard(o: JSONObject): LearnCard {
        val tagsArr = o.optJSONArray("tags")
        val tags = if (tagsArr != null) {
            buildList {
                for (i in 0 until tagsArr.length()) {
                    val t = tagsArr.optString(i)
                    if (t.isNotBlank()) add(t)
                }
            }
        } else {
            emptyList()
        }
        return LearnCard(
            id = o.getString("id"),
            deckId = o.getString("deckId"),
            lang = o.optString("lang", "zh"),
            level = o.optInt("level", 1),
            front = o.getString("front"),
            reading = o.optString("reading"),
            pos = o.optString("pos"),
            back = o.getString("back"),
            example = o.optString("example"),
            audioPath = o.optString("audioPath").takeIf { it.isNotBlank() },
            tags = tags
        )
    }

    private fun readProgress(): Map<String, CardProgress> {
        if (!progressFile.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(progressFile.readText())
            buildMap {
                root.keys().forEach { id ->
                    runCatching {
                        val o = root.optJSONObject(id) ?: return@forEach
                        put(
                            id,
                            CardProgress(
                                cardId = id,
                                state = runCatching { CardState.valueOf(o.optString("st", "NEW")) }.getOrDefault(CardState.NEW),
                                stabilityDays = o.optDouble("s", 0.0),
                                difficulty = o.optDouble("d", 5.0),
                                reps = o.optInt("r", 0),
                                lapses = o.optInt("l", 0),
                                stepIndex = o.optInt("si", 0),
                                dueAtMs = o.optLong("due", 0L),
                                lastReviewedAtMs = o.optLong("lr", 0L),
                                suspended = o.optBoolean("sus", false),
                                buriedUntilDay = o.optLong("bur", 0L)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeProgress(map: Map<String, CardProgress>) {
        runCatching {
            val root = JSONObject()
            map.forEach { (id, p) ->
                root.put(id, JSONObject().apply {
                    put("st", p.state.name)
                    put("s", p.stabilityDays)
                    put("d", p.difficulty)
                    put("r", p.reps)
                    put("l", p.lapses)
                    put("si", p.stepIndex)
                    put("due", p.dueAtMs)
                    put("lr", p.lastReviewedAtMs)
                    if (p.suspended) put("sus", true)
                    if (p.buriedUntilDay > 0L) put("bur", p.buriedUntilDay)
                })
            }
            writeAtomic(progressFile, root.toString())
        }
    }

    private fun readReviewEvents(): List<LearnReviewEvent> {
        if (!reviewLogFile.exists()) return emptyList()
        return runCatching {
            reviewLogFile.readLines().mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                runCatching {
                    val o = JSONObject(line)
                    val cardId = o.optString("id")
                    if (cardId.isBlank()) return@runCatching null
                    val q = runCatching { ReviewQuality.valueOf(o.optString("q")) }.getOrNull() ?: return@runCatching null
                    val prevState = o.optString("ps").takeIf { it.isNotBlank() }
                    val wasNew = if (o.has("wn")) o.optBoolean("wn", false) else null
                    val prev = LearnCardStoreLogic.restorePreviousProgress(cardId, prevState, wasNew)
                    LearnReviewEvent(cardId, q, o.optLong("ts", 0L), prev)
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeReviewEvent(ev: LearnReviewEvent): String = JSONObject().apply {
        put("id", ev.cardId)
        put("q", ev.quality.name)
        put("ts", ev.timestampMs)
        put("ps", ev.previous.state.name)
        put("wn", LearnCardStoreLogic.wasNewReview(ev.previous))
    }.toString()

    private fun appendReviewEvent(ev: LearnReviewEvent) {
        runCatching {
            reviewLogFile.appendText(encodeReviewEvent(ev) + "\n")
        }
    }

    private fun writeReviewEvents(events: List<LearnReviewEvent>) {
        runCatching {
            val content = if (events.isEmpty()) "" else events.joinToString("\n", postfix = "\n") { encodeReviewEvent(it) }
            writeAtomic(reviewLogFile, content)
        }
    }

    private fun readCustomDecksMeta(): List<Pair<String, Pair<String, String>>> {
        if (!customDecksFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customDecksFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    runCatching {
                        val o = arr.optJSONObject(i) ?: return@runCatching
                        add(o.getString("id") to (o.getString("title") to o.optString("lang", "zh")))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeCustomDecksMeta(list: List<Pair<String, Pair<String, String>>>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { (id, meta) ->
                arr.put(JSONObject().apply {
                    put("id", id)
                    put("title", meta.first)
                    put("lang", meta.second)
                })
            }
            writeAtomic(customDecksFile, arr.toString())
        }
    }

    private fun readCardOverrides(): Map<String, LearnCard> {
        if (!cardOverridesFile.exists()) return emptyMap()
        return runCatching {
            val arr = JSONArray(cardOverridesFile.readText())
            buildMap {
                for (i in 0 until arr.length()) {
                    runCatching {
                        val o = arr.optJSONObject(i) ?: return@runCatching
                        val card = jsonToCard(o)
                        put(card.id, card)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeCardOverrides(overrides: Map<String, LearnCard>) {
        runCatching {
            val arr = JSONArray()
            overrides.values.forEach { c -> arr.put(cardToJson(c)) }
            writeAtomic(cardOverridesFile, arr.toString())
        }
    }

    private fun readCustomCards(): List<LearnCard> {
        if (!customCardsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customCardsFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    runCatching {
                        val o = arr.optJSONObject(i) ?: return@runCatching
                        add(jsonToCard(o))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeCustomCards(cards: List<LearnCard>) {
        runCatching {
            val arr = JSONArray()
            cards.forEach { c -> arr.put(cardToJson(c)) }
            writeAtomic(customCardsFile, arr.toString())
        }
    }

    private fun readPrefs(): LearnPrefs {
        if (!prefsFile.exists()) return LearnPrefs()
        return runCatching {
            val o = JSONObject(prefsFile.readText())
            val overridesArr = o.optJSONArray("overrides") ?: JSONArray()
            val overrides = buildSet {
                for (i in 0 until overridesArr.length()) add(overridesArr.getString(i))
            }
            LearnPrefs(
                activeLang = o.optString("lang", "zh"),
                activeDeckId = o.optString("deckId", "zh_hsk_1"),
                pinyinMode = runCatching { PinyinDisplayMode.valueOf(o.optString("pinyin", "NEW_AND_LEARNING")) }
                    .getOrDefault(PinyinDisplayMode.NEW_AND_LEARNING),
                dailyNewLimit = o.optInt("dailyNew", 20),
                dailyReviewLimit = o.optInt("dailyRev", 120),
                targetRetention = o.optDouble("ret", 0.90),
                ttsRate = o.optDouble("tts", 1.0).toFloat(),
                unlockedLevelsOverride = overrides
            )
        }.getOrDefault(LearnPrefs())
    }

    private fun writePrefs(p: LearnPrefs) {
        runCatching {
            val o = JSONObject().apply {
                put("lang", p.activeLang)
                put("deckId", p.activeDeckId)
                put("pinyin", p.pinyinMode.name)
                put("dailyNew", p.dailyNewLimit)
                put("dailyRev", p.dailyReviewLimit)
                put("ret", p.targetRetention)
                put("tts", p.ttsRate.toDouble())
                put("overrides", JSONArray(p.unlockedLevelsOverride.toList()))
            }
            writeAtomic(prefsFile, o.toString())
        }
    }

    companion object {
        private const val MAX_TEXT_IMPORT_BYTES = 10 * 1024 * 1024
    }
}
