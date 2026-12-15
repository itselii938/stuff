package com.yilai.stuff.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * One file that holds what the user made, so a reinstall is not a loss.
 *
 * The container is deliberately plain JSON: an envelope that says what it is, then one entry per app,
 * keyed by the same id the mini-app registry uses. Everything that reads it also writes it, so the
 * format cannot drift away from the code that fills it.
 *
 * Four kinds, because there are only four ways data is kept in this app:
 *
 * - [Kind.FILES] a set of files under the app's own directories, base64 per file. Notes, the music
 *   state, the lock screen, the shell's own state file, DataStore blobs.
 * - [Kind.DATABASE] rows per table. A plain copy of a `.db` while another process has it open is a
 *   half-written file, and a copy also carries Room's schema hashes into a build that may not match
 *   them. Rows keep the file readable and let the restore go through the same SQLite that wrote them.
 * - [Kind.SYSTEM] rows that live in a system provider, because they survive an uninstall and have to
 *   be matched against what is already on the phone instead of replacing it.
 * - [Kind.SEALED] a blob that cannot be copied usefully: the vault files are encrypted with a key in
 *   the Android Keystore, which dies with the install. Those are re-encrypted with a passphrase the
 *   user types, using [com.yilai.stuff.vault.VaultCrypto]'s portable pair.
 *
 * Nothing here knows about any particular app. The sources do that, and they are registered by the
 * app module through [StuffBackups].
 */
object StuffBackup {

    /** Bumped only when the shape below changes in a way an older reader cannot take. */
    const val FORMAT = 1

    /** The one seal this format knows. Named so a future one can be added instead of guessed at. */
    const val SEAL_PASSPHRASE = "pbkdf2-aesgcm"

    enum class Kind(val wire: String) {
        FILES("files"),
        DATABASE("database"),
        SYSTEM("system"),
        SEALED("sealed");

        companion object {
            fun byWire(raw: String?): Kind? = entries.firstOrNull { it.wire == raw }
        }
    }

    /**
     * One app's data, already turned into JSON.
     *
     * [count] is what the restore screen shows before importing, so "0 messages" and "no such app"
     * are the same number to the code and different sentences to the user.
     */
    data class Entry(
        val id: String,
        val label: String,
        val kind: Kind,
        val count: Int,
        val body: JSONObject,
    )

    data class File(
        val made: String,
        val build: String,
        val device: String,
        val sdk: Int,
        val apps: List<Entry>,
    ) {
        fun totalCount(): Int = apps.sumOf { it.count }
    }

    fun encode(file: File): String {
        val apps = JSONObject()
        file.apps.forEach { entry ->
            apps.put(
                entry.id,
                JSONObject()
                    .put("label", entry.label)
                    .put("kind", entry.kind.wire)
                    .put("count", entry.count)
                    .put("payload", entry.body)
            )
        }
        return JSONObject()
            .put("stuff_backup", FORMAT)
            .put("made", file.made)
            .put("build", file.build)
            .put("device", file.device)
            .put("sdk", file.sdk)
            .put("apps", apps)
            .toString(2)
    }

    /**
     * Read, and refuse anything that would write a partial restore.
     *
     * Every check here has a matching write somewhere: a payload that fails to decode is a restore
     * that dies halfway through, and halfway through a restore is worse than no restore at all.
     */
    fun decode(text: String): Result<File> = runCatching {
        val root = JSONObject(text)
        val version = root.optInt("stuff_backup", -1)
        require(version > 0) { "Not a Stuff backup." }
        require(version <= FORMAT) { "This backup is from a newer Stuff. Update, then restore." }
        val apps = root.optJSONObject("apps") ?: error("The backup has no app data.")
        val entries = mutableListOf<Entry>()
        val names = apps.keys()
        while (names.hasNext()) {
            val id = names.next()
            val node = apps.optJSONObject(id) ?: error("$id is not a readable entry.")
            val kind = Kind.byWire(node.optString("kind")) ?: error("$id has an unknown kind.")
            val payload = node.optJSONObject("payload") ?: error("$id has no payload.")
            validate(id, kind, payload)
            entries += Entry(
                id = id,
                label = node.optString("label", id),
                kind = kind,
                count = node.optInt("count", 0),
                body = payload,
            )
        }
        require(entries.isNotEmpty()) { "The backup is empty." }
        File(
            made = root.optString("made"),
            build = root.optString("build"),
            device = root.optString("device"),
            sdk = root.optInt("sdk", 0),
            apps = entries,
        )
    }

