package com.eli.learn.data

import android.database.sqlite.SQLiteDatabase
import com.eli.learn.domain.LearnCard
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

object AnkiApkgImporter {
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val SOUND_TAG_REGEX = Regex("\\[sound:([^\\]]+)\\]")

    data class ImportResult(
        val deckTitle: String,
        val cards: List<LearnCard>
    )

    fun importApkg(
        input: InputStream,
        deckId: String,
        fallbackTitle: String,
        lang: String,
        tempDir: File,
        mediaDestDir: File
    ): ImportResult {
        val workDir = File(tempDir, "apkg_work_${System.currentTimeMillis()}").apply { mkdirs() }
        val canonicalWork = workDir.canonicalPath
        try {
            var anki21: File? = null
            var anki2: File? = null
            var mediaJsonFile: File? = null
            val numberedMediaFiles = HashMap<String, File>()

            ZipInputStream(input).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val out = File(workDir, entry.name)
                    if (!out.canonicalPath.startsWith(canonicalWork + File.separator)) {
                        throw SecurityException("Unsafe entry in .apkg: ${entry.name}")
                    }
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                    when (entry.name) {
                        "collection.anki21" -> anki21 = out
                        "collection.anki2" -> anki2 = out
                        "media" -> mediaJsonFile = out
                        else -> if (entry.name.all { it.isDigit() }) {
                            numberedMediaFiles[entry.name] = out
                        }
                    }
                }
            }

            val dbFile = anki21 ?: anki2 ?: error("No collection database found in .apkg")
            val mediaMap = HashMap<String, String>()
            if (mediaJsonFile != null && mediaJsonFile!!.exists()) {
                runCatching {
                    val obj = JSONObject(mediaJsonFile!!.readText())
                    obj.keys().forEach { numKey ->
                        val fileName = obj.optString(numKey)
                        if (fileName.isNotBlank()) {
                            mediaMap[fileName] = numKey
                        }
                    }
                }
            }

            val cards = mutableListOf<LearnCard>()
            var deckTitle = fallbackTitle
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            db.use { sqlite ->
                runCatching {
                    sqlite.rawQuery("SELECT decks FROM col LIMIT 1", null).use { cur ->
                        if (cur.moveToFirst()) {
                            val decksObj = JSONObject(cur.getString(0))
                            decksObj.keys().forEach { k ->
                                val name = decksObj.optJSONObject(k)?.optString("name").orEmpty()
                                if (name.isNotBlank() && name != "Default") {
                                    deckTitle = name
                                }
                            }
                        }
                    }
                }

                sqlite.rawQuery("SELECT id, flds, tags FROM notes", null).use { cur ->
                    while (cur.moveToNext()) {
                        val noteId = cur.getLong(0)
                        val rawFlds = cur.getString(1).orEmpty()
                        val rawTags = cur.getString(2).orEmpty().trim()
                        val fields = rawFlds.split('\u001F')
                        if (fields.size < 2) continue

                        var audioPath: String? = null
                        for (f in fields) {
                            val m = SOUND_TAG_REGEX.find(f)
                            if (m != null) {
                                val soundName = m.groupValues[1]
                                val numKey = mediaMap[soundName]
                                val srcFile = numKey?.let { numberedMediaFiles[it] }
                                if (srcFile != null && srcFile.exists()) {
                                    mediaDestDir.mkdirs()
                                    val dest = File(mediaDestDir, File(soundName).name)
                                    srcFile.copyTo(dest, overwrite = true)
                                    audioPath = dest.absolutePath
                                    break
                                }
                            }
                        }

                        val front = cleanField(fields[0])
                        val back = cleanField(fields[1])
                        if (front.isEmpty() || back.isEmpty()) continue
                        val reading = if (lang == "ko" || fields.size < 3) "" else cleanField(fields[2])
                        val example = if (fields.size >= 4) cleanField(fields[3]) else ""
                        cards.add(
                            LearnCard(
                                id = "${deckId}_$noteId",
                                deckId = deckId,
                                lang = lang,
                                level = 1,
                                front = front,
                                reading = reading,
                                back = back,
                                example = example,
                                audioPath = audioPath,
                                tags = rawTags.split(Regex("\\s+")).filter { it.isNotBlank() }
                            )
                        )
                    }
                }
            }
            return ImportResult(deckTitle = deckTitle, cards = cards)
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun cleanField(raw: String): String = raw
        .replace(SOUND_TAG_REGEX, "")
        .replace(HTML_TAG_REGEX, " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("\\s+"), " ")
        .trim()
}
