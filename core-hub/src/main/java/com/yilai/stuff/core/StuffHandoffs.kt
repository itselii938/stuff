package com.yilai.stuff.core

import android.content.Context
import org.json.JSONObject
import java.io.File

data class StuffLiveCardsSnapshot(
    val musicTitle: String? = null,
    val musicSubtitle: String? = null,
    val musicPlaying: Boolean = false,
    val musicArtColor: Int? = null,
    val nextEventTitle: String? = null,
    val nextEventTime: String? = null,
    val weatherTemp: String? = null,
    val weatherSummary: String? = null,
    val weatherCity: String? = null,
    val weatherCode: Int = -1,
    val weatherIsDay: Boolean = true,
    val weatherUpdatedAtMs: Long = 0L,
    val latestNoteTitle: String? = null,
    val latestNotePreview: String? = null
)

object StuffLiveCardStore {
    private const val FILE_NAME = "stuff_live_cards.json"

    @Synchronized
    fun read(context: Context): StuffLiveCardsSnapshot {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return StuffLiveCardsSnapshot()
        return runCatching {
            val obj = JSONObject(file.readText())
            StuffLiveCardsSnapshot(
                musicTitle = obj.optString("musicTitle").takeIf { it.isNotBlank() },
                musicSubtitle = obj.optString("musicSubtitle").takeIf { it.isNotBlank() },
                musicPlaying = obj.optBoolean("musicPlaying", false),
                musicArtColor = if (obj.has("musicArtColor")) obj.optInt("musicArtColor", 0) else null,
                nextEventTitle = obj.optString("nextEventTitle").takeIf { it.isNotBlank() },
                nextEventTime = obj.optString("nextEventTime").takeIf { it.isNotBlank() },
                weatherTemp = obj.optString("weatherTemp").takeIf { it.isNotBlank() },
                weatherSummary = obj.optString("weatherSummary").takeIf { it.isNotBlank() },
                weatherCity = obj.optString("weatherCity").takeIf { it.isNotBlank() },
                weatherCode = obj.optInt("weatherCode", -1),
                weatherIsDay = obj.optBoolean("weatherIsDay", true),
                weatherUpdatedAtMs = obj.optLong("weatherUpdatedAtMs", 0L),
                latestNoteTitle = obj.optString("latestNoteTitle").takeIf { it.isNotBlank() },
                latestNotePreview = obj.optString("latestNotePreview").takeIf { it.isNotBlank() }
            )
        }.getOrDefault(StuffLiveCardsSnapshot())
    }

    @Synchronized
    fun updateMusic(context: Context, title: String?, subtitle: String?, playing: Boolean, artColor: Int? = null) {
        update(context) { obj ->
            obj.put("musicTitle", title.orEmpty())
            obj.put("musicSubtitle", subtitle.orEmpty())
            obj.put("musicPlaying", playing)
            if (artColor == null) obj.remove("musicArtColor") else obj.put("musicArtColor", artColor)
        }
    }

    @Synchronized
    fun updateNextEvent(context: Context, title: String?, timeLabel: String?) {
        update(context) { obj ->
            obj.put("nextEventTitle", title.orEmpty())
            obj.put("nextEventTime", timeLabel.orEmpty())
        }
    }

    @Synchronized
    fun updateWeather(
        context: Context,
        temp: String?,
        summary: String?,
        city: String?,
        code: Int = -1,
        isDay: Boolean = true
    ) {
        update(context) { obj ->
            obj.put("weatherTemp", temp.orEmpty())
            obj.put("weatherSummary", summary.orEmpty())
            obj.put("weatherCity", city.orEmpty())
            obj.put("weatherCode", code)
            obj.put("weatherIsDay", isDay)
            obj.put("weatherUpdatedAtMs", System.currentTimeMillis())
        }
    }

    @Synchronized
    fun updateLatestNote(context: Context, title: String?, preview: String?) {
        update(context) { obj ->
            obj.put("latestNoteTitle", title.orEmpty())
            obj.put("latestNotePreview", preview.orEmpty())
        }
    }

    private fun update(context: Context, mutate: (JSONObject) -> Unit) {
        runCatching {
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            file.parentFile?.mkdirs()
            val obj = if (file.exists()) {
                runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
            } else {
                JSONObject()
            }
            mutate(obj)
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(obj.toString())
                tmp.delete()
            }
        }
    }
}