    /** A path map has to be readable and has to stay inside the app's own directory. */
    private fun files(paths: JSONObject, id: String) {
        val keys = paths.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            require(key.isNotBlank() && !key.startsWith("/")) { "$id has a bad file name." }
            require(!key.split('/').contains("..")) { "$id has a bad file name." }
            require(unb64(paths.optString(key)) != null) { "$id has an undecodable file." }
        }
    }

    private fun validate(id: String, kind: Kind, payload: JSONObject) {
        when (kind) {
            Kind.FILES -> files(payload.optJSONObject("paths") ?: error("$id has no files."), id)
            Kind.DATABASE -> {
                require(payload.optString("file").isNotBlank()) { "$id does not name its database." }
                val tables = payload.optJSONObject("tables") ?: error("$id has no tables.")
                val keys = tables.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val table = tables.optJSONObject(key) ?: error("$id table $key is not a table.")
                    require(table.optJSONArray("rows") != null) { "$id table $key has no rows." }
                }
                payload.optJSONObject("paths")?.let { files(it, id) }
            }
            Kind.SYSTEM -> require(payload.optJSONArray("rows") != null) { "$id has no rows." }
            Kind.SEALED -> {
                require(payload.optString("seal") == SEAL_PASSPHRASE) { "$id is sealed differently." }
                require(unb64(payload.optString("blob")) != null) { "$id has an undecodable blob." }
            }
        }
    }

    fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun unb64(raw: String): ByteArray? = runCatching { Base64.getDecoder().decode(raw) }.getOrNull()

    fun rows(rows: List<JSONObject>): JSONArray = JSONArray().apply { rows.forEach { put(it) } }
}

/**
 * One app's data, as the app module knows how to read and write it.
 *
 * Sources are cheap to describe and only do work inside [export] and [restore], so listing them for
 * the tickboxes costs a directory walk at most.
 */
interface StuffBackupSource {

    /** Same id the mini-app registry uses: "notes", "messages", "shallowfind". */
    val id: String

    val label: String

    val kind: StuffBackup.Kind

    /** True when the entry needs a passphrase, so the list can warn before the export starts. */
    val sealed: Boolean get() = kind == StuffBackup.Kind.SEALED

    /** Rough size in bytes, for the tickbox list. Never opens a database to answer. */
    fun estimate(context: Context): Long

    /**
     * False when the app does not have the permission this data lives behind.
     *
     * The list asks before it offers a tickbox: an export that dies on a permission prompt is worse
     * than a row that says what it needs.
     */
    fun available(context: Context): Boolean = true

    fun export(context: Context, passphrase: String?): Result<StuffBackup.Entry>

    /** @return how many things were written, for the result line. */
    fun restore(context: Context, entry: StuffBackup.Entry, passphrase: String?): Result<Int>
}

/**
 * The list of sources and the two operations over them.
 *
 * Lives behind an installed object for the same reason [StuffChannels] does: core-hub is compiled
 * into every mini-app and every one of them would otherwise need to link the whole app to export
 * it. The app module installs the real one at start-up; anything that only needs the UI keeps
 * working when nothing is installed.
 */
interface StuffBackupRegistry {

    /** What a restore did, so the screen can say it in one line and still mention what failed. */
    data class Restored(
        val apps: Int,
        val written: Int,
        val skipped: List<String> = emptyList(),
        val failed: List<String> = emptyList(),
    )

    fun sources(context: Context): List<StuffBackupSource>

    /**
     * Everything ticked, into one JSON string.
     *
     * @param ids the tickboxes that were on. Empty is an error rather than an empty file.
     */
    fun export(context: Context, ids: Set<String>, passphrase: String?): Result<String>

    /** The reverse. Refuses an id this build does not know, because a silent skip is a lost app. */
    fun restore(
        context: Context,
        text: String,
        ids: Set<String>,
        passphrase: String?,
    ): Result<StuffBackupRegistry.Restored>
}

object StuffBackups {

    /** A build with no registry still answers, with nothing, instead of throwing in a settings tap. */
    private val empty = object : StuffBackupRegistry {
        override fun sources(context: Context): List<StuffBackupSource> = emptyList()
        override fun export(context: Context, ids: Set<String>, passphrase: String?) =
            Result.failure<Nothing>(IllegalStateException("This build has no backup support."))
        override fun restore(
            context: Context,
            text: String,
            ids: Set<String>,
            passphrase: String?,
        ) = Result.failure<Nothing>(IllegalStateException("This build has no backup support."))
    }

    @Volatile
    private var installed: StuffBackupRegistry? = null

    fun install(registry: StuffBackupRegistry) {
        installed = registry
    }

    val current: StuffBackupRegistry
        get() = installed ?: empty

    fun isInstalled(): Boolean = installed != null
}