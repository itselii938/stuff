package com.eli.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles the answer, decline and hang up actions on the live call notification. The in-call
 * service is bound by telecom and cannot be started with an intent, so the actions come in here.
 */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val service = StuffInCallService.activeService ?: return
        when (intent.action) {
            ACTION_ANSWER -> service.answer()
            ACTION_END -> service.disconnect()
            ACTION_TOGGLE_MUTE -> service.toggleMute()
            ACTION_TOGGLE_SPEAKER -> service.toggleSpeaker()
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.eli.phone.ACTION_ANSWER"
        const val ACTION_END = "com.eli.phone.ACTION_END"
        const val ACTION_TOGGLE_MUTE = "com.eli.phone.ACTION_TOGGLE_MUTE"
        const val ACTION_TOGGLE_SPEAKER = "com.eli.phone.ACTION_TOGGLE_SPEAKER"
    }
}