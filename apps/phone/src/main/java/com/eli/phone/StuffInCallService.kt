package com.eli.phone

import android.content.Intent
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
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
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
        if (currentCall === call) {
            currentCall = null
            lastLookupNumber = null
            _callState.value = ActiveCallUiState()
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
        val callerDisplayName = call.details?.callerDisplayName?.takeIf { it.isNotBlank() }.orEmpty()
        val callState = call.details?.state ?: Call.STATE_NEW
        val existingName = _callState.value.callerName
        val existingPhoto = _callState.value.photoUri

        _callState.value = _callState.value.copy(
            hasCall = true,
            displayNumber = handle,
            callerName = if (callerDisplayName.isNotEmpty()) callerDisplayName else existingName,
            photoUri = existingPhoto,
            state = callState,
            connectTimeMillis = call.details?.connectTimeMillis ?: 0L,
            isOnHold = callState == Call.STATE_HOLDING
        )

        if (handle.isNotBlank() && handle != lastLookupNumber) {
            lastLookupNumber = handle
            scope.launch {
                val match = PhoneRepository(applicationContext).lookupCaller(handle)
                if (match != null && lastLookupNumber == handle) {
                    _callState.value = _callState.value.copy(
                        callerName = _callState.value.callerName.ifBlank { match.displayName },
                        photoUri = match.photoUri ?: _callState.value.photoUri
                    )
                }
            }
        }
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

    companion object {
        @Volatile
        var activeService: StuffInCallService? = null
            private set

        private val _callState = MutableStateFlow(ActiveCallUiState())
        val callState: StateFlow<ActiveCallUiState> = _callState.asStateFlow()
    }
}
