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
            var displayName: String,
            val numbers: MutableList<String> = mutableListOf(),
            val labeledPhones: MutableList<ContactFieldValue> = mutableListOf(),
            val emails: MutableList<String> = mutableListOf(),
            val labeledEmails: MutableList<ContactFieldValue> = mutableListOf(),
            var isFavorite: Boolean = false,
            var photoUri: String? = null,
            var nickname: String = "",
            var company: String = "",
            var department: String = "",
            var jobTitle: String = "",
            var address: String = "",
            var website: String = "",
            var birthday: String = "",
            var notes: String = ""
        )

        val byId = linkedMapOf<Long, MutableContact>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.STARRED,
                    ContactsContract.Contacts.PHOTO_THUMBNAIL_URI
                ),
                null,
                null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                val nameIdx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val starIdx = c.getColumnIndex(ContactsContract.Contacts.STARRED)
                val photoIdx = c.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)
                while (c.moveToNext()) {
                    val id = c.getLong(idIdx)
                    val name = if (nameIdx >= 0) {
                        c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: "Unknown"
                    } else "Unknown"
                    val starred = starIdx >= 0 && c.getInt(starIdx) == 1
                    val photo = if (photoIdx >= 0) c.getString(photoIdx)?.takeIf { it.isNotBlank() } else null
                    byId[id] = MutableContact(
                        id = id,
                        displayName = name,
                        isFavorite = starred,
                        photoUri = photo
                    )
                }
            }
        }

        if (byId.isEmpty()) return emptyList()

        val mimeTypes = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
        )
        val placeholders = mimeTypes.joinToString(",") { "?" }
        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data.CONTACT_ID,
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.Data.DATA1,
                    ContactsContract.Data.DATA2,
                    ContactsContract.Data.DATA3,
                    ContactsContract.Data.DATA4,
                    ContactsContract.Data.DATA5
                ),
                "${ContactsContract.Data.MIMETYPE} IN ($placeholders)",
                mimeTypes,
                null
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
                val mimeIdx = c.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE)
                val d1Idx = c.getColumnIndex(ContactsContract.Data.DATA1)
                val d2Idx = c.getColumnIndex(ContactsContract.Data.DATA2)
                val d3Idx = c.getColumnIndex(ContactsContract.Data.DATA3)
                val d4Idx = c.getColumnIndex(ContactsContract.Data.DATA4)
                val d5Idx = c.getColumnIndex(ContactsContract.Data.DATA5)

                while (c.moveToNext()) {
                    val id = c.getLong(idIdx)
                    val target = byId[id] ?: continue
                    val mime = c.getString(mimeIdx).orEmpty()
                    val data1 = if (d1Idx >= 0) c.getString(d1Idx)?.trim().orEmpty() else ""
                    val data2Int = if (d2Idx >= 0) c.getInt(d2Idx) else 0
                    val data3 = if (d3Idx >= 0) c.getString(d3Idx)?.trim() else null
                    val data4 = if (d4Idx >= 0) c.getString(d4Idx)?.trim().orEmpty() else ""
                    val data5 = if (d5Idx >= 0) c.getString(d5Idx)?.trim().orEmpty() else ""

                    when (mime) {
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty()) {
                                val label = ContactsContract.CommonDataKinds.Phone
                                    .getTypeLabel(context.resources, data2Int, data3)
                                    .toString()
                                if (data1 !in target.numbers) {
                                    target.numbers.add(data1)
                                    target.labeledPhones.add(ContactFieldValue(data1, label, data2Int))
                                }
                            }
                        }
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty()) {
                                val label = ContactsContract.CommonDataKinds.Email
                                    .getTypeLabel(context.resources, data2Int, data3)
                                    .toString()
                                if (data1 !in target.emails) {
                                    target.emails.add(data1)
                                    target.labeledEmails.add(ContactFieldValue(data1, label, data2Int))
                                }
                            }
                        }
                        ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() && target.nickname.isEmpty()) target.nickname = data1
                        }
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() && target.company.isEmpty()) target.company = data1
                            if (data4.isNotEmpty() && target.jobTitle.isEmpty()) target.jobTitle = data4
                            if (data5.isNotEmpty() && target.department.isEmpty()) target.department = data5
                        }
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() && target.address.isEmpty()) target.address = data1
                        }
                        ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() && target.website.isEmpty()) target.website = data1
                        }
                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() &&
                                data2Int == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY &&
                                target.birthday.isEmpty()
                            ) {
                                target.birthday = data1
                            }
                        }
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() && target.notes.isEmpty()) target.notes = data1
                        }
                    }
                }
            }
        }

        return byId.values
            .filter { it.numbers.isNotEmpty() || it.emails.isNotEmpty() || it.displayName != "Unknown" }
            .map {
                PhoneContact(
                    id = it.id,
                    displayName = it.displayName,
                    numbers = it.numbers,
                    emails = it.emails,
                    isFavorite = it.isFavorite,
                    photoUri = it.photoUri,
                    labeledPhones = it.labeledPhones,
                    labeledEmails = it.labeledEmails,
                    nickname = it.nickname,
                    company = it.company,
                    department = it.department,
                    jobTitle = it.jobTitle,
                    address = it.address,
                    website = it.website,
                    birthday = it.birthday,
                    notes = it.notes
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

    fun addContact(name: String, phones: List<String>, emails: List<String>): Boolean =
        addContact(
            ContactDraft(
                displayName = name,
                phones = phones.mapIndexed { idx, p ->
                    ContactFieldValue(
                        value = p,
                        label = if (idx == 0) "Mobile" else "Other",
                        type = if (idx == 0) ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    )
                },
                emails = emails.map {
                    ContactFieldValue(it, "Home", ContactsContract.CommonDataKinds.Email.TYPE_HOME)
                }
            )
        )

    fun addContact(draft: ContactDraft): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return false
        val cleanName = draft.displayName.trim()
        val cleanPhones = draft.phones.mapNotNull { f ->
            f.value.trim().takeIf { it.isNotEmpty() }?.let { f.copy(value = it) }
        }
        val cleanEmails = draft.emails.mapNotNull { f ->
            f.value.trim().takeIf { it.isNotEmpty() }?.let { f.copy(value = it) }
        }
        if (cleanName.isEmpty() || (cleanPhones.isEmpty() && cleanEmails.isEmpty())) return false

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
                .build()
        )
        cleanPhones.forEach { phone ->
            val type = if (phone.type > 0) phone.type else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.value)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, type)
                    .build()
            )
        }
        cleanEmails.forEach { email ->
            val type = if (email.type > 0) email.type else ContactsContract.CommonDataKinds.Email.TYPE_HOME
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.value)
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE, type)
                    .build()
            )
        }
        appendOptionalDraftOps(ops = ops, rawContactId = null, draft = draft)
        return runCatching {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    fun updateContact(contactId: Long, newName: String, newPrimaryPhone: String): Boolean =
        updateContact(contactId, newName, listOf(newPrimaryPhone), emptyList())

    fun updateContact(contactId: Long, newName: String, phones: List<String>, emails: List<String>): Boolean =
        updateContact(
            contactId = contactId,
            draft = ContactDraft(
                displayName = newName,
                phones = phones.mapIndexed { idx, p ->
                    ContactFieldValue(
                        value = p,
                        label = if (idx == 0) "Mobile" else "Other",
                        type = if (idx == 0) ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    )
                },
                emails = emails.map {
                    ContactFieldValue(it, "Home", ContactsContract.CommonDataKinds.Email.TYPE_HOME)
                }
            )
        )

    fun updateContact(contactId: Long, draft: ContactDraft): Boolean {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return false
        val cleanName = draft.displayName.trim()
        val cleanPhones = draft.phones.mapNotNull { f ->
            f.value.trim().takeIf { it.isNotEmpty() }?.let { f.copy(value = it) }
        }
        val cleanEmails = draft.emails.mapNotNull { f ->
            f.value.trim().takeIf { it.isNotEmpty() }?.let { f.copy(value = it) }
        }
        if (cleanName.isEmpty() || (cleanPhones.isEmpty() && cleanEmails.isEmpty())) return false
        val rawId = rawContactIdFor(contactId)
        if (rawId <= 0L) return false

        val replacedMimeTypes = listOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
        )
        val ops = arrayListOf(
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(rawId.toString(), ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                )
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                .build()
        )
        replacedMimeTypes.forEach { mime ->
            ops.add(
                ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                        arrayOf(rawId.toString(), mime)
                    )
                    .build()
            )
        }
        cleanPhones.forEach { phone ->
            val type = if (phone.type > 0) phone.type else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.value)
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, type)
                    .build()
            )
        }
        cleanEmails.forEach { email ->
            val type = if (email.type > 0) email.type else ContactsContract.CommonDataKinds.Email.TYPE_HOME
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.value)
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE, type)
                    .build()
            )
        }
        appendOptionalDraftOps(ops = ops, rawContactId = rawId, draft = draft)
        return runCatching {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    private fun appendOptionalDraftOps(
        ops: MutableList<ContentProviderOperation>,
        rawContactId: Long?,
        draft: ContactDraft
    ) {
        fun newDataInsert(): ContentProviderOperation.Builder =
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).apply {
                if (rawContactId != null) {
                    withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                } else {
                    withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                }
            }

        draft.nickname.trim().takeIf { it.isNotEmpty() }?.let { nick ->
            ops.add(
                newDataInsert()
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Nickname.NAME, nick)
                    .build()
            )
        }
        val company = draft.company.trim()
        val department = draft.department.trim()
        val jobTitle = draft.jobTitle.trim()
        if (company.isNotEmpty() || department.isNotEmpty() || jobTitle.isNotEmpty()) {
            ops.add(
                newDataInsert()
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, company)
                    .withValue(ContactsContract.CommonDataKinds.Organization.DEPARTMENT, department)
                    .withValue(ContactsContract.CommonDataKinds.Organization.TITLE, jobTitle)
                    .withValue(ContactsContract.CommonDataKinds.Organization.TYPE, ContactsContract.CommonDataKinds.Organization.TYPE_WORK)
                    .build()
            )
        }
        draft.address.trim().takeIf { it.isNotEmpty() }?.let { addr ->
            ops.add(
                newDataInsert()
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, addr)
                    .withValue(ContactsContract.CommonDataKinds.StructuredPostal.TYPE, ContactsContract.CommonDataKinds.StructuredPostal.TYPE_HOME)
                    .build()
            )
        }
        draft.website.trim().takeIf { it.isNotEmpty() }?.let { web ->
            ops.add(
                newDataInsert()
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Website.URL, web)
                    .build()
            )
        }
        draft.birthday.trim().takeIf { it.isNotEmpty() }?.let { bday ->
            ops.add(
                newDataInsert()
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Event.START_DATE, bday)
                    .withValue(ContactsContract.CommonDataKinds.Event.TYPE, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)
                    .build()
            )
        }
        draft.notes.trim().takeIf { it.isNotEmpty() }?.let { note ->
            ops.add(
                newDataInsert()
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Note.NOTE, note)
                    .build()
            )
        }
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

    fun extractSecretCode(raw: String): String? {
        val match = Regex("^\\*#\\*#([0-9]+)#\\*#\\*$").matchEntire(raw.trim()) ?: return null
        return match.groupValues[1]
    }

    @SuppressLint("MissingPermission")
    fun tryHandleSecretCode(raw: String): Boolean {
        val code = extractSecretCode(raw) ?: return false
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
        return runCatching {
            tm.sendDialerSpecialCode(code)
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun placeCall(number: String): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false
        if (tryHandleSecretCode(clean)) return true
        val uri = Uri.fromParts("tel", clean, null)
        if (hasPermission(Manifest.permission.CALL_PHONE)) {
            val tm = context.getSystemService(TelecomManager::class.java)
            if ((clean.startsWith("*") || clean.startsWith("#")) && clean.endsWith("#")) {
                if (tm != null && runCatching { tm.handleMmi(clean) }.getOrDefault(false)) {
                    return true
                }
            }
            if (tm != null && runCatching { tm.placeCall(uri, null); true }.getOrDefault(false)) {
                return true
            }
            val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(callIntent); true }.getOrDefault(false)) {
                return true
            }
        }
        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(dialIntent); true }.getOrDefault(false)
    }
}
