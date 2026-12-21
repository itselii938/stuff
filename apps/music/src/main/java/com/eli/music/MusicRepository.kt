package com.eli.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class MusicRepository(private val context: Context) {

    private val stateFile = File(context.applicationContext.filesDir, "music_state.json")

    data class PersistedMusicState(
        val playlists: List<MusicPlaylist>,
        val importedTracks: List<AudioTrack>,
        val favoriteUris: Set<String> = emptySet(),
        val eqPreset: EqualizerPreset = EqualizerPreset.NORMAL,
        val lastTrack: AudioTrack? = null,
        val lastQueueUris: List<String> = emptyList(),
        val lastPositionMs: Long = 0L
    )

    fun scanDeviceAudio(): List<AudioTrack> {
        val tracks = mutableListOf<AudioTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.IS_MUSIC
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} IN ('audio/mpeg', 'audio/mp3', 'audio/mp4', 'audio/flac', 'audio/ogg', 'audio/wav', 'audio/x-wav', 'audio/wave')"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val relPathCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val dur = cursor.getLong(durCol)
                    if (dur <= 0L) continue
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(
                            "content://media/external/audio/albumart".toUri(),
                            albumId
                        ).toString()
                    } else null

                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val folderName = relPath
                        ?.trimEnd('/')
                        ?.substringAfterLast('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "Music"

                    tracks.add(
                        AudioTrack(
                            id = "ms_$id",
                            uriString = contentUri.toString(),
                            title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown Track",
                            artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist",
                            album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "Unknown Album",
                            durationMs = dur,
                            albumArtUri = artUri,
                            dateAddedSec = cursor.getLong(dateCol),
                            isImported = false,
                            folderName = folderName
                        )
                    )
                }
            }
        }
        return tracks
    }

    fun extractTrackFromUri(uri: Uri): AudioTrack {
        var displayName: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    displayName = c.getString(0)
                }
            }
        }
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var durationMs = 0L

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
        runCatching { retriever.release() }

        val fallbackTitle = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Audio Track"
        return AudioTrack(
            id = "imp_${UUID.randomUUID()}",
            uriString = uri.toString(),
            title = title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            artist = artist?.takeIf { it.isNotBlank() } ?: "Local File",
            album = album?.takeIf { it.isNotBlank() } ?: "Imported",
            durationMs = durationMs,
            albumArtUri = null,
            dateAddedSec = System.currentTimeMillis() / 1000L,
            isImported = true,
            folderName = "Imported"
        )
    }

    @Synchronized
    fun loadPersistedState(): PersistedMusicState {
        if (!stateFile.exists()) return PersistedMusicState(emptyList(), emptyList())
        return runCatching {
            val root = JSONObject(stateFile.readText())
            val playlists = buildList {
                val arr = root.optJSONArray("playlists") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val urisArr = obj.optJSONArray("trackUris") ?: JSONArray()
                    val uris = buildList {
                        for (j in 0 until urisArr.length()) {
                            add(urisArr.getString(j))
                        }
                    }
                    add(
                        MusicPlaylist(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            trackUris = uris,
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
            val imported = buildList {
                val arr = root.optJSONArray("importedTracks") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        AudioTrack(
                            id = obj.getString("id"),
                            uriString = obj.getString("uriString"),
                            title = obj.getString("title"),
                            artist = obj.getString("artist"),
                            album = obj.getString("album"),
                            durationMs = obj.optLong("durationMs", 0L),
                            albumArtUri = obj.optString("albumArtUri").takeIf { it.isNotBlank() },
                            dateAddedSec = obj.optLong("dateAddedSec", 0L),
                            isImported = true,
                            folderName = "Imported"
                        )
                    )
                }
            }
            val favs = buildSet {
                val arr = root.optJSONArray("favoriteUris") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    add(arr.getString(i))
                }
            }
            val eqPreset = runCatching {
                EqualizerPreset.valueOf(root.optString("eqPreset", EqualizerPreset.NORMAL.name))
            }.getOrDefault(EqualizerPreset.NORMAL)
            PersistedMusicState(
                playlists = playlists,
                importedTracks = imported,
                favoriteUris = favs,
                eqPreset = eqPreset,
                lastTrack = root.optJSONObject("lastTrack")?.let { obj ->
                    val uri = obj.optString("uriString").takeIf { it.isNotBlank() } ?: return@let null
                    AudioTrack(
                        id = obj.optString("id").ifBlank { "last" },
                        uriString = uri,
                        title = obj.optString("title").ifBlank { "Unknown Track" },
                        artist = obj.optString("artist").ifBlank { "Unknown Artist" },
                        album = obj.optString("album").ifBlank { "Unknown Album" },
                        durationMs = obj.optLong("durationMs", 0L),
                        albumArtUri = obj.optString("albumArtUri").takeIf { it.isNotBlank() },
                        dateAddedSec = obj.optLong("dateAddedSec", 0L),
                        isImported = obj.optBoolean("isImported", false),
                        folderName = obj.optString("folderName").ifBlank { "Music" }
                    )
                },
                lastQueueUris = buildList {
                    val arr = root.optJSONArray("lastQueueUris") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i)
                        if (u.isNotBlank()) add(u)
                    }
                },
                lastPositionMs = root.optLong("lastPositionMs", 0L).coerceAtLeast(0L)
            )
        }.getOrDefault(PersistedMusicState(emptyList(), emptyList()))
    }

    @Synchronized
    fun savePersistedState(
        playlists: List<MusicPlaylist>,
        importedTracks: List<AudioTrack>,
        favoriteUris: Set<String> = emptySet(),
        eqPreset: EqualizerPreset = EqualizerPreset.NORMAL,
        lastTrack: AudioTrack? = null,
        lastQueueUris: List<String> = emptyList(),
        lastPositionMs: Long = 0L
    ) {
        runCatching {
            stateFile.parentFile?.mkdirs()
            val plArray = JSONArray().apply {
                playlists.forEach { pl ->
                    put(
                        JSONObject().apply {
                            put("id", pl.id)
                            put("name", pl.name)
                            put("trackUris", JSONArray(pl.trackUris))
                            put("createdAtMs", pl.createdAtMs)
                        }
                    )
                }
            }
            val impArray = JSONArray().apply {
                importedTracks.forEach { t ->
                    put(
                        JSONObject().apply {
                            put("id", t.id)
                            put("uriString", t.uriString)
                            put("title", t.title)
                            put("artist", t.artist)
                            put("album", t.album)
                            put("durationMs", t.durationMs)
                            put("albumArtUri", t.albumArtUri ?: "")
                            put("dateAddedSec", t.dateAddedSec)
                        }
                    )
                }
            }
            val root = JSONObject().apply {
                put("playlists", plArray)
                put("importedTracks", impArray)
                put("favoriteUris", JSONArray(favoriteUris.toList()))
                put("eqPreset", eqPreset.name)
                if (lastTrack != null) {
                    put(
                        "lastTrack",
                        JSONObject().apply {
                            put("id", lastTrack.id)
                            put("uriString", lastTrack.uriString)
                            put("title", lastTrack.title)
                            put("artist", lastTrack.artist)
                            put("album", lastTrack.album)
                            put("durationMs", lastTrack.durationMs)
                            put("albumArtUri", lastTrack.albumArtUri ?: "")
                            put("dateAddedSec", lastTrack.dateAddedSec)
                            put("isImported", lastTrack.isImported)
                            put("folderName", lastTrack.folderName)
                        }
                    )
                }
                if (lastQueueUris.isNotEmpty()) {
                    put("lastQueueUris", JSONArray(lastQueueUris.take(200)))
                }
                put("lastPositionMs", lastPositionMs.coerceAtLeast(0L))
            }
            val tmp = File(stateFile.parentFile, "music_state.json.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(stateFile)) {
                stateFile.writeText(root.toString())
                tmp.delete()
            }
        }
    }
}
