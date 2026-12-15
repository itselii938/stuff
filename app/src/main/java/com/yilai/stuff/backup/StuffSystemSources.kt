package com.yilai.stuff.backup

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Telephony
import com.yilai.stuff.core.StuffBackup
import com.yilai.stuff.core.StuffBackupSource
import org.json.JSONArray
import org.json.JSONObject

/**
 * The three kinds of data that outlive an uninstall because the phone keeps them, not us.
 *
 * They are [StuffBackup.Kind.SYSTEM] and they behave differently from the rest on purpose: a restore
 * cannot replace them, because the phone already has its own copy and wiping it would be a data loss
 * dressed up as a restore. So each one carries a natural key and a restore only adds what is missing.
 */
abstract class SystemSource(
    override val id: String,
    override val label: String,
    private val readWith: String,
) : StuffBackupSource {

    override val kind: StuffBackup.Kind = StuffBackup.Kind.SYSTEM

    /** Counted by the phone, not by us: answering this by opening a cursor would stall the list. */
    final override fun estimate(context: Context): Long = 0L

    final override fun available(context: Context): Boolean = granted(context, readWith)

    protected abstract fun read(context: Context): List<JSONObject>

    protected abstract fun write(context: Context, rows: JSONArray): Int

    final override fun export(
        context: Context,
        passphrase: String?,
    ): Result<StuffBackup.Entry> = runCatching {
        require(available(context)) { "needs permission" }
        val rows = read(context)
        StuffBackup.Entry(
            id = id,
            label = label,
            kind = kind,
            count = rows.size,
            body = JSONObject().put("rows", StuffBackup.rows(rows))
        )
    }

    final override fun restore(
        context: Context,
        entry: StuffBackup.Entry,
        passphrase: String?,
    ): Result<Int> = runCatching { write(context, entry.body.getJSONArray("rows")) }

    protected fun granted(context: Context, permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}

/**
 * Messages, as the SMS provider has them.
 *
 * Restoring them is the one restore here that cannot work from a normal app: the phone only lets the
 * default messaging app write SMS. That is said before anything is written rather than discovered as
 * an empty result.
 */
class MessagesSource : SystemSource("messages", "Messages", Manifest.permission.READ_SMS) {

    override fun read(context: Context): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(
                Telephony.Sms.ADDRESS,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
                Telephony.Sms.BODY,
                Telephony.Sms.READ
            ),
            null,
            null,
            "${Telephony.Sms.DATE} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                out += JSONObject()
                    .put("address", cursor.getString(0).orEmpty())
                    .put("date", cursor.getLong(1))
                    .put("type", cursor.getInt(2))
                    .put("body", cursor.getString(3).orEmpty())
                    .put("read", cursor.getInt(4) == 1)
            }
        }
        return out
    }

    override fun write(context: Context, rows: JSONArray): Int {
        check(granted(context, "android.permission.WRITE_SMS") || isDefaultMessaging(context)) {
            "Set Stuff as your messaging app first, then restore"
        }
        var written = 0
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val address = row.optString("address")
            val date = row.optLong("date")
            val body = row.optString("body")
            if (exists(context, address, date, body)) continue
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.DATE, date)
                put(Telephony.Sms.DATE_SENT, date)
                put(Telephony.Sms.TYPE, row.optInt("type", Telephony.Sms.MESSAGE_TYPE_INBOX))
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.READ, if (row.optBoolean("read")) 1 else 0)
                put(Telephony.Sms.SEEN, 1)
            }
            if (context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values) != null) written++
        }
        return written
    }

    private fun isDefaultMessaging(context: Context): Boolean =
        runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull() == context.packageName

    private fun exists(context: Context, address: String, date: Long, body: String): Boolean =
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.ADDRESS} = ? AND ${Telephony.Sms.DATE} = ? AND ${Telephony.Sms.BODY} = ?",
            arrayOf(address, date.toString(), body),
            null
        )?.use { it.count > 0 } ?: false
}

/**
 * Calendar events, matched by `uid`.
 *
 * The calendar they came from does not exist on a new phone, so the restore asks the phone for one
 * that accepts events and puts them there.
 */
class CalendarSource : SystemSource("calendar", "Calendar", Manifest.permission.READ_CALENDAR) {

