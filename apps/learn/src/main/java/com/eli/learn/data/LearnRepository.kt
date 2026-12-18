package com.eli.learn.data

import android.content.Context
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnDeckEngine
import com.eli.learn.domain.ReviewQuality
import com.yilai.stuff.core.StuffImmersionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class LearnRepository(private val context: Context) {
    private val appContext = context.applicationContext
    private val progressFile = File(appContext.filesDir, "learn_progress.json")
    private val customDeckFile = File(appContext.filesDir, "learn_custom_cards.json")

    private val _cards = MutableStateFlow<List<LearnCard>>(emptyList())
    val cards: StateFlow<List<LearnCard>> = _cards.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        val bundled = buildList {
            addAll(loadAssetDeck("decks/zh_hsk1.json", "zh"))
            addAll(loadAssetDeck("decks/ko_hangul.json", "ko"))
        }
        val custom = loadCustomCards()
        val progress = loadProgress()
        val merged = (bundled + custom).distinctBy { it.id }.map { card ->
            val p = progress[card.id]
            if (p == null) card
            else card.copy(
                repetitions = p.repetitions,
                intervalDays = p.intervalDays,
                easeFactor = p.easeFactor,
                dueAtMs = p.dueAtMs
            )
        }
        _cards.value = merged
        syncImmersion(merged)
    }

    fun review(cardId: String, quality: ReviewQuality) {
        val now = System.currentTimeMillis()
        val updated = _cards.value.map { c ->
            if (c.id == cardId) LearnDeckEngine.schedule(c, quality, now) else c
        }
        _cards.value = updated
        saveProgress(updated)
        syncImmersion(updated)
    }

    fun importDeck(raw: String, isCsv: Boolean, lang: String): Int {
        val parsed = runCatching {
            if (isCsv) LearnDeckEngine.parseCsvDeck(raw, lang)
            else LearnDeckEngine.parseJsonDeck(raw, lang)
        }.getOrDefault(emptyList())
        if (parsed.isEmpty()) return 0
        val existingCustom = loadCustomCards()
        val combinedCustom = (existingCustom + parsed).distinctBy { it.id }
        saveCustomCards(combinedCustom)
        reload()
        return parsed.size
    }

    private fun syncImmersion(allCards: List<LearnCard>) {
        StuffImmersionStore.updateLearnedWords(
            appContext,
            "zh",
            LearnDeckEngine.masteredImmersionMap(allCards, "zh")
        )
        StuffImmersionStore.updateLearnedWords(
            appContext,
            "ko",
            LearnDeckEngine.masteredImmersionMap(allCards, "ko")
        )
    }

    private fun loadAssetDeck(path: String, lang: String): List<LearnCard> =
        runCatching {
            val text = appContext.assets.open(path).bufferedReader().use { it.readText() }
            LearnDeckEngine.parseJsonDeck(text, lang)
        }.getOrDefault(emptyList())

    private fun loadCustomCards(): List<LearnCard> {
        if (!customDeckFile.exists()) return emptyList()
        return runCatching {
            LearnDeckEngine.parseJsonDeck(customDeckFile.readText(), "zh")
        }.getOrDefault(emptyList())
    }

    private fun saveCustomCards(cards: List<LearnCard>) {
        runCatching {
            val arr = JSONArray()
            cards.forEach { c ->
                arr.put(JSONObject().apply {
                    put("id", c.id)
                    put("lang", c.lang)
                    put("front", c.front)
                    put("reading", c.reading)
                    put("back", c.back)
                    put("example", c.example)
                })
            }
            customDeckFile.writeText(arr.toString())
        }
    }

    private data class Progress(
        val repetitions: Int,
        val intervalDays: Int,
        val easeFactor: Double,
        val dueAtMs: Long
    )

    private fun loadProgress(): Map<String, Progress> {
        if (!progressFile.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(progressFile.readText())
            buildMap {
                root.keys().forEach { id ->
                    val o = root.optJSONObject(id) ?: return@forEach
                    put(
                        id,
                        Progress(
                            repetitions = o.optInt("reps", 0),
                            intervalDays = o.optInt("days", 0),
                            easeFactor = o.optDouble("ef", 2.5),
                            dueAtMs = o.optLong("due", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveProgress(cards: List<LearnCard>) {
        runCatching {
            val root = JSONObject()
            cards.filter { it.repetitions > 0 || it.dueAtMs > 0L }.forEach { c ->
                root.put(c.id, JSONObject().apply {
                    put("reps", c.repetitions)
                    put("days", c.intervalDays)
                    put("ef", c.easeFactor)
                    put("due", c.dueAtMs)
                })
            }
            progressFile.writeText(root.toString())
        }
    }
}
