package com.eli.sms

import kotlinx.serialization.Serializable

enum class MessageDeliveryStatus {
    SENDING,
    SENT,
    DELIVERED,
    FAILED,
    RECEIVED
}

enum class ConversationFilter {
    ALL,
    UNREAD,
    ARCHIVED,
    BIN
}

data class MmsAttachmentPart(
    val partId: Long,
    val contentUri: String,
    val mimeType: String,
    val fileName: String? = null,
    val sizeBytes: Long = 0L,
    val text: String? = null
) {
    val isImage: Boolean
        get() = mimeType.startsWith("image/", ignoreCase = true)

    val isVideo: Boolean
        get() = mimeType.startsWith("video/", ignoreCase = true)

    val isAudio: Boolean
        get() = mimeType.startsWith("audio/", ignoreCase = true)
}

data class DraftAttachment(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val isImage: Boolean = mimeType.startsWith("image/", ignoreCase = true)
)

data class SmsMmsMessage(
    val id: Long,
    val threadId: Long,
    val isMms: Boolean,
    val address: String,
    val body: String,
    val timestampMs: Long,
    val isOutgoing: Boolean,
    val status: MessageDeliveryStatus,
    val subId: Int? = null,
    val attachments: List<MmsAttachmentPart> = emptyList(),
    val errorMessage: String? = null,
    val subject: String? = null,
    val contentLocation: String? = null
)

data class ConversationSummary(
    val threadId: Long,
    val recipientIds: String = "",
    val addresses: List<String> = emptyList(),
    val displayName: String = "",
    val photoUri: String? = null,
    val snippet: String = "",
    val timestampMs: Long = 0L,
    val unreadCount: Int = 0,
    val hasAttachment: Boolean = false,
    val subId: Int? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isBinned: Boolean = false,
    val draftText: String? = null,
    val isMuted: Boolean = false,
    val isLocked: Boolean = false
)

data class SimSubscriptionInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val iconTint: Int = 0,
    val ownNumber: String = ""
) {
    val label: String
        get() = displayName.ifBlank { carrierName.ifBlank { "SIM ${slotIndex + 1}" } }
}

data class ContactSuggestion(
    val contactId: Long,
    val displayName: String,
    val phoneNumber: String,
    val normalizedNumber: String,
    val photoUri: String? = null
)

data class ContactInfo(
    val displayName: String?,
    val photoUri: String?,
    val normalizedNumber: String
)

sealed interface SmsRoute {
    data object Inbox : SmsRoute

    data class Thread(
        val threadId: Long?,
        val recipients: List<String>,
        val initialBody: String = "",
        val initialAttachments: List<String> = emptyList()
    ) : SmsRoute

    data class NewMessage(
        val initialRecipients: List<String> = emptyList(),
        val initialBody: String = "",
        val initialAttachments: List<String> = emptyList()
    ) : SmsRoute

    data object Settings : SmsRoute
}

@Serializable
enum class SmsThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Serializable
enum class SmsMessageTextSize(val label: String, val sp: Int) {
    SMALL("Small", 13),
    MEDIUM("Medium", 15),
    LARGE("Large", 18)
}

@Serializable
data class SmsSettings(
    val themeMode: SmsThemeMode = SmsThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true,
    val showNotificationPreview: Boolean = true,
    val deliveryReportsEnabled: Boolean = false,
    val enterToSend: Boolean = false,
    val signatureEnabled: Boolean = false,
    val signatureText: String = "",
    val showTimestamps: Boolean = true,
    val confirmDelete: Boolean = true,
    val fontSize: SmsMessageTextSize = SmsMessageTextSize.MEDIUM,
    val autoEmptyBin30Days: Boolean = true,
    val accentColor: String = "Red",
    val oledBlackMode: Boolean = true,
    val glassUiEnabled: Boolean = true,
    val vibrationsEnabled: Boolean = true
)

@Serializable
data class ScheduledSmsItem(
    val id: String,
    val threadId: Long? = null,
    val recipients: List<String>,
    val body: String,
    val scheduledAtMs: Long
)

@Serializable
data class SmsLocalState(
    val pinnedThreadIds: Set<Long> = emptySet(),
    val archivedThreadIds: Set<Long> = emptySet(),
    val binnedThreadIds: Map<Long, Long> = emptyMap(),
    val blockedAddresses: Set<String> = emptySet(),
    val drafts: Map<String, String> = emptyMap(),
    val settings: SmsSettings = SmsSettings(),
    val mutedThreadIds: Set<Long> = emptySet(),
    val lockedThreadIds: Set<Long> = emptySet(),
    val messageReactions: Map<String, List<String>> = emptyMap(),
    val scheduledMessages: List<ScheduledSmsItem> = emptyList()
)

data class SmsUiState(
    val isLoading: Boolean = false,
    val isDefaultSmsApp: Boolean = false,
    val isRoleSmsAvailable: Boolean = true,
    val defaultSmsAttempted: Boolean = false,
    val nonDefaultBannerDismissed: Boolean = false,
    val optionalBannerDismissed: Boolean = false,
    val hasReadContactsPermission: Boolean = false,
    val hasReadPhoneStatePermission: Boolean = false,
    val hasPostNotificationsPermission: Boolean = false,
    val activeFilter: ConversationFilter = ConversationFilter.ALL,
    val searchQuery: String = "",
    val conversations: List<ConversationSummary> = emptyList(),
    val visibleConversations: List<ConversationSummary> = emptyList(),
    val searchMatchedThreadIds: Set<Long> = emptySet(),
    val activeThreadMessages: List<SmsMmsMessage> = emptyList(),
    val activeThreadTitle: String = "",
    val activeThreadSubtitle: String = "",
    val activeThreadPhotoUri: String? = null,
    val composerText: String = "",
    val composerAttachments: List<DraftAttachment> = emptyList(),
    val isSending: Boolean = false,
    val activeSubscriptions: List<SimSubscriptionInfo> = emptyList(),
    val selectedSubscriptionId: Int = -1,
    val contactSuggestions: List<ContactSuggestion> = emptyList(),
    val snackbarMessage: String? = null,
    val showDefaultSmsPromptBanner: Boolean = false,
    val settings: SmsSettings = SmsSettings(),
    val blockedAddresses: Set<String> = emptySet(),
    val archivedCount: Int = 0,
    val binnedCount: Int = 0,
    val messageReactions: Map<String, List<String>> = emptyMap(),
    val scheduledMessages: List<ScheduledSmsItem> = emptyList()
)
