package com.eli.sms.ui

object SmsTestTags {
    const val NON_DEFAULT_SMS_BANNER = "non_default_sms_banner"
    const val BTN_SET_DEFAULT_SMS = "btn_set_default_sms"
    const val INBOX_SEARCH_FIELD = "inbox_search_field"
    const val BTN_CLEAR_SEARCH = "btn_clear_search"
    const val CONVERSATION_LIST = "conversation_list"
    const val FAB_NEW_MESSAGE = "fab_new_message"
    const val MULTI_SIM_BADGE = "multi_sim_badge"
    const val FILTER_ALL = "filter_all"
    const val FILTER_UNREAD = "filter_unread"
    const val FILTER_ARCHIVED = "filter_archived"
    const val FILTER_BIN = "filter_bin"

    fun conversationRow(threadId: Long): String = "conversation_row_$threadId"
    fun conversationMenu(threadId: Long): String = "conversation_menu_$threadId"

    const val THREAD_MESSAGE_LIST = "thread_message_list"
    const val COMPOSER_ATTACHMENTS = "composer_attachments"
    const val BTN_SIM_SELECTOR = "btn_sim_selector"
    const val BTN_ATTACH = "btn_attach"
    const val COMPOSER_TEXT_FIELD = "composer_text_field"
    const val BTN_SEND_MESSAGE = "btn_send_message"

    fun retryMessageButton(messageId: Long): String = "btn_retry_msg_$messageId"
    fun removeAttachmentButton(uriString: String): String = "btn_remove_att_${uriString.hashCode()}"

    const val COMPOSE_RECIPIENT_FIELD = "compose_recipient_field"
    const val COMPOSE_RECIPIENT_ERROR = "compose_recipient_error"
    const val COMPOSE_CONTACT_SUGGESTIONS = "compose_contact_suggestions"
}
