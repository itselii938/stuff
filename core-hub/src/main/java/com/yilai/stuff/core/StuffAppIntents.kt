package com.yilai.stuff.core

import android.content.Intent

/**
 * The doorbell every mini app answers when the assistant wants to hand work over.
 *
 * ShallowFind never writes into another app's storage. It launches that app with one of
 * these intents, the app does the write with its own repository, and whatever it produces
 * lands in front of the user: a draft note in the editor, a filled composer in Messages.
 * Sending is the only action that skips the review, and only when [EXTRA_SEND_NOW] is set,
 * which happens when the user told the assistant to just send it.
 */
object StuffAppIntents {

    const val EXTRA_ACTION = "stuff_action"
    const val EXTRA_TEXT = "stuff_text"
    const val EXTRA_TITLE = "stuff_title"
    const val EXTRA_SEND_NOW = "stuff_send_now"

    const val ACTION_NOTE_CREATE = "note.create"
    const val ACTION_TRANSLATE_TEXT = "translate.text"

    data class NoteDraft(val title: String, val text: String)

    /** A note the assistant wants opened for review, or null when this launch is ordinary. */
    fun readNoteDraft(intent: Intent?): NoteDraft? {
        if (intent?.getStringExtra(EXTRA_ACTION) != ACTION_NOTE_CREATE) return null
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        if (text.isBlank() && title.isBlank()) return null
        return NoteDraft(title = title, text = text)
    }

    /** Text Translate should open with already typed in, or null. */
    fun readTranslateText(intent: Intent?): String? {
        if (intent?.getStringExtra(EXTRA_ACTION) != ACTION_TRANSLATE_TEXT) return null
        return intent.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() }
    }

    /** True when the caller was told to send without waiting for a second tap. */
    fun wantsSendNow(intent: Intent?): Boolean =
        intent?.getBooleanExtra(EXTRA_SEND_NOW, false) == true
}
