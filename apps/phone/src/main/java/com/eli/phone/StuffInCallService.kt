package com.eli.phone

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.net.Uri
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.content.ContextCompat

data class ActiveCallUiState(
    val hasCall: Boolean = false,
    val displayNumber: String = "",
    val callerName: String = "",
    val photoUri: String? = null,
    val state: Int = Call.STATE_NEW,
    val connectTimeMillis: Long = 0L,
    val isMuted: Boolean = false,
    val isSpeaker: Boolean = false,
    val isOnHold: Boolean = false,
    val bluetoothAvailable: Boolean = false,
    val isBluetooth: Boolean = false
)

class StuffInCallService : InCallService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentCall: Call? = null
    private var lastLookupNumber: String? = null

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            publishCall(call)
            if (state == Call.STATE_DISCONNECTED) {
                currentCall = null
            }
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            publishCall(call)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeService = this
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Calls", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
        clearNotification()
        scope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall?.unregisterCallback(callCallback)
        currentCall = call
        lastLookupNumber = null
        call.registerCallback(callCallback)
        publishCall(call)
        runCatching {
            startActivity(
                Intent(this, InCallActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        if (currentCall == null || currentCall === call) {
            currentCall = null
            lastLookupNumber = null
            _callState.value = ActiveCallUiState()
            clearNotification()
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            val btSupported = (audioState.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0
            _callState.value = _callState.value.copy(
                isMuted = audioState.isMuted,
                isSpeaker = audioState.route == CallAudioState.ROUTE_SPEAKER,
                bluetoothAvailable = btSupported,
                isBluetooth = audioState.route == CallAudioState.ROUTE_BLUETOOTH
            )
        }
    }

    private fun publishCall(call: Call) {
        val handle = call.details?.handle?.schemeSpecificPart.orEmpty()
        val rawName = call.details?.callerDisplayName?.takeIf { it.isNotBlank() }.orEmpty()
        // Telecom frequently hands back the bare number as the "display name". Anything without
        // a letter is not a name, and treating it as one blocked the contact lookup.
        val telecomName = if (rawName.any { it.isLetter() }) rawName else ""
        val callState = call.details?.state ?: Call.STATE_NEW
        val previous = _callState.value
        val sameCaller = handle.isNotBlank() && handle == lastLookupNumber

        // A new number must never inherit the previous caller's name or photo. That carry-over
        // is what made an incoming call show the last person who rang.
        _callState.value = previous.copy(
            hasCall = true,
            displayNumber = handle,
            callerName = if (sameCaller) previous.callerName.ifBlank { telecomName } else telecomName,
            photoUri = if (sameCaller) previous.photoUri else null,
            state = callState,
            connectTimeMillis = call.details?.connectTimeMillis ?: 0L,
            isOnHold = callState == Call.STATE_HOLDING
        )

        if (handle.isNotBlank() && !sameCaller) {
            lastLookupNumber = handle
            scope.launch {
                val match = PhoneRepository(applicationContext).lookupCaller(handle)
                if (match != null && lastLookupNumber == handle) {
                    _callState.value = _callState.value.copy(
                        callerName = match.displayName,
                        photoUri = match.photoUri
                    )
                }
                withContext(Dispatchers.Main) { publishNotification() }
            }
        }
        publishNotification()
    }

    fun answer() {
        currentCall?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun disconnect() {
        val call = currentCall ?: return
        if (call.details?.state == Call.STATE_RINGING) {
            call.reject(false, null)
        } else {
            call.disconnect()
        }
    }

    fun toggleHold() {
        val call = currentCall ?: return
        if (call.details?.state == Call.STATE_HOLDING) {
            call.unhold()
        } else {
            call.hold()
        }
    }

    fun toggleMute() {
        val next = !_callState.value.isMuted
        setMuted(next)
        _callState.value = _callState.value.copy(isMuted = next)
    }

    @Suppress("DEPRECATION")
    fun toggleSpeaker() {
        val next = !_callState.value.isSpeaker
        setAudioRoute(if (next) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE)
        _callState.value = _callState.value.copy(isSpeaker = next, isBluetooth = false)
    }

    @Suppress("DEPRECATION")
    fun toggleBluetooth() {
        val next = !_callState.value.isBluetooth
        setAudioRoute(if (next) CallAudioState.ROUTE_BLUETOOTH else CallAudioState.ROUTE_EARPIECE)
        _callState.value = _callState.value.copy(isBluetooth = next, isSpeaker = false)
    }

    fun sendDtmf(digit: Char) {
        val call = currentCall ?: return
        call.playDtmfTone(digit)
        call.stopDtmfTone()
    }

    /**
     * Ongoing call notification. Tapping returns to the call screen, and the single action
     * answers, declines or hangs up without opening anything.
     */
    private fun publishNotification() {
        val state = _callState.value
        if (!state.hasCall || state.state == Call.STATE_DISCONNECTED) {
            clearNotification()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val ringing = state.state == Call.STATE_RINGING
        val title = state.callerName.ifBlank {
            formatPhoneNumberNice(state.displayNumber).ifBlank { "Unknown caller" }
        }
        val body = when (state.state) {
            Call.STATE_RINGING -> "Incoming call"
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "Dialling"
            Call.STATE_HOLDING -> "On hold"
            Call.STATE_ACTIVE -> "Ongoing call"
            else -> "Call"
        }

        val open = PendingIntent.getActivity(
            this,
            40,
            Intent(this, InCallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val endIntent = PendingIntent.getBroadcast(
            this,
            41,
            Intent(this, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_END },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val answerIntent = PendingIntent.getBroadcast(
            this,
            42,
            Intent(this, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_ANSWER },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteIntent = PendingIntent.getBroadcast(
            this,
            43,
            Intent(this, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val speakerIntent = PendingIntent.getBroadcast(
            this,
            44,
            Intent(this, CallActionReceiver::class.java).apply { action = CallActionReceiver.ACTION_TOGGLE_SPEAKER },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val personIcon = buildCallerIcon(title, state.photoUri)
        val caller = Person.Builder()
            .setName(title)
            .setIcon(personIcon)
            .setImportant(true)
            .build()

        val callStyle = if (ringing) {
            Notification.CallStyle.forIncomingCall(caller, endIntent, answerIntent)
        } else {
            Notification.CallStyle.forOngoingCall(caller, endIntent)
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setFullScreenIntent(open, ringing)
            .setOngoing(true)
            .setOnlyAlertOnce(!ringing)
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(callStyle)

        if (state.state == Call.STATE_ACTIVE && state.connectTimeMillis > 0L) {
            builder.setUsesChronometer(true)
            builder.setWhen(state.connectTimeMillis)
            builder.setShowWhen(true)
        }

        if (!ringing) {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_lock_silent_mode),
                    if (state.isMuted) "Unmute" else "Mute",
                    muteIntent
                ).build()
            )
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_lock_silent_mode_off),
                    if (state.isSpeaker) "Earpiece" else "Speaker",
                    speakerIntent
                ).build()
            )
        }
        runCatching { nm.notify(NOTIFICATION_ID, builder.build()) }
    }

    private fun buildCallerIcon(name: String, photoUri: String?): Icon {
        if (!photoUri.isNullOrBlank()) {
            val bmp = runCatching {
                contentResolver.openInputStream(Uri.parse(photoUri))?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (bmp != null) return Icon.createWithBitmap(bmp)
        }
        // Fallback crisp monogram avatar
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF334155.toInt() }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bgPaint)
        val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 56f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val baseline = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initial, size / 2f, baseline, textPaint)
        return Icon.createWithBitmap(bmp)
    }

    private fun clearNotification() {
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }

    companion object {
        const val CHANNEL_ID = "stuff_calls"
        const val NOTIFICATION_ID = 4201

        @Volatile
        var activeService: StuffInCallService? = null
            private set

        private val _callState = MutableStateFlow(ActiveCallUiState())
        val callState: StateFlow<ActiveCallUiState> = _callState.asStateFlow()
    }
}
