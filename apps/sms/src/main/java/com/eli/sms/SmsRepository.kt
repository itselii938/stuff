package com.eli.sms

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ActiveThreadTracker {
    private val _activeThreadId = MutableStateFlow<Long?>(null)
    val activeThreadId: StateFlow<Long?> = _activeThreadId.asStateFlow()

    fun setActiveThread(threadId: Long?) {
        _activeThreadId.value = threadId
    }

    fun clearIfMatches(threadId: Long?) {
        if (threadId != null && _activeThreadId.value == threadId) {
            _activeThreadId.value = null
        }
    }
}

interface SmsRepository {
    fun isRoleSmsAvailable(): Boolean
    fun isDefaultSmsApp(): Boolean
    fun getActiveSubscriptions(): List<SimSubscriptionInfo>
    fun getDefaultSmsSubscriptionId(): Int
    fun observeChanges(): Flow<Unit>

    suspend fun loadConversations(): List<ConversationSummary>
    suspend fun loadThreadMessages(threadId: Long): List<SmsMmsMessage>
    suspend fun searchThreadIds(query: String): Set<Long>
    suspend fun lookupContactInfo(address: String): ContactInfo
    suspend fun lookupContactSuggestions(query: String): List<ContactSuggestion>
    suspend fun resolveOrCreateThreadId(recipients: List<String>): Long?
    suspend fun findThreadIdForRecipients(recipients: List<String>): Long?

    suspend fun insertIncomingSms(
        address: String,
        body: String,
        timestampMs: Long,
        subId: Int,
        read: Boolean
    ): Result<Pair<Uri, Long>>

    suspend fun insertOutgoingSms(
        address: String,
        body: String,
        subId: Int,
        threadId: Long? = null,
        asSent: Boolean = false
    ): Result<Pair<Uri, Long>>

    suspend fun updateSmsSendResult(smsUri: Uri, success: Boolean, errorCode: Int = 0): Result<Unit>

    suspend fun insertMms(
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
        isFailed: Boolean = false,
        contentLocation: String? = null
    ): Result<Pair<Uri, Long>>

    suspend fun updateMmsStatus(
        mmsUri: Uri,
        isSent: Boolean,
        responseStatus: Int? = null,
        messageId: String? = null
    ): Result<Unit>

    suspend fun markThreadRead(threadId: Long, read: Boolean): Result<Unit>
    suspend fun deleteThread(threadId: Long): Result<Unit>
    suspend fun deleteMessage(message: SmsMmsMessage): Result<Unit>
}
