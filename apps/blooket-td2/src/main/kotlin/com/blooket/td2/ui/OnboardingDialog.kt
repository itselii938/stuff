package com.blooket.td2.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
fun OnboardingDialog(
    onLaunchTargetSet: () -> Unit,
    onDismiss: () -> Unit
) {
    val animatedBorder = rememberAnimatedCyberpunkBrush(durationMillis = 8000)

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111422)),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 2.dp,
                    brush = animatedBorder,
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "🛡️ TD2 SMART COMPANION",
                            color = Color(0xFF00FFCC),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Autonomous Neuroevolution Pilot",
                            color = Color(0xFFA0AEC0),
                            fontSize = 12.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .background(Color(0xFF22283A), RoundedCornerShape(12.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("✕", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFF22283A), thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                // Steps
                OnboardingStep(
                    stepNum = "1",
                    title = "Sign In to Blooket",
                    description = "Sign in normally with your account in the webview. Google Sign-In and regular passwords work seamlessly.",
                    icon = "🔑"
                )

                Spacer(modifier = Modifier.height(12.dp))

                OnboardingStep(
                    stepNum = "2",
                    title = "Target Game Set Integration",
                    description = "Once signed in, the companion automatically opens your question set, ready for Tower Defense 2.",
                    icon = "🎯"
                )

                Spacer(modifier = Modifier.height(12.dp))

                OnboardingStep(
                    stepNum = "3",
                    title = "Automatic Champion Model Sync",
                    description = "When you choose a map (Sunny Meadow, Abandoned Mine, Crossroads, etc.) and difficulty on Blooket, the companion automatically loads the matching Round 130 Champion!",
                    icon = "🧠"
                )

                Spacer(modifier = Modifier.height(12.dp))

                OnboardingStep(
                    stepNum = "4",
                    title = "HUD vs Autonomous Pilot",
                    description = "Use HUD Mode for non-blocking neon tile overlays, or flip the AUTO switch to let the bot answer questions and play hands-free.",
                    icon = "⚡"
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Action buttons
                Button(
                    onClick = {
                        onLaunchTargetSet()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FFCC)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "🚀 Launch TD2 Game Set",
                        color = Color(0xFF0A0D18),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22283A)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Got It, Let's Play",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingStep(
    stepNum: String,
    title: String,
    description: String,
    icon: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF181C2E), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .background(Color(0xFF00FFCC).copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text(
                text = "$icon $stepNum",
                color = Color(0xFF00FFCC),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                color = Color(0xFFA0AEC0),
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
