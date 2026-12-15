package com.yilai.stuff.e2e.host

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yilai.stuff.backup.StuffBackupSources
import com.yilai.stuff.core.StuffBackup
import com.yilai.stuff.core.StuffBackups
import com.yilai.stuff.vault.VaultCrypto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Export, delete, restore, compare. On the device, through the real stores.
 *
 * No file picker in the way: the picker is the system's, and what could break here is the envelope,
 * the row mapping and the seal, all of which are ours.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripE2eTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val note = File(context.filesDir, "notes/e2e-backup-note.json")
    private val vault = File(context.filesDir, "passwords.enc")
    private val vaultPlain = """[{"id":"e2e","title":"Mail","username":"i","password":"p"}]"""
    private val passphrase = "correct horse battery"

    @After
    fun cleanUp() {
        note.delete()
    }

    @Test
    fun exportThenRestorePutsFilesAndVaultsBack() {
        StuffBackups.install(StuffBackupSources)
        note.parentFile?.mkdirs()
        note.writeText("""{"title":"e2e","body":"still here"}""")
        vault.writeBytes(VaultCrypto.encrypt(vaultPlain.toByteArray()))

        val json = StuffBackups.current
            .export(context, setOf("notes", "hub", "passwords"), passphrase)
            .getOrThrow()
        val decoded = StuffBackup.decode(json).getOrThrow()
        val ids = decoded.apps.map { it.id }
        assertTrue("notes in the file", "notes" in ids)
        assertTrue("passwords in the file", "passwords" in ids)
        assertTrue("the backup has content", json.length > 200)
        assertFalse("the vault is not plain text in the backup", json.contains("Mail"))

        note.delete()
        vault.delete()
        assertFalse(note.exists())

        val restored = StuffBackups.current.restore(context, json, emptySet(), passphrase).getOrThrow()
        assertEquals(emptyList<String>(), restored.failed)
        assertTrue("a note file is back", note.exists())
        assertTrue(note.readText().contains("still here"))
        assertTrue("the vault is back", vault.exists())
        assertEquals(vaultPlain, VaultCrypto.decrypt(vault.readBytes()).toString(Charsets.UTF_8))
    }

    @Test
    fun aWrongPassphraseFailsThatEntryAndLeavesTheRest() {
        StuffBackups.install(StuffBackupSources)
        note.parentFile?.mkdirs()
        note.writeText("""{"title":"e2e","body":"still here"}""")
        vault.writeBytes(VaultCrypto.encrypt(vaultPlain.toByteArray()))

        val json = StuffBackups.current
            .export(context, setOf("notes", "passwords"), passphrase)
            .getOrThrow()
        note.delete()

        val restored = StuffBackups.current
            .restore(context, json, emptySet(), "wrong passphrase")
            .getOrThrow()
        assertTrue("the vault failed", restored.failed.any { it.contains("Passwords") })
        assertTrue("the note still landed", note.exists())
    }

    @Test
    fun aTickedAppWithNoSourceIsReportedNotSkipped() {
        StuffBackups.install(StuffBackupSources)
        note.parentFile?.mkdirs()
        note.writeText("""{"title":"e2e"}""")
        val json = StuffBackups.current.export(context, setOf("notes"), null).getOrThrow()
        // A backup can name an app this build does not have. It has to say so.
        val fromFuture = json.replace("\"notes\"", "\"notanapp\"")
        val restored = StuffBackups.current.restore(context, fromFuture, emptySet(), null).getOrThrow()
        assertTrue(restored.skipped.isNotEmpty())
        assertEquals(0, restored.apps)
    }
}
/** The three stores the phone owns. A restore there adds, it does not replace. */
@RunWith(AndroidJUnit4::class)
class BackupSystemStoresE2eTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver get() = context.contentResolver
    private val name = "E2E Backup Contact"
    private val number = "+6421000999"

    private fun granted(permission: String) =
        context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** An install in a test run takes the grants with it, so they are made here, every time. */
    @Before
    fun grantWhatTheseNeed() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        listOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR,
            Manifest.permission.READ_SMS
        ).forEach { permission ->
            runCatching { automation.grantRuntimePermission(context.packageName, permission) }
        }
    }

    private fun contactsWithName(): Int =
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID),
            "${ContactsContract.Contacts.DISPLAY_NAME} = ?",
            arrayOf(name),
            null
        )?.use { it.count } ?: 0

    private fun deleteContact() {
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID),
            "${ContactsContract.Contacts.DISPLAY_NAME} = ?",
            arrayOf(name),
            null
        )?.use {
            if (it.moveToFirst()) {
                resolver.delete(
                    ContactsContract.RawContacts.CONTENT_URI,
                    "${ContactsContract.RawContacts.CONTACT_ID} = ?",
                    arrayOf(it.getString(0))
                )
            }
        }
    }

    @Test
    fun contactsComeBackOnceAndOnlyOnce() {
        Assume.assumeTrue(granted(Manifest.permission.READ_CONTACTS))
        Assume.assumeTrue(granted(Manifest.permission.WRITE_CONTACTS))
        StuffBackups.install(StuffBackupSources)
        deleteContact()

        val ops = arrayListOf(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null as String?)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null as String?)
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                .build()
        )
        resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        assertEquals(1, contactsWithName())

        val json = StuffBackups.current.export(context, setOf("contacts"), null).getOrThrow()
        assertTrue("the contact is in the file", json.contains(name))
        deleteContact()
        assertEquals(0, contactsWithName())

        val first = StuffBackups.current.restore(context, json, emptySet(), null).getOrThrow()
        assertEquals(emptyList<String>(), first.failed)
        assertEquals(1, contactsWithName())

        // Again: the phone already has it, so nothing new is written.
        val second = StuffBackups.current.restore(context, json, emptySet(), null).getOrThrow()
        assertEquals(emptyList<String>(), second.failed)
        assertEquals(0, second.written)
        assertEquals(1, contactsWithName())
        deleteContact()
    }

    @Test
    fun calendaredEventsComeBackOnceAndOnlyOnce() {
        Assume.assumeTrue(granted(Manifest.permission.READ_CALENDAR))
        Assume.assumeTrue(granted(Manifest.permission.WRITE_CALENDAR))
        StuffBackups.install(StuffBackupSources)
        val calendar = localCalendar()
        val title = "E2E Backup Event"
        deleteEvents(title)

        resolver.insert(
            CalendarContract.Events.CONTENT_URI,
            ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendar)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, System.currentTimeMillis() + 86_400_000L)
                put(CalendarContract.Events.DTEND, System.currentTimeMillis() + 90_000_000L)
                put(CalendarContract.Events.EVENT_TIMEZONE, "Pacific/Auckland")
                put(CalendarContract.Events.UID_2445, "e2e-backup-event@stuff")
            }
        )
        assertEquals(1, events(title))

        val json = StuffBackups.current.export(context, setOf("calendar"), null).getOrThrow()
        assertTrue("the event is in the file", json.contains(title))
        deleteEvents(title)
        assertEquals(0, events(title))

        val first = StuffBackups.current.restore(context, json, emptySet(), null).getOrThrow()
        assertEquals(emptyList<String>(), first.failed)
        assertEquals(1, events(title))

        val second = StuffBackups.current.restore(context, json, emptySet(), null).getOrThrow()
        assertEquals(0, second.written)
        assertEquals(1, events(title))
        deleteEvents(title)
    }

    @Test
    fun messagesRestoreSaysWhatItNeedsInsteadOfFailingQuietly() {
        Assume.assumeTrue(granted(Manifest.permission.READ_SMS))
        StuffBackups.install(StuffBackupSources)
        val json = StuffBackups.current.export(context, setOf("messages"), null).getOrThrow()
        val isDefault = Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        val restored = StuffBackups.current.restore(context, json, emptySet(), null)
        val result = restored.getOrThrow()
        if (isDefault) {
            assertEquals(emptyList<String>(), result.failed)
        } else {
            val said = result.failed.joinToString(" ")
            assertTrue("names the app and says what to change: $said", said.contains("Messages"))
            assertTrue("says what to change: $said", said.contains("messaging app"))
        }
    }

    private fun localCalendar(): Long {
        val existing = resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.ACCOUNT_TYPE} = ?",
            arrayOf(CalendarContract.ACCOUNT_TYPE_LOCAL),
            null
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }
        if (existing != null) return existing
        val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, "e2e")
            .appendQueryParameter(
                CalendarContract.Calendars.ACCOUNT_TYPE,
                CalendarContract.ACCOUNT_TYPE_LOCAL
            )
            .build()
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, "e2e")
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, "e2e")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "E2E")
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF3F51B5.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, "e2e")
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        return CalendarContract.Calendars._ID.let {
            resolver.insert(uri, values)!!.lastPathSegment!!.toLong()
        }
    }

    private fun events(title: String): Int =
        resolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events._ID),
            "${CalendarContract.Events.TITLE} = ? AND ${CalendarContract.Events.DELETED} = 0",
            arrayOf(title),
            null
        )?.use { it.count } ?: 0

    private fun deleteEvents(title: String) {
        resolver.delete(
            CalendarContract.Events.CONTENT_URI,
            "${CalendarContract.Events.TITLE} = ?",
            arrayOf(title)
        )
    }
}
