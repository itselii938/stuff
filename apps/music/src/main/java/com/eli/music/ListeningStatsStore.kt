package com.eli.music

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyListeningPoint(
    val dayKey: String,
    val shortLabel: String,
    val minutes: Int,
    val plays: Int
)

data class ListeningStatsSummary(
    val todayMinutes: Int = 0,
    val todayPlays: Int = 0,
    val totalMinutes: Int = 0,
    val totalPlays: Int = 0,
    val streakDays: Int = 0,
    val last7Days: List<DailyListeningPoint> = emptyList(),
    val topTracks: List<Pair<String, Int>> = emptyList(),
    val topArtists: List<Pair<String, Int>> = emptyList()
)

class ListeningStatsStore(private val context: Context) {

    private val lock = Any()
    private val file: File
        get() = File(context.filesDir, "music_listening_stats.json")

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun readRoot(): JSONObject {
        if (!file.exists()) return JSONObject()
        return runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }
    }

    private fun writeRoot(root: JSONObject) {
        runCatching {
            val tmp = File(file.parentFile, "music_listening_stats.json.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(file)
        }
    }

    fun recordTrackPlay(track: AudioTrack): ListeningStatsSummary = synchronized(lock) {
        val root = readRoot()
        val key = todayKey()
        val days = root.optJSONObject("days") ?: JSONObject().also { root.put("days", it) }
        val day = days.optJSONObject(key) ?: JSONObject().also { days.put(key, it) }
        day.put("plays", day.optInt("plays", 0) + 1)

        val tracks = root.optJSONObject("tracks") ?: JSONObject().also { root.put("tracks", it) }
        val trackLabel = track.title.ifBlank { "Unknown Track" }
        tracks.put(trackLabel, tracks.optInt(trackLabel, 0) + 1)

        val artists = root.optJSONObject("artists") ?: JSONObject().also { root.put("artists", it) }
        val artistLabel = track.artist.ifBlank { "Unknown Artist" }
        artists.put(artistLabel, artists.optInt(artistLabel, 0) + 1)

        writeRoot(root)
        buildSummary(root)
    }

    fun recordListeningSeconds(seconds: Int): ListeningStatsSummary = synchronized(lock) {
        val root = readRoot()
        val key = todayKey()
        val days = root.optJSONObject("days") ?: JSONObject().also { root.put("days", it) }
        val day = days.optJSONObject(key) ?: JSONObject().also { days.put(key, it) }
        day.put("seconds", day.optInt("seconds", 0) + seconds.coerceAtLeast(0))
        writeRoot(root)
        buildSummary(root)
    }

    fun loadSummary(): ListeningStatsSummary = synchronized(lock) {
        buildSummary(readRoot())
    }

    private fun buildSummary(root: JSONObject): ListeningStatsSummary {
        val days = root.optJSONObject("days") ?: JSONObject()
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val labelFmt = SimpleDateFormat("EEE", Locale.getDefault())

        val today = todayKey()
        val todayObj = days.optJSONObject(today)
        val todayMin = (todayObj?.optInt("seconds", 0) ?: 0) / 60
        val todayPlays = todayObj?.optInt("plays", 0) ?: 0

        var totalSec = 0L
        var totalPlays = 0
        val dayKeys = days.keys()
        while (dayKeys.hasNext()) {
            val k = dayKeys.next()
            val d = days.optJSONObject(k) ?: continue
            totalSec += d.optInt("seconds", 0)
            totalPlays += d.optInt("plays", 0)
        }

        // 7-day breakdown
        val cal = Calendar.getInstance()
        val last7 = (6 downTo 0).map { back ->
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -back) }
            val k = keyFmt.format(c.time)
            val d = days.optJSONObject(k)
            DailyListeningPoint(
                dayKey = k,
                shortLabel = labelFmt.format(c.time).take(3),
                minutes = (d?.optInt("seconds", 0) ?: 0) / 60,
                plays = d?.optInt("plays", 0) ?: 0
            )
        }

        // Streak
        var streak = 0
        for (back in 0..365) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -back) }
            val k = keyFmt.format(c.time)
            val d = days.optJSONObject(k)
            val active = (d?.optInt("seconds", 0) ?: 0) > 0 || (d?.optInt("plays", 0) ?: 0) > 0
            if (active) streak++ else if (back > 0) break
        }

        fun topN(obj: JSONObject?): List<Pair<String, Int>> {
            if (obj == null) return emptyList()
            val list = mutableListOf<Pair<String, Int>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optInt(k, 0)
                if (v > 0) list.add(k to v)
            }
            return list.sortedByDescending { it.second }.take(5)
        }

        return ListeningStatsSummary(
            todayMinutes = todayMin,
            todayPlays = todayPlays,
            totalMinutes = (totalSec / 60L).toInt(),
            totalPlays = totalPlays,
            streakDays = streak,
            last7Days = last7,
            topTracks = topN(root.optJSONObject("tracks")),
            topArtists = topN(root.optJSONObject("artists"))
        )
    }
}
