package com.yilai.stuff.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import com.yilai.stuff.core.StuffBackup
import com.yilai.stuff.core.StuffBackupRegistry
import com.yilai.stuff.core.StuffBackupSource
import com.yilai.stuff.core.StuffCrashLog
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.profiles.StuffStorage
import com.yilai.stuff.vault.VaultCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The apps that have something worth putting in a backup, and the three ways there are to read them.
 *
 * Every entry is described by where it lives, never by how the app uses it. That is what keeps this
 * from being thirty hand-written adapters that break the next time an app renames a column: files go
 * in as files, a database goes in as rows, and a vault goes in sealed.
 */
object StuffBackupSources : StuffBackupRegistry {

    override fun sources(context: Context): List<StuffBackupSource> = buildList {
        add(FilesSource("hub", "Home screen", listOf("files/stuff_hub_state.json")))
        add(FilesSource("notes", "Notes", listOf("files/notes")))
        add(
            FilesSource("lock", "Lock", listOf("files/lock_prefs"))
        )
        add(
            FilesSource(
                "music",
                "Music",
                listOf("files/music_state.json", "files/music_listening_stats.json")
            )
        )
        add(FilesSource("weather", "Weather", prefs = listOf("weather")))
        add(FilesSource("translate", "Translate", prefs = listOf("stuff_translate")))
        add(FilesSource("phone", "Phone", prefs = listOf("stuff_phone_settings")))
        add(FilesSource("che1", "车", listOf("files/che1")))
        add(
            DatabaseSource(
                "clock",
                "Clock",
                database = "alarm_database",
                prefs = listOf("clock_prefs")
            )
        )
        add(
            DatabaseSource(
                "pao",
                "跑",
                database = "pao_runs.db",
                paths = listOf("files/datastore/pao_settings.preferences_pb")
            )
        )
        add(
            DatabaseSource(
                "screentime",
                "Screen Time",
                database = "screentime_v3.db",
                paths = listOf("files/datastore/screentime_settings.preferences_pb")
            )
        )
        add(DatabaseSource("email", "Email", database = "stuff_email.db"))
        add(
            DatabaseSource(
                "lan",
                "Lan Browser",
                database = "lan_browser_database",
                paths = listOf("files/datastore/lan_settings.preferences_pb")
            )
        )
        add(
            DatabaseSource(
                "shallowfind",
                "ShallowFind",
                database = "local_chats.db",
                paths = listOf("files/datastore/shallowfind_settings.preferences_pb")
            )
        )
        // The phone's own stores (device-shared by Android). Gated by profile policy.
        if (StuffPermissionBroker.allowsDeviceSharedData(context)) {
            add(MessagesSource())
            add(CalendarSource())
            add(ContactsSource())
        }
        add(SealedSource("passwords", "Passwords", "files/passwords.enc"))
        add(SealedSource("authenticator", "Authenticator", "files/totp.enc"))
    }

    override fun export(context: Context, ids: Set<String>, passphrase: String?): Result<String> =
        runCatching {
            require(ids.isNotEmpty()) { "Nothing is ticked." }
            val picked = sources(context).filter { it.id in ids }
            require(picked.isNotEmpty()) { "Nothing is ticked." }
            val entries = picked.map { source ->
                source.export(context, passphrase).getOrElse { error ->
                    throw IllegalStateException("${source.label}: ${error.message ?: "failed"}")
                }
            }
            StuffBackup.encode(
                StuffBackup.File(
                    made = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date()),
                    build = StuffCrashLog.version(context),
                    device = Build.MODEL.orEmpty(),
                    sdk = Build.VERSION.SDK_INT,
                    apps = entries,
                )
            )
        }

    override fun restore(
        context: Context,
        text: String,
        ids: Set<String>,
        passphrase: String?,
    ): Result<StuffBackupRegistry.Restored> = runCatching {
        val file = StuffBackup.decode(text).getOrElse { error -> throw error }
        val available = sources(context).associateBy { it.id }
        val failed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        var written = 0
        var apps = 0
        file.apps.forEach { entry ->
            if (ids.isNotEmpty() && entry.id !in ids) return@forEach
            val source = available[entry.id]
            if (source == null) {
                // A backup can hold an app this build does not have yet. Saying so is the point: a
                // silent skip turns "restored" into a lie.
                skipped += entry.label
                return@forEach
            }
            runCatching { source.restore(context, entry, passphrase) }
                .getOrElse { Result.failure(it) }
                .fold(
                    onSuccess = { count ->
                        apps++
                        written += count
                    },
                    // The reason goes with the name: "Messages" alone does not tell anyone what to do.
                    onFailure = { failed += "${entry.label}: ${it.message ?: "failed"}" },
                )
        }
        StuffBackupRegistry.Restored(apps = apps, written = written, skipped = skipped, failed = failed)
    }
}

