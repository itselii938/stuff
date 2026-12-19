package com.eli.maps

import android.content.Context
import com.eli.maps.domain.SavedPlaceData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class MapsStoreSnapshot(
    val savedPlaces: List<SavedPlaceData> = emptyList(),
    val recentSearches: List<String> = emptyList()
)

class MapsStorage(private val context: Context) {

    private val file: File
        get() = File(context.filesDir, "maps_store.json")

    @Synchronized
    fun load(): MapsStoreSnapshot {
        if (!file.exists()) return MapsStoreSnapshot()
        return runCatching {
            val root = JSONObject(file.readText())
            val savedArr = root.optJSONArray("savedPlaces") ?: JSONArray()
            val saved = buildList {
                for (i in 0 until savedArr.length()) {
                    val o = savedArr.optJSONObject(i) ?: continue
                    val name = o.optString("displayName", "").trim()
                    if (name.isEmpty()) continue
                    add(
                        SavedPlaceData(
                            displayName = name,
                            lat = o.optDouble("lat", 0.0),
                            lon = o.optDouble("lon", 0.0),
                            savedAtMs = o.optLong("savedAtMs", 0L)
                        )
                    )
                }
            }
            val recArr = root.optJSONArray("recentSearches") ?: JSONArray()
            val recents = buildList {
                for (i in 0 until recArr.length()) {
                    val q = recArr.optString(i, "").trim()
                    if (q.isNotEmpty()) add(q)
                }
            }
            MapsStoreSnapshot(savedPlaces = saved, recentSearches = recents)
        }.getOrDefault(MapsStoreSnapshot())
    }

    @Synchronized
    fun save(snapshot: MapsStoreSnapshot) {
        runCatching {
            val root = JSONObject().apply {
                put(
                    "savedPlaces",
                    JSONArray().apply {
                        snapshot.savedPlaces.forEach { p ->
                            put(
                                JSONObject()
                                    .put("displayName", p.displayName)
                                    .put("lat", p.lat)
                                    .put("lon", p.lon)
                                    .put("savedAtMs", p.savedAtMs)
                            )
                        }
                    }
                )
                put(
                    "recentSearches",
                    JSONArray().apply {
                        snapshot.recentSearches.take(15).forEach { put(it) }
                    }
                )
            }
            val tmp = File(context.filesDir, "maps_store.json.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString())
                tmp.delete()
            }
        }
    }
}
