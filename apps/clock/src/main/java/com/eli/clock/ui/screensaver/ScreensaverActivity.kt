package com.eli.clock.ui.screensaver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.eli.clock.ui.theme.ClockTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.random.Random
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate

class ScreensaverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        // Keep screen on
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            ClockTheme(isOledMode = true) {
                Surface(
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                    color = Color.Black
                ) {
                    OledScreensaver(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
fun OledScreensaver(onClose: () -> Unit) {
    var currentTime by remember { mutableStateOf(Calendar.getInstance()) }
    var position by remember { mutableStateOf(IntOffset(0, 0)) }
    var visible by remember { mutableStateOf(true) }
    
    val timeFormat = SimpleDateFormat("HH:mm", Locale.UK)
    
    LaunchedEffect(Unit) {
        while (true) {
            val now = Calendar.getInstance()
            if (now.get(Calendar.MINUTE) != currentTime.get(Calendar.MINUTE)) {
                // Minute changed, reposition
                visible = false
                delay(1000) // Fade out duration
                currentTime = now
                visible = true
            }
            delay(1000)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
    ) {
        val maxWidth = constraints.maxWidth
        val maxHeight = constraints.maxHeight
        
        LaunchedEffect(currentTime) {
            // Update position when time changes (every minute)
            val randomX = Random.nextInt(0, (maxWidth * 0.4f).toInt().coerceAtLeast(1))
            val randomY = Random.nextInt(0, (maxHeight * 0.6f).toInt().coerceAtLeast(1))
            position = IntOffset(randomX, randomY)
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(com.yilai.stuff.core.StuffMotion.spec(900)),
            exit = fadeOut(com.yilai.stuff.core.StuffMotion.spec(900)),
            modifier = Modifier.offset { position }
        ) {
            var useAnalogue by remember { mutableStateOf(false) }
            
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { useAnalogue = !useAnalogue }
            ) {
                if (useAnalogue) {
                    AnalogueClock(currentTime)
                } else {
                    Text(
                        text = timeFormat.format(currentTime.time),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 120.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = SimpleDateFormat("EEEE, d MMMM", Locale.UK).format(currentTime.time),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }
        }
    }
}

@Composable
fun AnalogueClock(time: Calendar) {
    val hour = time.get(Calendar.HOUR)
    val minute = time.get(Calendar.MINUTE)

    Canvas(modifier = Modifier.size(250.dp)) {
        val center = Offset(size.width / 2, size.height / 2)
        val radius = size.width / 2

        // Clock face
        drawCircle(
            color = Color.White.copy(alpha = 0.1f),
            radius = radius,
            center = center
        )

        // Hour hand
        rotate(degrees = (hour + minute / 60f) * 30f, pivot = center) {
            drawLine(
                color = Color.White.copy(alpha = 0.7f),
                start = center,
                end = Offset(center.x, center.y - radius * 0.5f),
                strokeWidth = 8.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }

        // Minute hand
        rotate(degrees = minute * 6.0f, pivot = center) {
            drawLine(
                color = Color.White.copy(alpha = 0.7f),
                start = center,
                end = Offset(center.x, center.y - radius * 0.8f),
                strokeWidth = 4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}