/** Files and preference files, base64 per file, keyed by their path relative to the data directory. */
internal class FilesSource(
    override val id: String,
    override val label: String,
    private val paths: List<String> = emptyList(),
    private val prefs: List<String> = emptyList(),
) : StuffBackupSource {

    override val kind: StuffBackup.Kind = StuffBackup.Kind.FILES

    private fun roots(context: Context): List<String> =
        paths + prefs.map { "shared_prefs/$it.xml" }

    override fun estimate(context: Context): Long =
        roots(context).sumOf { relative -> fileFor(context, relative)?.let(::sizeOf) ?: 0L }

    override fun export(context: Context, passphrase: String?): Result<StuffBackup.Entry> = runCatching {
        val data = JSONObject()
        var count = 0
        roots(context).forEach { relative ->
            val file = fileFor(context, relative) ?: return@forEach
            val bases = if (file.isDirectory) file.walkTopDown().filter { it.isFile } else sequenceOf(file)
            bases.forEach { one ->
                data.put(relativeToData(context, one), StuffBackup.b64(one.readBytes()))
                count++
            }
        }
        StuffBackup.Entry(id, label, kind, count, JSONObject().put("paths", data))
    }

    override fun restore(
        context: Context,
        entry: StuffBackup.Entry,
        passphrase: String?,
    ): Result<Int> = runCatching {
        val data = entry.body.optJSONObject("paths") ?: error("no files")
        var count = 0
        val keys = data.keys()
        while (keys.hasNext()) {
            val relative = keys.next()
            val bytes = StuffBackup.unb64(data.optString(relative)) ?: error("bad file $relative")
            val target = targetFileFor(context, relative)
            val root = targetRootFor(context, relative)
            ensureContained(target, root, relative)
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
            count++
        }
        count
    }

    private fun fileFor(context: Context, relative: String): File? {
        if (relative.startsWith("shared_prefs/") && relative.endsWith(".xml")) {
            val logical = relative.removePrefix("shared_prefs/").removeSuffix(".xml")
            return StuffStorage.prefFile(context, logical).takeIf { it.exists() }
        }
        return File(dataDir(context), relative).takeIf { it.exists() }
    }

    private fun targetFileFor(context: Context, relative: String): File {
        if (relative.startsWith("shared_prefs/") && relative.endsWith(".xml")) {
            val logical = relative.removePrefix("shared_prefs/").removeSuffix(".xml")
            require(logical.isNotBlank() && !logical.contains('/') && !logical.contains('\\') && !logical.contains("..")) {
                "unsafe path $relative"
            }
            return StuffStorage.prefFile(context, logical)
        }
        return File(dataDir(context), relative)
    }

    private fun targetRootFor(context: Context, relative: String): File {
        if (relative.startsWith("shared_prefs/") && relative.endsWith(".xml")) {
            return File(com.yilai.stuff.core.profiles.StuffSystemContext.rawDataDir(context), "shared_prefs")
        }
        return dataDir(context)
    }

    private fun relativeToData(context: Context, file: File): String {
        val rawShared = File(com.yilai.stuff.core.profiles.StuffSystemContext.rawDataDir(context), "shared_prefs").absolutePath
        if (file.absolutePath.startsWith(rawShared)) {
            val xml = file.name
            val logical = xml.substringAfter("__", xml)
            return "shared_prefs/$logical"
        }
        return file.absolutePath.removePrefix(dataDir(context).absolutePath).removePrefix("/")
    }
}

/**
 * A database as rows.
 *
 * Rows rather than the file, for two reasons: a `.db` copied while another process has it open is a
 * half-written file, and the schema ships with the rows so a restore onto a fresh install can create
 * the tables it is about to fill. The `sql` per table is what makes that possible; the rows are only
 * inserted into columns that both sides have, so a backup from an older build still lands instead of
 * failing on a column that has since been renamed.
 */
