package com.eli.phone

import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * Screens incoming calls from numbers that are not in the user's contacts, according to the
 * dialer's "Screen unknown callers" setting (off / silence / block). Held via the system
 * call-screening role; when the role is not held this service is never bound.
 */
class StuffCallScreeningService : CallScreeningService() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "phone"))
    }


    override fun onScreenCall(callDetails: Call.Details) {
        val response = CallResponse.Builder()
        val mode = getSharedPreferences("stuff_phone_settings", MODE_PRIVATE)
            .getString("unknown_caller_screening", "off") ?: "off"
        if (mode != "off" && callDetails.callDirection == Call.Details.DIRECTION_INCOMING) {
            val number = callDetails.handle?.schemeSpecificPart.orEmpty()
            val repo = PhoneRepository(this)
            val known = if (number.isBlank()) {
                true // private/withheld numbers are left alone
            } else if (!repo.hasPermission(android.Manifest.permission.READ_CONTACTS)) {
                true // cannot check contacts; never screen blind
            } else {
                runCatching { repo.lookupCaller(number) != null }.getOrDefault(true)
            }
            if (!known) {
                if (mode == "block") {
                    response.setDisallowCall(true)
                        .setRejectCall(true)
                        .setSkipNotification(true)
                } else {
                    response.setSilenceCall(true)
                }
            }
        }
        respondToCall(callDetails, response.build())
    }
}