    override fun read(context: Context): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(
                CalendarContract.Events.UID_2445,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.EVENT_LOCATION,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.ALL_DAY,
                CalendarContract.Events.EVENT_TIMEZONE,
                CalendarContract.Events.RRULE,
                CalendarContract.Events.DURATION
            ),
            "${CalendarContract.Events.DELETED} = 0 AND ${CalendarContract.Events.DTSTART} IS NOT NULL",
            null,
            "${CalendarContract.Events.DTSTART} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val uid = cursor.getString(0) ?: continue
                out += JSONObject()
                    .put("uid", uid)
                    .put("title", cursor.getString(1).orEmpty())
                    .put("description", cursor.getString(2).orEmpty())
                    .put("location", cursor.getString(3).orEmpty())
                    .put("start", cursor.getLong(4))
                    .put("end", cursor.getLong(5))
                    .put("allDay", cursor.getInt(6) == 1)
                    .put("zone", cursor.getString(7) ?: java.util.TimeZone.getDefault().id)
                    .put("rule", cursor.getString(8).orEmpty())
                    .put("duration", cursor.getString(9).orEmpty())
            }
        }
        return out
    }

    override fun write(context: Context, rows: JSONArray): Int {
        check(granted(context, Manifest.permission.WRITE_CALENDAR)) { "needs Calendar write access" }
        val calendar = writableCalendar(context) ?: error("no calendar here accepts events")
        var written = 0
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val uid = row.optString("uid")
            if (uid.isNotBlank() && exists(context, uid)) continue
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendar)
                put(CalendarContract.Events.UID_2445, uid.ifBlank { null })
                put(CalendarContract.Events.TITLE, row.optString("title"))
                put(CalendarContract.Events.DESCRIPTION, row.optString("description"))
                put(CalendarContract.Events.EVENT_LOCATION, row.optString("location"))
                put(CalendarContract.Events.DTSTART, row.optLong("start"))
                put(CalendarContract.Events.ALL_DAY, if (row.optBoolean("allDay")) 1 else 0)
                put(CalendarContract.Events.EVENT_TIMEZONE, row.optString("zone"))
                // A recurring event ends by its duration; only a single one has an end time.
                val rule = row.optString("rule")
                if (rule.isNotBlank()) {
                    put(CalendarContract.Events.RRULE, rule)
                    put(CalendarContract.Events.DURATION, row.optString("duration").ifBlank { "P1H" })
                } else if (row.optLong("end") > 0L) {
                    put(CalendarContract.Events.DTEND, row.optLong("end"))
                }
            }
            if (context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null) written++
        }
        return written
    }

    private fun writableCalendar(context: Context): Long? =
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            null
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun exists(context: Context, uid: String): Boolean =
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events._ID),
            "${CalendarContract.Events.UID_2445} = ?",
            arrayOf(uid),
            null
        )?.use { it.count > 0 } ?: false
}

/**
 * Contacts, keyed by name and numbers.
 *
 * A restored contact is created as a local one: the account it came from is on the old phone, and
 * writing into a Google account from here would either fail or land in the wrong place.
 */
class ContactsSource : SystemSource("contacts", "Contacts", Manifest.permission.READ_CONTACTS) {

    override fun read(context: Context): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        val resolver = context.contentResolver
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME),
            null,
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1).orEmpty().trim()
                if (name.isEmpty()) continue
                val phones = column(
                    resolver,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    id,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                )
                val emails = column(
                    resolver,
                    ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    id,
                    ContactsContract.CommonDataKinds.Email.ADDRESS
                )
                out += JSONObject()
                    .put("name", name)
                    .put("phones", JSONArray(phones))
                    .put("emails", JSONArray(emails))
            }
        }
        return out
    }

    override fun write(context: Context, rows: JSONArray): Int {
        check(granted(context, Manifest.permission.WRITE_CONTACTS)) { "needs Contacts write access" }
        var written = 0
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val name = row.optString("name").trim()
            if (name.isEmpty()) continue
            val phones = row.optJSONArray("phones").strings()
            val emails = row.optJSONArray("emails").strings()
            if (exists(context, name, phones)) continue
            val ops = ArrayList<ContentProviderOperation>()
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null as String?)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null as String?)
                .build()
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                .build()
            phones.forEach { phone ->
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                    .build()
            }
            emails.forEach { email ->
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                    .build()
            }
            if (runCatching { context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops) }
                    .isSuccess
            ) {
                written++
            }
        }
        return written
    }

    /** A name this phone already has, or a number it already has under a different name. */
    private fun exists(context: Context, name: String, phones: List<String>): Boolean {
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID),
            "${ContactsContract.Contacts.DISPLAY_NAME} = ?",
            arrayOf(name),
            null
        )?.use { if (it.count > 0) return true }
        phones.forEach { phone ->
            val digits = phone.filter { it.isDigit() }
            if (digits.length < 7) return@forEach
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone._ID),
                "${ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER} = ?",
                arrayOf("+$digits"),
                null
            )?.use { if (it.count > 0) return true }
        }
        return false
    }

    @Suppress("SameParameterValue")
    private fun column(
        resolver: android.content.ContentResolver,
        uri: android.net.Uri,
        idColumn: String,
        id: String,
        valueColumn: String,
    ): List<String> {
        val out = mutableListOf<String>()
        resolver.query(uri, arrayOf(valueColumn), "$idColumn = ?", arrayOf(id), null)?.use {
            while (it.moveToNext()) it.getString(0)?.trim()?.takeIf(String::isNotEmpty)?.let(out::add)
        }
        return out
    }

    private fun JSONArray?.strings(): List<String> {
        if (this == null) return emptyList()
        val out = mutableListOf<String>()
        for (index in 0 until length()) optString(index).takeIf(String::isNotBlank)?.let(out::add)
        return out
    }
}