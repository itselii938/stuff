package com.eli.sms

object SmsStateLogic {

    fun filterAndSortConversations(
        conversations: List<ConversationSummary>,
        filter: ConversationFilter,
        query: String,
        matchingThreadIdsFromBodies: Set<Long> = emptySet()
    ): List<ConversationSummary> {
        val trimmedQuery = query.trim()
        val filteredByTab = conversations.filter { convo ->
            when (filter) {
                ConversationFilter.ALL -> !convo.isArchived && !convo.isBinned
                ConversationFilter.UNREAD -> convo.unreadCount > 0 && !convo.isArchived && !convo.isBinned
                ConversationFilter.ARCHIVED -> convo.isArchived && !convo.isBinned
                ConversationFilter.BIN -> convo.isBinned
            }
        }

        val filteredBySearch = if (trimmedQuery.isEmpty()) {
            filteredByTab
        } else {
            filteredByTab.filter { convo ->
                convo.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    convo.addresses.any { it.contains(trimmedQuery, ignoreCase = true) } ||
                    convo.snippet.contains(trimmedQuery, ignoreCase = true) ||
                    (convo.draftText?.contains(trimmedQuery, ignoreCase = true) == true) ||
                    convo.threadId in matchingThreadIdsFromBodies
            }
        }

        return filteredBySearch.sortedWith(
            compareByDescending<ConversationSummary> { it.isPinned }
                .thenByDescending { it.timestampMs }
                .thenByDescending { it.threadId }
        )
    }

    fun searchMessages(messages: List<SmsMmsMessage>, query: String): List<SmsMmsMessage> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return messages.filter { msg ->
            msg.body.contains(trimmed, ignoreCase = true) ||
                msg.address.contains(trimmed, ignoreCase = true) ||
                (msg.subject?.contains(trimmed, ignoreCase = true) == true)
        }
    }

    fun escapeSqlLike(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\', '%', '_' -> {
                    sb.append('\\')
                    sb.append(ch)
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun draftKeyForThread(threadId: Long): String = "thread:$threadId"

    fun draftKeyForRecipients(recipients: List<String>): String {
        val normalized = recipients
            .map { SmsFormatting.normalizePhoneForComparison(it).ifBlank { it.trim() } }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        return "addr:${normalized.joinToString(",")}"
    }

    fun formatConversationSnippet(snippet: String, draftText: String?): Pair<String, Boolean> {
        val cleanDraft = draftText?.trim()
        return if (!cleanDraft.isNullOrEmpty()) {
            "Draft: $cleanDraft" to true
        } else {
            snippet to false
        }
    }

    fun requireDefaultSmsRole(isDefaultSmsApp: Boolean, actionLabel: String): Result<Unit> {
        return if (isDefaultSmsApp) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException("Set Messages as default SMS app to $actionLabel.")
            )
        }
    }

    fun validateOutgoingMessage(
        recipients: List<String>,
        body: String,
        hasAttachments: Boolean
    ): Result<Unit> {
        val validRecipients = recipients.map { it.trim() }.filter { SmsFormatting.isDialableAddress(it) }
        if (validRecipients.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter at least one valid recipient."))
        }
        if (body.isBlank() && !hasAttachments) {
            return Result.failure(IllegalArgumentException("Message cannot be empty."))
        }
        return Result.success(Unit)
    }
}
