package com.eli.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

data class CallerLookupResult(
    val displayName: String,
    val photoUri: String?
)

class PhoneRepository(private val context: Context) {

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun isDefaultDialer(): Boolean {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            return rm.isRoleHeld(RoleManager.ROLE_DIALER)
        }
        val tm = context.getSystemService(TelecomManager::class.java)
        return tm?.defaultDialerPackage == context.packageName
    }

    fun createRequestDefaultDialerIntent(): Intent? {
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        return if (rm.isRoleAvailable(RoleManager.ROLE_DIALER) && !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
            rm.createRequestRoleIntent(RoleManager.ROLE_DIALER)
        } else null
    }

    fun loadContacts(): List<PhoneContact> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        data class MutableContact(
            val id: Long,
            val displayName: String,
            val numbers: MutableList<String>,
            val emails: MutableList<String> = mutableListOf(),
            val isFavorite: Boolean,
            val photoUri: String?
        )

        val byId = linkedMapOf<Long, MutableContact>()
        runCatching {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.STARRED,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE NOCASE ASC"
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val starIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
                val photoIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                while (c.moveToNext()) {
                    val id = c.getLong(idIdx)
                    val name = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: "Unknown"
                    val num = c.getString(numIdx)?.trim().orEmpty()
                    if (num.isEmpty()) continue
                    val starred = starIdx >= 0 && c.getInt(starIdx) == 1
                    val photo = if (photoIdx >= 0) c.getString(photoIdx)?.takeIf { it.isNotBlank() } else null
                    val existing = byId[id]
                    if (existing == null) {
                        byId[id] = MutableContact(id, name, mutableListOf(num), isFavorite = starred, photoUri = photo)
                    } else if (num !in existing.numbers) {
                        existing.numbers.add(num)
                    }
                }
            }
        }
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Email.ADDRESS
                ),
                null, null, null
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
                val addrIdx = c.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
                while (c.moveToNext()) {
                    val id = c.getLong(idIdx)
                    val addr = c.getString(addrIdx)?.trim().orEmpty()
                    if (addr.isEmpty()) continue
                    val existing = byId[id] ?: continue
                    if (addr !in existing.emails) existing.emails.add(addr)
                }
            }
        }
        return byId.values.map {
            PhoneContact(
                id = it.id,
                displayName = it.displayName,
                numbers = it.numbers,
                emails = it.emails,
                isFavorite = it.isFavorite,
                photoUri = it.photoUri
            )
        }
    }

    fun lookupCaller(number: String): CallerLookupResult? {
        if (number.isBlank() || !hasPermission(Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(number)
        )
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_URI,
                    ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
                ),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)?.takeIf { it.isNotBlank() } ?: return@use null
                    val photo = c.getString(1)?.takeIf { it.isNotBlank() }
                        ?: c.getString(2)?.takeIf { it.isNotBlank() }
                    CallerLookupResult(displayName = name, photoUri = photo)
                } else null
            }
        }.getOrNull()
    }

    fun toggleFavorite(contactId: Long, isFavorite: Boolean): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return false
        return runCatching {
            val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (isFavorite) 1 else 0)
            }
            context.contentResolver.update(contactUri, values, null, null) > 0
        }.getOrDefault(false)
    }

    fun addContact(name: String, phone: String): Boolean =
        addContact(name, listOf(phone), emptyList())

    fun addContact(name: String, phones: List<String>, emails: List<String>): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return false
        val cleanName = name.trim()
        val cleanPhones = phones.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanEmails = emails.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanName.isEmpty() || cleanPhones.isEmpty()) return false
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
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanPhones.first())
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                )
                .build()
        )
        cleanPhones.drop(1).forEach { num ->
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, num)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_OTHER)
                    .build()
            )
        }
        cleanEmails.forEach { addr ->
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, addr)
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE, ContactsContract.CommonDataKinds.Email.TYPE_HOME)
                    .build()
            )
        }
        return runCatching {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    fun updateContact(contactId: Long, newName: String, newPrimaryPhone: String): Boolean =
        updateContact(contactId, newName, listOf(newPrimaryPhone), emptyList())

    fun updateContact(contactId: Long, newName: String, phones: List<String>, emails: List<String>): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return false
        val cleanName = newName.trim()
        val cleanPhones = phones.map { it.trim() }.filter { it.isNotEmpty() }
        val cleanEmails = emails.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanName.isEmpty() || cleanPhones.isEmpty()) return false
        val ops = arrayListOf(
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                )
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                .build(),
            ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                )
                .build(),
            ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                )
                .build()
        )
        cleanPhones.forEachIndexed { idx, num ->
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactIdFor(contactId))
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, num)
                    .withValue(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        if (idx == 0) ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    )
                    .build()
            )
        }
        cleanEmails.forEach { addr ->
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactIdFor(contactId))
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, addr)
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE, ContactsContract.CommonDataKinds.Email.TYPE_HOME)
                    .build()
            )
        }
        return runCatching {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    private fun rawContactIdFor(contactId: Long): Long {
        var rawId = -1L
        runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID} = ?",
                arrayOf(contactId.toString()),
                null
            )?.use { c -> if (c.moveToFirst()) rawId = c.getLong(0) }
        }
        return rawId
    }

    fun deleteContact(contactId: Long): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return false
        return runCatching {
            val rows = context.contentResolver.delete(
                ContactsContract.RawContacts.CONTENT_URI,
                "${ContactsContract.RawContacts.CONTACT_ID} = ?",
                arrayOf(contactId.toString())
            )
            rows > 0
        }.getOrDefault(false)
    }

    fun loadCallLog(limit: Int = 200): List<CallLogEntry> {
        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) return emptyList()
        val list = mutableListOf<CallLogEntry>()
        runCatching {
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.CACHED_PHOTO_URI
            )
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(CallLog.Calls._ID)
                val numIdx = c.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val nameIdx = c.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val typeIdx = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val dateIdx = c.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val durIdx = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                val photoIdx = c.getColumnIndex(CallLog.Calls.CACHED_PHOTO_URI)
                while (c.moveToNext() && list.size < limit) {
                    val dir = when (c.getInt(typeIdx)) {
                        CallLog.Calls.INCOMING_TYPE -> CallDirection.INCOMING
                        CallLog.Calls.OUTGOING_TYPE -> CallDirection.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallDirection.MISSED
                        CallLog.Calls.REJECTED_TYPE -> CallDirection.REJECTED
                        else -> CallDirection.UNKNOWN
                    }
                    list.add(
                        CallLogEntry(
                            id = c.getLong(idIdx),
                            number = c.getString(numIdx).orEmpty(),
                            cachedName = c.getString(nameIdx)?.takeIf { it.isNotBlank() },
                            direction = dir,
                            timestampMs = c.getLong(dateIdx),
                            durationSec = c.getLong(durIdx),
                            photoUri = if (photoIdx >= 0) c.getString(photoIdx)?.takeIf { it.isNotBlank() } else null
                        )
                    )
                }
            }
        }
        return list
    }

    fun deleteCallLogEntries(ids: List<Long>): Boolean {
        if (ids.isEmpty() || !hasPermission(Manifest.permission.WRITE_CALL_LOG)) return false
        return runCatching {
            val placeholders = ids.joinToString(",") { "?" }
            val args = ids.map { it.toString() }.toTypedArray()
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} IN ($placeholders)",
                args
            ) > 0
        }.getOrDefault(false)
    }

    fun clearCallLog(): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CALL_LOG)) return false
        return runCatching {
            context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun getVoicemailNumber(): String? {
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) return null
        return runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm?.voiceMailNumber?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    fun placeCall(number: String): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false
        val uri = Uri.fromParts("tel", clean, null)
        if (hasPermission(Manifest.permission.CALL_PHONE)) {
            val tm = context.getSystemService(TelecomManager::class.java)
            if (tm != null && runCatching { tm.placeCall(uri, null); true }.getOrDefault(false)) {
                return true
            }
            val callIntent = Intent(Intent.ACTION_CALL, "tel:${Uri.encode(clean)}".toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(callIntent); true }.getOrDefault(false)) {
                return true
            }
        }
        val dialIntent = Intent(Intent.ACTION_DIAL, "tel:${Uri.encode(clean)}".toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(dialIntent); true }.getOrDefault(false)
    }
}
