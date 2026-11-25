package com.blooket.td2.sync

import android.content.Context
import com.blooket.td2.neural.NeuralWeights
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class CleanModelInfo(
    val filename: String,
    val mapName: String,
    val difficulty: String,
    val title: String,
    val badge: String,
    val statsSubtitle: String,
    val isChampion: Boolean,
    val mapIcon: String
)

class ModelRepository(private val context: Context) {

    private val cacheDir = File(context.filesDir, "models").apply { mkdirs() }
    private val modelRegistry = mutableListOf<CleanModelInfo>()

    init {
        loadManifest()
    }

    private fun loadManifest() {
        try {
            val manifestFile = File(cacheDir, "manifest.json")
            val jsonStr = if (manifestFile.exists()) {
                manifestFile.readText()
            } else {
                context.assets.open("models/manifest.json").bufferedReader().use { it.readText() }
            }

            val root = JSONObject(jsonStr)
            val arr = root.getJSONArray("models")
            modelRegistry.clear()

            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val fname = item.getString("filename")
                val map = item.optString("map", "Sunny Meadow")
                val diff = item.optString("difficulty", "easy")
                val status = item.optString("status", "champion")

                val clean = formatCleanModel(fname, map, diff, status)
                modelRegistry.add(clean)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun formatCleanModel(
        filename: String,
        map: String,
        diff: String,
        status: String
    ): CleanModelInfo {
        val diffCapitalized = diff.replaceFirstChar { it.uppercase() }
        val mapIcon = when (map.lowercase()) {
            "sunny meadow" -> "🌾"
            "abandoned mine" -> "⛏️"
            "crossroads" -> "🔀"
            "lost desert" -> "🏜️"
            else -> "🎮"
        }

        val isChamp = status == "champion"
        val isCheckpoint = status == "checkpoint"
        val isVariant = filename.contains("chaos")

        val badge = when {
            filename.contains("4038k") -> "👑 RECORD"
            isChamp -> "🏆 CHAMPION"
            isCheckpoint -> "⚡ CHECKPOINT"
            isVariant -> "💥 VARIANT"
            else -> "⏸️ PARKED"
        }

        val stats = when {
            filename.contains("4038k") -> "Round 130 • 4.038M Fitness (All-Time High)"
            filename.contains("3582k") -> "Round 130 • 100/100 Lives (0 Leaks)"
            filename.contains("3410k") -> "Round 130 • Ghost Waves Neutralized"
            filename.contains("3532k") -> "Round 130 • 3.532M Fit (Dual-Path)"
            filename.contains("3179k") -> "Round 130 • 3.179M Fit (Dual-Lane Ghost)"
            filename.contains("3135k") -> "Round 130 • 3.135M Fit (Dual-Lane)"
            filename.contains("2616k") -> "Round 130 • Desert Master"
            filename.contains("checkpoint") -> "Round 130 • Fine-Tuning Checkpoint"
            filename.contains("fit541k") -> "Round 52 • 541k Fitness"
            filename.contains("fit525k") -> "Round 50 • 525k Fitness"
            filename.contains("fit379k") -> "Round 37 • 379k Fitness"
            filename.contains("fit378k") -> "Round 37 • 378k Fitness"
            filename.contains("fit357k") -> "Round 35 • 357k Fitness"
            filename.contains("fit356k") -> "Round 35 • 356k Fitness"
            filename.contains("fit349k") -> "Round 34 • 349k Fitness"
            filename.contains("fit345k") -> "Round 33 • 345k Fitness"
            filename.contains("fit338k") -> "Round 33 • 338k Fitness"
            else -> "Trained Neuroevolution Agent"
        }

        val title = "$mapIcon $map ($diffCapitalized)"

        return CleanModelInfo(
            filename = filename,
            mapName = map,
            difficulty = diff,
            title = title,
            badge = badge,
            statsSubtitle = stats,
            isChampion = isChamp,
            mapIcon = mapIcon
        )
    }

    fun getCleanModels(): List<CleanModelInfo> = modelRegistry.toList()

    /**
     * Automatically matches the user's selected Map and Difficulty.
     * Prefers Champion if available, then fallback.
     */
    fun findBestModelFor(map: String, difficulty: String): CleanModelInfo? {
        val cleanMap = map.trim()
        val cleanDiff = difficulty.trim().lowercase()

        // Exact map and difficulty match
        val exact = modelRegistry.firstOrNull {
            it.mapName.equals(cleanMap, ignoreCase = true) &&
            it.difficulty.equals(cleanDiff, ignoreCase = true) &&
            it.isChampion
        } ?: modelRegistry.firstOrNull {
            it.mapName.equals(cleanMap, ignoreCase = true) &&
            it.difficulty.equals(cleanDiff, ignoreCase = true)
        }

        if (exact != null) return exact

        // Partial map match if difficulty is unknown
        val mapMatch = modelRegistry.firstOrNull {
            it.mapName.equals(cleanMap, ignoreCase = true) && it.isChampion
        } ?: modelRegistry.firstOrNull {
            it.mapName.equals(cleanMap, ignoreCase = true)
        }

        return mapMatch ?: modelRegistry.firstOrNull()
    }

    fun loadWeightsFromFile(filename: String): NeuralWeights? {
        return try {
            val localFile = File(cacheDir, filename)
            val jsonStr = if (localFile.exists()) {
                localFile.readText()
            } else {
                context.assets.open("models/$filename").bufferedReader().use { it.readText() }
            }
            NeuralWeights.fromJson(jsonStr)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