internal class DatabaseSource(
    override val id: String,
    override val label: String,
    private val database: String,
    private val paths: List<String> = emptyList(),
    private val prefs: List<String> = emptyList(),
) : StuffBackupSource {

    override val kind: StuffBackup.Kind = StuffBackup.Kind.DATABASE

    private fun extras(): List<String> = paths + prefs.map { "shared_prefs/$it.xml" }

    override fun estimate(context: Context): Long {
        val db = context.getDatabasePath(database)
        return (if (db.exists()) db.length() else 0L) +
            extras().sumOf { relative -> extraFile(context, relative).let { if (it.exists()) sizeOf(it) else 0L } }
    }

    private fun extraFile(context: Context, relative: String): File {
        if (relative.startsWith("shared_prefs/") && relative.endsWith(".xml")) {
            val logical = relative.removePrefix("shared_prefs/").removeSuffix(".xml")
            return StuffStorage.prefFile(context, logical)
        }
        return File(dataDir(context), relative)
    }

    override fun export(context: Context, passphrase: String?): Result<StuffBackup.Entry> = runCatching {
        val dbFile = context.getDatabasePath(database)
        val tables = JSONObject()
        var count = 0
        if (dbFile.exists()) {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                tablesIn(db).forEach { table ->
                    val sql = createSql(db, table)
                    val rows = JSONArray()
                    db.rawQuery("SELECT * FROM \"$table\"", null).use { cursor ->
                        while (cursor.moveToNext()) {
                            rows.put(row(cursor))
                        }
                    }
                    count += rows.length()
                    tables.put(table, JSONObject().put("sql", sql.orEmpty()).put("rows", rows))
                }
            }
        }
        val files = JSONObject()
        extras().forEach { relative ->
            val file = extraFile(context, relative).takeIf { it.isFile } ?: return@forEach
            files.put(relative, StuffBackup.b64(file.readBytes()))
            count++
        }
        val body = JSONObject().put("file", database).put("tables", tables)
        if (files.length() > 0) body.put("paths", files)
        StuffBackup.Entry(id, label, kind, count, body)
    }

    override fun restore(
        context: Context,
        entry: StuffBackup.Entry,
        passphrase: String?,
    ): Result<Int> = runCatching {
        var count = 0
        val failures = mutableListOf<String>()
        val dbFile = context.getDatabasePath(database)
        dbFile.parentFile?.mkdirs()
        val tables = entry.body.optJSONObject("tables") ?: JSONObject()
        if (tables.length() > 0) {
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
                db.beginTransaction()
                try {
                    val names = tables.keys()
                    while (names.hasNext()) {
                        val name = names.next()
                        if (!SAFE_TABLE_NAME.matches(name)) {
                            failures += "unsafe table $name"
                            continue
                        }
                        val node = tables.optJSONObject(name) ?: continue
                        val rows = node.optJSONArray("rows") ?: JSONArray()
                        val sql = node.optString("sql")
                        if (sql.isNotBlank()) {
                            runCatching { db.execSQL(sql) }
                        }
                        if (!hasTable(db, name)) continue
                        runCatching { db.execSQL("DELETE FROM \"$name\"") }
                        val columns = columnsOf(db, name)
                        for (index in 0 until rows.length()) {
                            val values = android.content.ContentValues()
                            val row = rows.optJSONObject(index) ?: continue
                            row.keys().forEach { key ->
                                if (key in columns) put(values, key, row.get(key))
                            }
                            if (db.insert(name, null, values) != -1L) {
                                count++
                            } else {
                                failures += "insert failed in $name[$index]"
                            }
                        }
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        entry.body.optJSONObject("paths")?.let { files ->
            val keys = files.keys()
            while (keys.hasNext()) {
                val relative = keys.next()
                val bytes = StuffBackup.unb64(files.optString(relative)) ?: continue
                if (relative.startsWith("shared_prefs/") && relative.endsWith(".xml")) {
                    val logical = relative.removePrefix("shared_prefs/").removeSuffix(".xml")
                    if (logical.isBlank() || logical.contains('/') || logical.contains('\\') || logical.contains("..")) {
                        failures += "unsafe path $relative"
                        continue
                    }
                }
                val target = extraFile(context, relative)
                val root = if (relative.startsWith("shared_prefs/") && relative.endsWith(".xml")) {
                    File(com.yilai.stuff.core.profiles.StuffSystemContext.rawDataDir(context), "shared_prefs")
                } else {
                    dataDir(context)
                }
                val safe = runCatching { ensureContained(target, root, relative) }.getOrNull()
                if (safe == null) {
                    failures += "unsafe path $relative"
                    continue
                }
                safe.parentFile?.mkdirs()
                safe.writeBytes(bytes)
                count++
            }
        }
        if (failures.isNotEmpty()) {
            error(failures.take(3).joinToString("; "))
        }
        count
    }

    private fun tablesIn(db: SQLiteDatabase): List<String> {
        val out = mutableListOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0)
                if (name.startsWith("sqlite_") || name.startsWith("android_")) continue
                out += name
            }
        }
        return out
    }

    private fun createSql(db: SQLiteDatabase, table: String): String? =
        db.rawQuery(
            "SELECT sql FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { c -> if (c.moveToNext()) c.getString(0) else null }

    private fun hasTable(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { it.moveToNext() }

    private fun columnsOf(db: SQLiteDatabase, table: String): Set<String> =
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { c ->
            buildSet {
                while (c.moveToNext()) add(c.getString(1))
            }
        }

    private fun row(cursor: android.database.Cursor): JSONObject {
        val out = JSONObject()
        cursor.columnNames.forEachIndexed { index, name ->
            when (cursor.getType(index)) {
                android.database.Cursor.FIELD_TYPE_NULL -> out.put(name, JSONObject.NULL)
                android.database.Cursor.FIELD_TYPE_INTEGER -> out.put(name, cursor.getLong(index))
                android.database.Cursor.FIELD_TYPE_FLOAT -> out.put(name, cursor.getDouble(index))
                android.database.Cursor.FIELD_TYPE_BLOB ->
                    out.put(name, StuffBackup.b64(cursor.getBlob(index)))
                else -> out.put(name, cursor.getString(index))
            }
        }
        return out
    }

    private fun put(values: android.content.ContentValues, key: String, raw: Any?) {
        when (raw) {
            null, JSONObject.NULL -> values.putNull(key)
            is Number -> if (raw.toDouble() == raw.toLong().toDouble()) {
                values.put(key, raw.toLong())
            } else {
                values.put(key, raw.toDouble())
            }
            else -> values.put(key, raw.toString())
        }
    }
}

/**
 * A vault, re-sealed with a passphrase.
 *
 * The file on disk is encrypted with a key that lives in the Android Keystore and dies with the
 * install, so copying it produces a backup that cannot be opened anywhere. Decrypt here, encrypt
 * with the passphrase, and the reverse on the way back: the new install's Keystore key is the one
 * that ends up holding it.
 */
internal class SealedSource(
    override val id: String,
    override val label: String,
    private val path: String,
) : StuffBackupSource {

    override val kind: StuffBackup.Kind = StuffBackup.Kind.SEALED

    override fun estimate(context: Context): Long =
        File(dataDir(context), path).let { if (it.exists()) sizeOf(it) else 0L }

    override fun export(context: Context, passphrase: String?): Result<StuffBackup.Entry> = runCatching {
        require(!passphrase.isNullOrBlank()) { "needs a passphrase" }
        val file = File(dataDir(context), path)
        // Nothing saved yet is a real answer, and an empty entry restores to an empty vault.
        val plain = if (file.exists()) {
            runCatching { VaultCrypto.decrypt(file.readBytes()) }
                .getOrElse { error("the saved vault could not be opened") }
        } else ByteArray(0)
        val blob = VaultCrypto.encryptWithPassword(plain, passphrase)
        StuffBackup.Entry(
            id,
            label,
            kind,
            if (file.exists()) 1 else 0,
            JSONObject()
                .put("seal", StuffBackup.SEAL_PASSPHRASE)
                .put("blob", StuffBackup.b64(blob))
        )
    }

    override fun restore(
        context: Context,
        entry: StuffBackup.Entry,
        passphrase: String?,
    ): Result<Int> = runCatching {
        require(!passphrase.isNullOrBlank()) { "needs a passphrase" }
        val blob = StuffBackup.unb64(entry.body.optString("blob")) ?: error("no blob")
        val plain = runCatching { VaultCrypto.decryptWithPassword(blob, passphrase) }
            .getOrElse { error("wrong passphrase or damaged backup") }
        val target = File(dataDir(context), path)
        target.parentFile?.mkdirs()
        if (plain.isEmpty()) {
            target.delete()
            0
        } else {
            target.writeBytes(VaultCrypto.encrypt(plain))
            1
        }
    }
}

private val SAFE_TABLE_NAME = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

private fun ensureContained(target: File, root: File, label: String): File {
    val rootCanonical = root.canonicalFile
    val targetCanonical = target.canonicalFile
    val rootPrefix = rootCanonical.path.let { if (it.endsWith(File.separator)) it else "$it${File.separator}" }
    require(targetCanonical.path.startsWith(rootPrefix)) { "unsafe path $label" }
    return targetCanonical
}

private fun dataDir(context: Context): File = StuffStorage.activeProfileRoot(context)

private fun sizeOf(file: File): Long =
    if (file.isDirectory) {
        file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } else {
        file.length()
    }