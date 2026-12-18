package com.yilai.minios.boot

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stuff's own PIN entry keypad, shared between the `:boot` login/lock screen and Settings > Profiles
 * (PIN setup and macOS-style Admin padlock unlock). Uses only Material3 theme tokens and zero
 * miniOS/Haze dependencies so it runs safely inside `:boot`.
 */
@Composable
fun StuffPinPad(
    pin: String,
    onPinChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    minLength: Int = 4,
    maxLength: Int = 8,
    error: String? = null,
    showBiometric: Boolean = false,
    onBiometricClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Dot indicators (expands smoothly up to maxLength while staying crisp for 4-6 digits).
        val slots = maxOf(minLength, pin.length).coerceAtMost(maxLength)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(28.dp),
        ) {
            for (i in 0 until slots) {
                val filled = i < pin.length
                Box(
                    modifier = Modifier
                        .size(if (filled) 12.dp else 10.dp)
                        .clip(CircleShape)
                        .background(
                            if (filled) scheme.primary else scheme.surfaceContainerHigh
                        )
                        .border(
                            width = 1.dp,
                            color = if (filled) scheme.primary else scheme.onSurface.copy(alpha = 0.22f),
                            shape = CircleShape,
                        )
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = error.orEmpty(),
            color = scheme.error,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.height(20.dp),
        )
        Spacer(Modifier.height(14.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            rows.forEach { digits ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    digits.forEach { d ->
                        PinDigitKey(
                            digit = d,
                            onClick = {
                                if (pin.length < maxLength) onPinChange(pin + d)
                            }
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                // Bottom-left: Biometric button when available, else Backspace.
                if (showBiometric && onBiometricClick != null) {
                    PinActionKey(
                        contentDescription = "Unlock with biometrics",
                        enabled = true,
                        onClick = onBiometricClick,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                } else {
                    PinActionKey(
                        contentDescription = "Backspace",
                        enabled = pin.isNotEmpty(),
                        onClick = { if (pin.isNotEmpty()) onPinChange(pin.dropLast(1)) },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Backspace,
                            contentDescription = null,
                            tint = if (pin.isNotEmpty()) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                PinDigitKey(
                    digit = "0",
                    onClick = {
                        if (pin.length < maxLength) onPinChange(pin + "0")
                    }
                )

                // Bottom-right: Submit check when length >= minLength, else Backspace if biometric occupies left.
                if (pin.length >= minLength) {
                    PinActionKey(
                        contentDescription = "Confirm PIN",
                        enabled = true,
                        highlighted = true,
                        onClick = { onSubmit(pin) },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                } else if (showBiometric) {
                    PinActionKey(
                        contentDescription = "Backspace",
                        enabled = pin.isNotEmpty(),
                        onClick = { if (pin.isNotEmpty()) onPinChange(pin.dropLast(1)) },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Backspace,
                            contentDescription = null,
                            tint = if (pin.isNotEmpty()) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Box(modifier = Modifier.size(72.dp))
                }
            }
        }
    }
}

@Composable
private fun PinDigitKey(
    digit: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.onSurface.copy(alpha = 0.13f), CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = digit }
    ) {
        Text(
            text = digit,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun PinActionKey(
    contentDescription: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(if (highlighted) scheme.primary else scheme.surfaceContainerLow)
            .border(
                width = 1.dp,
                color = if (highlighted) scheme.primary else scheme.onSurface.copy(alpha = 0.13f),
                shape = CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(4.dp)
    ) {
        content()
    }
}
