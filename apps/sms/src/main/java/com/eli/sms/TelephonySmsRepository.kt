package com.eli.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class TelephonySmsRepository(
    private val context: Context,
    private val localStateStore: SmsLocalStateStore
) : SmsRepository {

    private val contactCache = ConcurrentHashMap<String, ContactInfo>()

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    override fun isRoleSmsAvailable(): Boolean {
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
        return runCatching { roleManager.isRoleAvailable(RoleManager.ROLE_SMS) }.getOrDefault(false)
    }

    override fun isDefaultSmsApp(): Boolean {
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
        return runCatching { roleManager.isRoleHeld(RoleManager.ROLE_SMS) }.getOrDefault(false)
    }

    override fun getDefaultSmsSubscriptionId(): Int {
        return runCatching { SubscriptionManager.getDefaultSmsSubscriptionId() }
            .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
    }

    override fun getActiveSubscriptions(): List<SimSubscriptionInfo> {
        val hasSubFeature = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION
        )
        if (!hasSubFeature || !hasPermission(Manifest.permission.READ_PHONE_STATE)) {
            val defaultSub = getDefaultSmsSubscriptionId()
            return if (defaultSub >= 0) {
                listOf(
                    SimSubscriptionInfo(
                        subscriptionId = defaultSub,
                        slotIndex = 0,
                        displayName = "SIM 1",
                        carrierName = ""
                    )
                )
            } else {
                emptyList()
            }
        }
        val subMgr = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        val list = runCatching {
            @Suppress("MissingPermission")
            subMgr.activeSubscriptionInfoList
        }.getOrNull().orEmpty()

        return list
            .sortedBy { it.simSlotIndex }
            .map { info ->
                @Suppress("DEPRECATION")
                val ownNumber = runCatching { info.number }.getOrDefault("") ?: ""
                SimSubscriptionInfo(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex.coerceAtLeast(0),
                    displayName = info.displayName?.toString().orEmpty(),
                    carrierName = info.carrierName?.toString().orEmpty(),
                    iconTint = info.iconTint,
                    ownNumber = ownNumber
                )
            }
    }

    override fun observeChanges(): Flow<Unit> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(Unit)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Telephony.MmsSms.CONTENT_URI,
                true,
                observer
            )
            context.contentResolver.registerContentObserver(
                Telephony.Sms.CONTENT_URI,
                true,
                observer
            )
        }
        awaitClose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    override suspend fun loadConversations(): List<ConversationSummary> = withContext(Dispatchers.IO) {
        if (!hasPermission(Manifest.permission.READ_SMS)) return@withContext emptyList()

        val canonicalMap = loadCanonicalAddresses()
        val localState = localStateStore.load()

        val simpleThreadsUri = Telephony.Threads.CONTENT_URI.buildUpon()
            .appendQueryParameter("simple", "true")
            .build()

        val baseColumns = arrayOf(
            Telephony.Threads._ID,
            Telephony.Threads.DATE,
            Telephony.Threads.RECIPIENT_IDS,
            Telephony.Threads.MESSAGE_COUNT,
            Telephony.Threads.READ,
            Telephony.Threads.SNIPPET,
            Telephony.Threads.HAS_ATTACHMENT
        )
        val withArchived = baseColumns + Telephony.Threads.ARCHIVED

        val result = mutableListOf<ConversationSummary>()
        val cursor = runCatching {
            context.contentResolver.query(
                simpleThreadsUri,
                withArchived,
                null,
                null,
                "${Telephony.Threads.DATE} DESC"
            )
        }.getOrElse {
            runCatching {
                context.contentResolver.query(
                    simpleThreadsUri,
                    baseColumns,
                    null,
                    null,
                    "${Telephony.Threads.DATE} DESC"
                )
            }.getOrNull()
        }

        cursor?.use { c ->
            val idIdx = c.getColumnIndex(Telephony.Threads._ID)
            val dateIdx = c.getColumnIndex(Telephony.Threads.DATE)
            val recIdsIdx = c.getColumnIndex(Telephony.Threads.RECIPIENT_IDS)
            val readIdx = c.getColumnIndex(Telephony.Threads.READ)
            val snippetIdx = c.getColumnIndex(Telephony.Threads.SNIPPET)
            val attachIdx = c.getColumnIndex(Telephony.Threads.HAS_ATTACHMENT)
            val archivedIdx = c.getColumnIndex(Telephony.Threads.ARCHIVED)

            while (c.moveToNext()) {
                val threadId = if (idIdx >= 0) c.getLong(idIdx) else continue
                val dateMs = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                val recIdsRaw = if (recIdsIdx >= 0) c.getString(recIdsIdx).orEmpty() else ""
                val isRead = if (readIdx >= 0) c.getInt(readIdx) == 1 else true
                val snippet = if (snippetIdx >= 0) c.getString(snippetIdx).orEmpty() else ""
                val hasAttachment = if (attachIdx >= 0) c.getInt(attachIdx) != 0 else false
                val providerArchived = if (archivedIdx >= 0) c.getInt(archivedIdx) != 0 else false

                val addresses = recIdsRaw.trim().split(' ')
                    .mapNotNull { token -> token.toLongOrNull()?.let { canonicalMap[it] } }
                    .filter { it.isNotBlank() }

                val contactInfos = addresses.map { lookupContactInfoSync(it) }
                val displayName = when {
                    addresses.isEmpty() -> "Unknown"
                    addresses.size == 1 -> contactInfos.first().displayName ?: addresses.first()
                    else -> contactInfos.mapIndexed { idx, info ->
                        info.displayName ?: addresses[idx]
                    }.joinToString(", ")
                }
                val photoUri = if (addresses.size == 1) contactInfos.firstOrNull()?.photoUri else null

                val unreadCount = if (!isRead) countUnreadInThread(threadId) else 0
                val draftText = localState.drafts[SmsStateLogic.draftKeyForThread(threadId)]
                    ?: if (addresses.isNotEmpty()) {
                        localState.drafts[SmsStateLogic.draftKeyForRecipients(addresses)]
                    } else null

                result.add(
                    ConversationSummary(
                        threadId = threadId,
                        recipientIds = recIdsRaw,
                        addresses = addresses,
                        displayName = displayName,
                        photoUri = photoUri,
                        snippet = snippet,
                        timestampMs = dateMs,
                        unreadCount = unreadCount,
                        hasAttachment = hasAttachment,
                        isPinned = threadId in localState.pinnedThreadIds,
                        isArchived = providerArchived || (threadId in localState.archivedThreadIds),
                        isBinned = threadId in localState.binnedThreadIds,
                        draftText = draftText,
                        isMuted = threadId in localState.mutedThreadIds,
                        isLocked = threadId in localState.lockedThreadIds
                    )
                )
            }
        }

        result
    }

    private fun countUnreadInThread(threadId: Long): Int {
        var count = 0
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID),
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString()),
                null
            )?.use { count += it.count }
        }
        runCatching {
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                arrayOf(Telephony.Mms._ID),
                "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0",
                arrayOf(threadId.toString()),
                null
            )?.use { count += it.count }
        }
        return count.coerceAtLeast(1)
    }

    private fun loadCanonicalAddresses(): Map<Long, String> {
        val map = HashMap<Long, String>()
        val uri = Uri.parse("content://mms-sms/canonical-addresses")
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    Telephony.CanonicalAddressesColumns._ID,
                    Telephony.CanonicalAddressesColumns.ADDRESS
                ),
                null,
                null,
                null
            )?.use { c ->
                val idIdx = c.getColumnIndex(Telephony.CanonicalAddressesColumns._ID)
                val addrIdx = c.getColumnIndex(Telephony.CanonicalAddressesColumns.ADDRESS)
                while (c.moveToNext()) {
                    if (idIdx >= 0 && addrIdx >= 0) {
                        val id = c.getLong(idIdx)
                        val addr = c.getString(addrIdx).orEmpty()
                        if (addr.isNotBlank()) map[id] = addr
                    }
                }
            }
        }
        return map
    }

    override suspend fun loadThreadMessages(threadId: Long): List<SmsMmsMessage> = withContext(Dispatchers.IO) {
        if (!hasPermission(Manifest.permission.READ_SMS)) return@withContext emptyList()

        val smsList = loadSmsForThread(threadId)
        val mmsList = loadMmsForThread(threadId)
        SmsFormatting.mergeAndSortMessages(smsList, mmsList)
    }

    private fun loadSmsForThread(threadId: Long): List<SmsMmsMessage> {
        val list = mutableListOf<SmsMmsMessage>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS,
            Telephony.Sms.ERROR_CODE,
            Telephony.Sms.SUBSCRIPTION_ID
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} ASC"
            )?.use { c ->
                val idIdx = c.getColumnIndex(Telephony.Sms._ID)
                val addrIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = c.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = c.getColumnIndex(Telephony.Sms.DATE)
                val typeIdx = c.getColumnIndex(Telephony.Sms.TYPE)
                val statusIdx = c.getColumnIndex(Telephony.Sms.STATUS)
                val errIdx = c.getColumnIndex(Telephony.Sms.ERROR_CODE)
                val subIdx = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

                while (c.moveToNext()) {
                    val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                    val address = if (addrIdx >= 0) c.getString(addrIdx).orEmpty() else ""
                    val body = if (bodyIdx >= 0) c.getString(bodyIdx).orEmpty() else ""
                    val dateMs = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                    val type = if (typeIdx >= 0) c.getInt(typeIdx) else Telephony.Sms.MESSAGE_TYPE_INBOX
                    val statusVal = if (statusIdx >= 0) c.getInt(statusIdx) else Telephony.Sms.STATUS_NONE
                    val errCode = if (errIdx >= 0) c.getInt(errIdx) else 0
                    val subId = if (subIdx >= 0 && !c.isNull(subIdx)) c.getInt(subIdx) else null

                    val isOutgoing = type != Telephony.Sms.MESSAGE_TYPE_INBOX
                    val deliveryStatus = when (type) {
                        Telephony.Sms.MESSAGE_TYPE_INBOX -> MessageDeliveryStatus.RECEIVED
                        Telephony.Sms.MESSAGE_TYPE_OUTBOX,
                        Telephony.Sms.MESSAGE_TYPE_QUEUED -> MessageDeliveryStatus.SENDING
                        Telephony.Sms.MESSAGE_TYPE_FAILED -> MessageDeliveryStatus.FAILED
                        Telephony.Sms.MESSAGE_TYPE_SENT -> when (statusVal) {
                            Telephony.Sms.STATUS_COMPLETE -> MessageDeliveryStatus.DELIVERED
                            Telephony.Sms.STATUS_FAILED -> MessageDeliveryStatus.FAILED
                            else -> MessageDeliveryStatus.SENT
                        }
                        else -> MessageDeliveryStatus.SENT
                    }

                    list.add(
                        SmsMmsMessage(
                            id = id,
                            threadId = threadId,
                            isMms = false,
                            address = address,
                            body = body,
                            timestampMs = SmsFormatting.normalizeTimestampMs(dateMs, isMms = false),
                            isOutgoing = isOutgoing,
                            status = deliveryStatus,
                            subId = subId,
                            errorMessage = if (deliveryStatus == MessageDeliveryStatus.FAILED && errCode != 0) {
                                "Error $errCode"
                            } else null
                        )
                    )
                }
            }
        }
        return list
    }

    private fun loadMmsForThread(threadId: Long): List<SmsMmsMessage> {
        val list = mutableListOf<SmsMmsMessage>()
        val projection = arrayOf(
            Telephony.Mms._ID,
            Telephony.Mms.DATE,
            Telephony.Mms.MESSAGE_BOX,
            Telephony.Mms.SUBJECT,
            Telephony.Mms.SUBSCRIPTION_ID,
            Telephony.Mms.RESPONSE_STATUS,
            Telephony.Mms.CONTENT_LOCATION
        )
        runCatching {
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                projection,
                "${Telephony.Mms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Mms.DATE} ASC"
            )?.use { c ->
                val idIdx = c.getColumnIndex(Telephony.Mms._ID)
                val dateIdx = c.getColumnIndex(Telephony.Mms.DATE)
                val boxIdx = c.getColumnIndex(Telephony.Mms.MESSAGE_BOX)
                val subIdx = c.getColumnIndex(Telephony.Mms.SUBJECT)
                val simIdx = c.getColumnIndex(Telephony.Mms.SUBSCRIPTION_ID)
                val respIdx = c.getColumnIndex(Telephony.Mms.RESPONSE_STATUS)
                val locIdx = c.getColumnIndex(Telephony.Mms.CONTENT_LOCATION)

                while (c.moveToNext()) {
                    val mmsId = if (idIdx >= 0) c.getLong(idIdx) else continue
                    val rawDateSec = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                    val msgBox = if (boxIdx >= 0) c.getInt(boxIdx) else Telephony.Mms.MESSAGE_BOX_INBOX
                    val subject = if (subIdx >= 0) c.getString(subIdx) else null
                    val simId = if (simIdx >= 0 && !c.isNull(simIdx)) c.getInt(simIdx) else null
                    val respStatus = if (respIdx >= 0 && !c.isNull(respIdx)) c.getInt(respIdx) else null
                    val contentLocation = if (locIdx >= 0) c.getString(locIdx) else null

                    val isOutgoing = msgBox != Telephony.Mms.MESSAGE_BOX_INBOX
                    val deliveryStatus = when (msgBox) {
                        Telephony.Mms.MESSAGE_BOX_INBOX -> MessageDeliveryStatus.RECEIVED
                        Telephony.Mms.MESSAGE_BOX_OUTBOX -> MessageDeliveryStatus.SENDING
                        Telephony.Mms.MESSAGE_BOX_FAILED -> MessageDeliveryStatus.FAILED
                        else -> MessageDeliveryStatus.SENT
                    }

                    val address = loadMmsPrimaryAddress(mmsId, isOutgoing)
                    val (bodyText, attachments) = loadMmsParts(mmsId)

                    list.add(
                        SmsMmsMessage(
                            id = mmsId,
                            threadId = threadId,
                            isMms = true,
                            address = address,
                            body = bodyText,
                            timestampMs = SmsFormatting.normalizeTimestampMs(rawDateSec, isMms = true),
                            isOutgoing = isOutgoing,
                            status = deliveryStatus,
                            subId = simId,
                            attachments = attachments,
                            errorMessage = if (deliveryStatus == MessageDeliveryStatus.FAILED) {
                                respStatus?.let { "MMS error $it" } ?: "MMS failed"
                            } else null,
                            subject = subject,
                            contentLocation = contentLocation
                        )
                    )
                }
            }
        }
        return list
    }

    private fun loadMmsPrimaryAddress(mmsId: Long, isOutgoing: Boolean): String {
        val targetType = if (isOutgoing) 0x97 else 0x89 // TO vs FROM
        var fallback = ""
        runCatching {
            context.contentResolver.query(
                Telephony.Mms.Addr.getAddrUriForMessage(mmsId.toString()),
                arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE),
                null,
                null,
                null
            )?.use { c ->
                val addrIdx = c.getColumnIndex(Telephony.Mms.Addr.ADDRESS)
                val typeIdx = c.getColumnIndex(Telephony.Mms.Addr.TYPE)
                while (c.moveToNext()) {
                    val addr = if (addrIdx >= 0) c.getString(addrIdx).orEmpty() else ""
                    val type = if (typeIdx >= 0) c.getInt(typeIdx) else 0
                    if (addr.isNotBlank() && addr != "insert-address-token") {
                        if (type == targetType) return addr
                        if (fallback.isEmpty()) fallback = addr
                    }
                }
            }
        }
        return fallback
    }

    private fun loadMmsParts(mmsId: Long): Pair<String, List<MmsAttachmentPart>> {
        val textParts = mutableListOf<String>()
        val attachments = mutableListOf<MmsAttachmentPart>()
        runCatching {
            context.contentResolver.query(
                Telephony.Mms.Part.getPartUriForMessage(mmsId.toString()),
                arrayOf(
                    Telephony.Mms.Part._ID,
                    Telephony.Mms.Part.CONTENT_TYPE,
                    Telephony.Mms.Part.TEXT,
                    Telephony.Mms.Part.NAME,
                    Telephony.Mms.Part.FILENAME,
                    Telephony.Mms.Part.CONTENT_LOCATION
                ),
                null,
                null,
                "${Telephony.Mms.Part.SEQ} ASC"
            )?.use { c ->
                val idIdx = c.getColumnIndex(Telephony.Mms.Part._ID)
                val ctIdx = c.getColumnIndex(Telephony.Mms.Part.CONTENT_TYPE)
                val textIdx = c.getColumnIndex(Telephony.Mms.Part.TEXT)
                val nameIdx = c.getColumnIndex(Telephony.Mms.Part.NAME)
                val fnIdx = c.getColumnIndex(Telephony.Mms.Part.FILENAME)
                val clIdx = c.getColumnIndex(Telephony.Mms.Part.CONTENT_LOCATION)

                while (c.moveToNext()) {
                    val partId = if (idIdx >= 0) c.getLong(idIdx) else continue
                    val ct = if (ctIdx >= 0) c.getString(ctIdx).orEmpty() else "application/octet-stream"
                    if (ct.equals("application/smil", ignoreCase = true)) continue

                    if (ct.startsWith("text/", ignoreCase = true)) {
                        val txt = if (textIdx >= 0) c.getString(textIdx) else null
                        if (!txt.isNullOrBlank()) {
                            textParts.add(txt)
                        }
                    } else {
                        val partUri = ContentUris.withAppendedId(Telephony.Mms.Part.CONTENT_URI, partId)
                        val fileName = listOfNotNull(
                            if (fnIdx >= 0) c.getString(fnIdx) else null,
                            if (nameIdx >= 0) c.getString(nameIdx) else null,
                            if (clIdx >= 0) c.getString(clIdx) else null
                        ).firstOrNull { it.isNotBlank() }

                        attachments.add(
                            MmsAttachmentPart(
                                partId = partId,
                                contentUri = partUri.toString(),
                                mimeType = ct,
                                fileName = fileName
                            )
                        )
                    }
                }
            }
        }
        return textParts.joinToString("\n") to attachments
    }

    override suspend fun searchThreadIds(query: String): Set<Long> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || !hasPermission(Manifest.permission.READ_SMS)) {
            return@withContext emptySet()
        }
        val matched = HashSet<Long>()
        val escaped = SmsStateLogic.escapeSqlLike(trimmed)
        val likeArg = "%$escaped%"

        // Parameterized SQL query on Sms table (safe against %, _, ', regex metacharacters)
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID),
                "${Telephony.Sms.BODY} LIKE ? ESCAPE '\\' OR ${Telephony.Sms.ADDRESS} LIKE ? ESCAPE '\\'",
                arrayOf(likeArg, likeArg),
                null
            )?.use { c ->
                val tIdx = c.getColumnIndex(Telephony.Sms.THREAD_ID)
                while (c.moveToNext()) {
                    if (tIdx >= 0) matched.add(c.getLong(tIdx))
                }
            }
        }

        // Also query MmsSms.SEARCH_URI for MMS text/subjects
        runCatching {
            val searchUri = Telephony.MmsSms.SEARCH_URI.buildUpon()
                .appendQueryParameter("pattern", trimmed)
                .build()
            context.contentResolver.query(
                searchUri,
                arrayOf(Telephony.Threads._ID, "thread_id"),
                null,
                null,
                null
            )?.use { c ->
                val tIdx = c.getColumnIndex("thread_id").takeIf { it >= 0 }
                    ?: c.getColumnIndex(Telephony.Threads._ID)
                while (c.moveToNext()) {
                    if (tIdx >= 0) {
                        val tid = c.getLong(tIdx)
                        if (tid > 0L) matched.add(tid)
                    }
                }
            }
        }

        matched
    }

    override suspend fun lookupContactInfo(address: String): ContactInfo = withContext(Dispatchers.IO) {
        lookupContactInfoSync(address)
    }

    private fun lookupContactInfoSync(address: String): ContactInfo {
        val clean = address.trim()
        if (clean.isEmpty()) return ContactInfo(null, null, "")
        val normalized = SmsFormatting.normalizePhoneForComparison(clean).ifBlank { clean }
        contactCache[normalized]?.let { return it }

        if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            return ContactInfo(null, null, normalized)
        }

        var displayName: String? = null
        var photoUri: String? = null
        runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(clean)
            )
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
                ),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val photoIdx = c.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)
                    if (nameIdx >= 0) displayName = c.getString(nameIdx)
                    if (photoIdx >= 0) photoUri = c.getString(photoIdx)
                }
            }
        }

        val info = ContactInfo(displayName, photoUri, normalized)
        contactCache[normalized] = info
        return info
    }

    override suspend fun lookupContactSuggestions(query: String): List<ContactSuggestion> =
        withContext(Dispatchers.IO) {
            if (!hasPermission(Manifest.permission.READ_CONTACTS)) return@withContext emptyList()
            val trimmed = query.trim()
            val list = mutableListOf<ContactSuggestion>()
            val seenNumbers = HashSet<String>()

            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
            )
            val selection = if (trimmed.isEmpty()) {
                null
            } else {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? ESCAPE '\\' OR " +
                    "${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ? ESCAPE '\\'"
            }
            val args = if (trimmed.isEmpty()) null else {
                val like = "%${SmsStateLogic.escapeSqlLike(trimmed)}%"
                arrayOf(like, like)
            }

            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )?.use { c ->
                    val idIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val photoIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)

                    while (c.moveToNext() && list.size < 30) {
                        val contactId = if (idIdx >= 0) c.getLong(idIdx) else 0L
                        val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else ""
                        val number = if (numIdx >= 0) c.getString(numIdx).orEmpty() else ""
                        val photo = if (photoIdx >= 0) c.getString(photoIdx) else null
                        if (number.isBlank()) continue
                        val norm = SmsFormatting.normalizePhoneForComparison(number).ifBlank { number }
                        if (seenNumbers.add(norm)) {
                            list.add(
                                ContactSuggestion(
                                    contactId = contactId,
                                    displayName = name.ifBlank { number },
                                    phoneNumber = number,
                                    normalizedNumber = norm,
                                    photoUri = photo
                                )
                            )
                        }
                    }
                }
            }
            list
        }

    override suspend fun resolveOrCreateThreadId(recipients: List<String>): Long? =
        withContext(Dispatchers.IO) {
            val clean = recipients.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            if (clean.isEmpty()) return@withContext null
            runCatching {
                Telephony.Threads.getOrCreateThreadId(context, clean)
            }.getOrNull()
        }

    override suspend fun findThreadIdForRecipients(recipients: List<String>): Long? =
        withContext(Dispatchers.IO) {
            val targetSet = recipients
                .map { SmsFormatting.normalizePhoneForComparison(it).ifBlank { it.trim() } }
                .filter { it.isNotEmpty() }
                .toSet()
            if (targetSet.isEmpty()) return@withContext null
            val conversations = loadConversations()
            conversations.firstOrNull { convo ->
                val convoSet = convo.addresses
                    .map { SmsFormatting.normalizePhoneForComparison(it).ifBlank { it.trim() } }
                    .filter { it.isNotEmpty() }
                    .toSet()
                convoSet == targetSet
            }?.threadId
        }

    override suspend fun insertIncomingSms(
        address: String,
        body: String,
        timestampMs: Long,
        subId: Int,
        read: Boolean
    ): Result<Pair<Uri, Long>> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "store incoming SMS")
        if (roleCheck.isFailure) return@withContext Result.failure(roleCheck.exceptionOrNull()!!)

        runCatching {
            val threadId = Telephony.Threads.getOrCreateThreadId(context, address)
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMs)
                put(Telephony.Sms.DATE_SENT, timestampMs)
                put(Telephony.Sms.READ, if (read) 1 else 0)
                put(Telephony.Sms.SEEN, if (read) 1 else 0)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
                put(Telephony.Sms.THREAD_ID, threadId)
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            val uri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to insert incoming SMS")
            uri to threadId
        }
    }

    override suspend fun insertOutgoingSms(
        address: String,
        body: String,
        subId: Int,
        threadId: Long?,
        asSent: Boolean
    ): Result<Pair<Uri, Long>> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "save outgoing SMS")
        if (roleCheck.isFailure) return@withContext Result.failure(roleCheck.exceptionOrNull()!!)

        runCatching {
            val resolvedThreadId = threadId ?: Telephony.Threads.getOrCreateThreadId(context, address)
            val now = System.currentTimeMillis()
            val targetUri = if (asSent) Telephony.Sms.Sent.CONTENT_URI else Telephony.Sms.Outbox.CONTENT_URI
            val type = if (asSent) Telephony.Sms.MESSAGE_TYPE_SENT else Telephony.Sms.MESSAGE_TYPE_OUTBOX
            val status = if (asSent) Telephony.Sms.STATUS_NONE else Telephony.Sms.STATUS_PENDING
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, now)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, type)
                put(Telephony.Sms.STATUS, status)
                put(Telephony.Sms.THREAD_ID, resolvedThreadId)
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            val uri = context.contentResolver.insert(targetUri, values)
                ?: throw IllegalStateException("Failed to insert outgoing SMS")
            uri to resolvedThreadId
        }
    }

    override suspend fun updateSmsSendResult(
        smsUri: Uri,
        success: Boolean,
        errorCode: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "update SMS status")
        if (roleCheck.isFailure) return@withContext roleCheck

        runCatching {
            val values = ContentValues().apply {
                if (success) {
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                    put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_NONE)
                    put(Telephony.Sms.ERROR_CODE, 0)
                } else {
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
                    put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_FAILED)
                    put(Telephony.Sms.ERROR_CODE, errorCode)
                }
            }
            context.contentResolver.update(smsUri, values, null, null)
            Unit
        }
    }

    override suspend fun insertMms(
        isInbox: Boolean,
        threadId: Long,
        dateSeconds: Long,
        subject: String?,
        fromAddress: String?,
        toAddresses: List<String>,
        parts: List<MmsPartData>,
        subId: Int,
        transactionId: String?,
        messageId: String?,
        messageSize: Long,
        read: Boolean,
        isFailed: Boolean,
        contentLocation: String?
    ): Result<Pair<Uri, Long>> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "store MMS")
        if (roleCheck.isFailure) return@withContext Result.failure(roleCheck.exceptionOrNull()!!)

        runCatching {
            val boxUri = when {
                isFailed -> Telephony.Mms.CONTENT_URI
                isInbox -> Telephony.Mms.Inbox.CONTENT_URI
                else -> Telephony.Mms.Outbox.CONTENT_URI
            }
            val msgBox = when {
                isFailed -> Telephony.Mms.MESSAGE_BOX_FAILED
                isInbox -> Telephony.Mms.MESSAGE_BOX_INBOX
                else -> Telephony.Mms.MESSAGE_BOX_OUTBOX
            }
            val hasMedia = parts.any {
                !it.contentType.startsWith("text/", ignoreCase = true) &&
                    !it.contentType.equals("application/smil", ignoreCase = true)
            }
            val values = ContentValues().apply {
                put(Telephony.Mms.THREAD_ID, threadId)
                put(Telephony.Mms.DATE, dateSeconds)
                put(Telephony.Mms.READ, if (read) 1 else 0)
                put(Telephony.Mms.SEEN, if (read) 1 else 0)
                put(Telephony.Mms.MESSAGE_BOX, msgBox)
                put(
                    Telephony.Mms.MESSAGE_TYPE,
                    if (isInbox) MmsPduCodec.MESSAGE_TYPE_RETRIEVE_CONF else MmsPduCodec.MESSAGE_TYPE_SEND_REQ
                )
                put(Telephony.Mms.MMS_VERSION, 0x12)
                put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.related")
                if (!subject.isNullOrBlank()) {
                    put(Telephony.Mms.SUBJECT, subject)
                    put(Telephony.Mms.SUBJECT_CHARSET, MmsPduCodec.CHARSET_UTF8)
                }
                if (!transactionId.isNullOrBlank()) put(Telephony.Mms.TRANSACTION_ID, transactionId)
                if (!messageId.isNullOrBlank()) put(Telephony.Mms.MESSAGE_ID, messageId)
                if (!contentLocation.isNullOrBlank()) put(Telephony.Mms.CONTENT_LOCATION, contentLocation)
                put(Telephony.Mms.MESSAGE_SIZE, messageSize)
                put(Telephony.Mms.TEXT_ONLY, if (hasMedia) 0 else 1)
                if (subId >= 0) put(Telephony.Mms.SUBSCRIPTION_ID, subId)
            }

            val mmsUri = context.contentResolver.insert(boxUri, values)
                ?: throw IllegalStateException("Failed to insert MMS row")
            val msgId = ContentUris.parseId(mmsUri)

            // Insert addresses
            val addrUri = Telephony.Mms.Addr.getAddrUriForMessage(msgId.toString())
            if (!fromAddress.isNullOrBlank()) {
                context.contentResolver.insert(addrUri, ContentValues().apply {
                    put(Telephony.Mms.Addr.MSG_ID, msgId)
                    put(Telephony.Mms.Addr.ADDRESS, fromAddress)
                    put(Telephony.Mms.Addr.TYPE, 0x89) // FROM
                    put(Telephony.Mms.Addr.CHARSET, MmsPduCodec.CHARSET_UTF8)
                })
            }
            for (toAddr in toAddresses.filter { it.isNotBlank() }) {
                context.contentResolver.insert(addrUri, ContentValues().apply {
                    put(Telephony.Mms.Addr.MSG_ID, msgId)
                    put(Telephony.Mms.Addr.ADDRESS, toAddr)
                    put(Telephony.Mms.Addr.TYPE, 0x97) // TO
                    put(Telephony.Mms.Addr.CHARSET, MmsPduCodec.CHARSET_UTF8)
                })
            }

            // Insert parts
            val partListUri = Telephony.Mms.Part.getPartUriForMessage(msgId.toString())
            parts.forEachIndexed { idx, part ->
                val isText = part.contentType.startsWith("text/", ignoreCase = true) ||
                    part.contentType.equals("application/smil", ignoreCase = true)
                val partValues = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, msgId)
                    put(Telephony.Mms.Part.SEQ, idx)
                    put(Telephony.Mms.Part.CONTENT_TYPE, part.contentType)
                    if (!part.name.isNullOrBlank()) put(Telephony.Mms.Part.NAME, part.name)
                    if (!part.fileName.isNullOrBlank()) put(Telephony.Mms.Part.FILENAME, part.fileName)
                    if (!part.contentId.isNullOrBlank()) put(Telephony.Mms.Part.CONTENT_ID, part.contentId)
                    if (!part.contentLocation.isNullOrBlank()) {
                        put(Telephony.Mms.Part.CONTENT_LOCATION, part.contentLocation)
                    }
                    if (isText) {
                        put(Telephony.Mms.Part.CHARSET, part.charsetMibEnum ?: MmsPduCodec.CHARSET_UTF8)
                        put(Telephony.Mms.Part.TEXT, part.text ?: String(part.data, Charsets.UTF_8))
                    }
                }
                val partUri = context.contentResolver.insert(partListUri, partValues)
                if (!isText && partUri != null && part.data.isNotEmpty()) {
                    context.contentResolver.openOutputStream(partUri)?.use { os ->
                        os.write(part.data)
                    }
                }
            }

            mmsUri to msgId
        }
    }

    override suspend fun updateMmsStatus(
        mmsUri: Uri,
        isSent: Boolean,
        responseStatus: Int?,
        messageId: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "update MMS status")
        if (roleCheck.isFailure) return@withContext roleCheck

        runCatching {
            val values = ContentValues().apply {
                put(
                    Telephony.Mms.MESSAGE_BOX,
                    if (isSent) Telephony.Mms.MESSAGE_BOX_SENT else Telephony.Mms.MESSAGE_BOX_FAILED
                )
                if (responseStatus != null) put(Telephony.Mms.RESPONSE_STATUS, responseStatus)
                if (!messageId.isNullOrBlank()) put(Telephony.Mms.MESSAGE_ID, messageId)
            }
            context.contentResolver.update(mmsUri, values, null, null)
            Unit
        }
    }

    override suspend fun markThreadRead(threadId: Long, read: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "mark thread read")
            if (roleCheck.isFailure) return@withContext roleCheck

            runCatching {
                val targetFlag = if (read) 1 else 0
                val currentFilter = if (read) "0" else "1"
                val smsValues = ContentValues().apply {
                    put(Telephony.Sms.READ, targetFlag)
                    if (read) put(Telephony.Sms.SEEN, 1)
                }
                context.contentResolver.update(
                    Telephony.Sms.CONTENT_URI,
                    smsValues,
                    "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = ?",
                    arrayOf(threadId.toString(), currentFilter)
                )

                val mmsValues = ContentValues().apply {
                    put(Telephony.Mms.READ, targetFlag)
                    if (read) put(Telephony.Mms.SEEN, 1)
                }
                context.contentResolver.update(
                    Telephony.Mms.CONTENT_URI,
                    mmsValues,
                    "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = ?",
                    arrayOf(threadId.toString(), currentFilter)
                )
                Unit
            }
        }

    override suspend fun deleteThread(threadId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "delete conversation")
        if (roleCheck.isFailure) return@withContext roleCheck

        runCatching {
            context.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
            context.contentResolver.delete(
                Telephony.Mms.CONTENT_URI,
                "${Telephony.Mms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
            Unit
        }
    }

    override suspend fun deleteMessage(message: SmsMmsMessage): Result<Unit> = withContext(Dispatchers.IO) {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(isDefaultSmsApp(), "delete message")
        if (roleCheck.isFailure) return@withContext roleCheck

        runCatching {
            val baseUri = if (message.isMms) Telephony.Mms.CONTENT_URI else Telephony.Sms.CONTENT_URI
            val itemUri = ContentUris.withAppendedId(baseUri, message.id)
            context.contentResolver.delete(itemUri, null, null)
            Unit
        }
    }
}
