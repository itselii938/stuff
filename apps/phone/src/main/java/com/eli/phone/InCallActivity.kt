package com.eli.phone

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import android.telecom.Call
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val InCallBackdrop = Color(0xFF0E0E10)

class InCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // An unanswered call cannot be swiped away. Back is swallowed while ringing, and once
        // the call is connected it only sends the screen to the background so the call keeps
        // running behind the live notification.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (StuffInCallService.callState.value.state == Call.STATE_RINGING) return
                moveTaskToBack(true)
            }
        })
        setContent {
            val state by StuffInCallService.callState.collectAsState()
            var elapsedSec by remember { mutableLongStateOf(0L) }
            var showKeypad by remember { mutableStateOf(false) }
            var dtmfDigits by remember { mutableStateOf("") }
            val haptics = LocalHapticFeedback.current

            LaunchedEffect(state.hasCall, state.state) {
                if (!state.hasCall || state.state == Call.STATE_DISCONNECTED) {
                    delay(650L)
                    finish()
                }
            }

            LaunchedEffect(state.state, state.connectTimeMillis) {
                while ((state.state == Call.STATE_ACTIVE || state.state == Call.STATE_HOLDING) && state.connectTimeMillis > 0L) {
                    elapsedSec = ((System.currentTimeMillis() - state.connectTimeMillis) / 1000L).coerceAtLeast(0L)
                    delay(1000L)
                }
            }

            MaterialTheme(colorScheme = com.yilai.stuff.core.rememberStuffColorScheme(this)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(InCallBackdrop)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        val isRingingOrDialling = state.state == Call.STATE_RINGING ||
                            state.state == Call.STATE_DIALING ||
                            state.state == Call.STATE_CONNECTING
                        val formattedNumber = remember(state.displayNumber) {
                            formatPhoneNumberNice(state.displayNumber)
                        }
                        val statusText = when (state.state) {
                            Call.STATE_RINGING -> "Incoming call"
                            Call.STATE_DIALING -> "Dialling…"
                            Call.STATE_CONNECTING -> "Connecting…"
                            Call.STATE_HOLDING -> "On hold • ${PhoneLogic.formatCallDuration(elapsedSec)}"
                            Call.STATE_ACTIVE -> PhoneLogic.formatCallDuration(elapsedSec)
                            Call.STATE_DISCONNECTED -> "Call ended"
                            else -> "Calling"
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(top = 24.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.08f)
                            ) {
                                Text(
                                    text = statusText,
                                    color = if (state.state == Call.STATE_HOLDING) PhoneAccents.favourite else Color.White.copy(alpha = 0.72f),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }

                            Spacer(Modifier.height(24.dp))

                            PulsingCallerAvatar(
                                displayName = state.callerName.ifBlank { state.displayNumber },
                                photoUri = state.photoUri,
                                pulse = isRingingOrDialling
                            )

                            Spacer(Modifier.height(20.dp))

                            Text(
                                text = state.callerName.ifBlank { formattedNumber.ifBlank { "Unknown" } },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (state.callerName.isNotBlank() && formattedNumber.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = formattedNumber,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }

                        // While ringing there is nothing to mute, hold or dial: keep the slot
                        // so SpaceBetween does not jump, but show no controls.
                        if (state.state == Call.STATE_RINGING) {
                            Spacer(Modifier.height(1.dp))
                        } else AnimatedContent(targetState = showKeypad, label = "incall_controls") { keypadVisible ->
                            if (keypadVisible) {
                                InCallDtmfPanel(
                                    enteredDigits = dtmfDigits,
                                    onDigit = { ch ->
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dtmfDigits += ch
                                        StuffInCallService.activeService?.sendDtmf(ch)
                                    },
                                    onClose = { showKeypad = false }
                                )
                            } else {
                                val inActiveCall = state.state != Call.STATE_RINGING && state.state != Call.STATE_DISCONNECTED
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(18.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        InCallPillButton(
                                            icon = Icons.Default.MicOff,
                                            label = if (state.isMuted) "Unmute" else "Mute",
                                            active = state.isMuted,
                                            enabled = inActiveCall,
                                            onClick = { StuffInCallService.activeService?.toggleMute() }
                                        )
                                        InCallPillButton(
                                            icon = Icons.Default.Dialpad,
                                            label = "Keypad",
                                            active = false,
                                            enabled = inActiveCall,
                                            onClick = { showKeypad = true }
                                        )
                                        InCallPillButton(
                                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                                            label = "Speaker",
                                            active = state.isSpeaker,
                                            enabled = true,
                                            onClick = { StuffInCallService.activeService?.toggleSpeaker() }
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        InCallPillButton(
                                            icon = Icons.Default.Pause,
                                            label = if (state.isOnHold) "Resume" else "Hold",
                                            active = state.isOnHold,
                                            enabled = state.state == Call.STATE_ACTIVE || state.state == Call.STATE_HOLDING,
                                            onClick = { StuffInCallService.activeService?.toggleHold() }
                                        )
                                        if (state.bluetoothAvailable) {
                                            InCallPillButton(
                                                icon = Icons.Default.BluetoothAudio,
                                                label = "Bluetooth",
                                                active = state.isBluetooth,
                                                enabled = true,
                                                onClick = { StuffInCallService.activeService?.toggleBluetooth() }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.state == Call.STATE_RINGING) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(
                                        onClick = { StuffInCallService.activeService?.disconnect() },
                                        shape = CircleShape,
                                        color = PhoneAccents.end,
                                        modifier = Modifier.size(72.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.CallEnd, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(30.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text("Decline", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(
                                        onClick = { StuffInCallService.activeService?.answer() },
                                        shape = CircleShape,
                                        color = PhoneAccents.answer,
                                        modifier = Modifier.size(72.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Call, contentDescription = "Answer", tint = Color.White, modifier = Modifier.size(30.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text("Answer", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                Surface(
                                    onClick = { StuffInCallService.activeService?.disconnect() },
                                    shape = RoundedCornerShape(36.dp),
                                    color = PhoneAccents.end,
                                    modifier = Modifier
                                        .width(180.dp)
                                        .height(64.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Default.CallEnd, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(28.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text("End call", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving to the home screen while it is still ringing must not bury the call.
        if (StuffInCallService.callState.value.state == Call.STATE_RINGING && !isFinishing) {
            runCatching {
                startActivity(
                    Intent(this, InCallActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    }
                )
            }
        }
    }
}

@Composable
private fun PulsingCallerAvatar(
    displayName: String,
    photoUri: String?,
    pulse: Boolean
) {
    val transition = rememberInfiniteTransition(label = "ring_pulse")
    val ringScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulse) 1.24f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val ringAlpha by transition.animateFloat(
        initialValue = if (pulse) 0.45f else 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(132.dp)) {
        if (pulse) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = ringAlpha))
            )
        }
        PhoneContactAvatar(
            displayName = displayName,
            photoUri = photoUri,
            size = 104.dp
        )
    }
}

@Composable
private fun InCallPillButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> Color.White.copy(alpha = 0.05f)
        active -> Color.White
        else -> Color.White.copy(alpha = 0.14f)
    }
    val fg = when {
        !enabled -> Color.White.copy(alpha = 0.3f)
        active -> Color(0xFF121214)
        else -> Color.White
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(6.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = bg,
            modifier = Modifier.size(60.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (enabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun InCallDtmfPanel(
    enteredDigits: String,
    onDigit: (Char) -> Unit,
    onClose: () -> Unit
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#')
    )
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.White.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = enteredDigits.ifEmpty { "Enter digits" },
                    color = if (enteredDigits.isEmpty()) Color.White.copy(alpha = 0.5f) else Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = onClose,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Hide keypad", tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Hide", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { digit ->
                        Surface(
                            onClick = { onDigit(digit) },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = digit.toString(),
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
