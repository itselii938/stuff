package com.eli.clock.ui.alarm

import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.clock.logic.AlarmNotificationIds
import com.eli.clock.logic.AlarmScheduler
import com.eli.clock.ui.theme.ClockTheme
import com.yilai.stuff.core.StuffChromeSuppression
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.seconds

class AlarmActivity : ComponentActivity(), SensorEventListener {
    private var ringtone: Ringtone? = null
    private lateinit var scheduler: AlarmScheduler

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var shakeCount = mutableStateOf(0)
    private var lastShakeTimeMs = 0L
    private val SHAKE_THRESHOLD = 12f
    private val SHAKE_DEBOUNCE_MS = 200L
    private val REQUIRED_SHAKES = 30
    private var shellChromeHeld = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // An alarm reaches the user past a locked session, so it is an exempt screen. The shell
        // keeps its handle, shade, island, and banners out of the alarm for the same reason.
        StuffChromeSuppression.show()
        shellChromeHeld = true

        scheduler = AlarmScheduler(this)
        val alarmId = intent.getIntExtra("ALARM_ID", -1)
        val label = intent.getStringExtra("ALARM_LABEL") ?: "Alarm"
        val challengeType = intent.getStringExtra("CHALLENGE_TYPE") ?: "NONE"
        val snoozeDuration = intent.getIntExtra("SNOOZE_DURATION", 5)
        val isTimer = intent.getBooleanExtra("IS_TIMER", false)

        // This screen serves an alarm and a timer, and they post under different ids. Cancel the
        // one that is actually ringing: the timer id here was killing a live countdown while the
        // alarm's own notification stayed in the shade.
        val ringingNotificationId = AlarmNotificationIds.cancelTarget(
            isTimer = isTimer,
            alarmId = alarmId,
            timerId = AlarmNotificationIds.TIMER_NOTIFICATION_ID
        )

        // Play alarm sound
        val notification: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ringtone = RingtoneManager.getRingtone(applicationContext, notification)
        ringtone?.play()

        if (challengeType == "SHAKE") {
            sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
            accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        }

        val prefs = getSharedPreferences("clock_prefs", MODE_PRIVATE)
        val isOledMode = prefs.getBoolean("oled_mode", true)

        setContent {
            ClockTheme(isOledMode = isOledMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    AlarmTriggerScreen(
                        label = label,
                        challengeType = challengeType,
                        isTimer = isTimer,
                        onStop = {
                            ringtone?.stop()
                            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            notificationManager.cancel(ringingNotificationId)
                            finish()
                        },
                        onSnooze = {
                            ringtone?.stop()
                            // Snooze leaves the alarm's notification posted until it is tapped or
                            // swiped, which reads as an alarm still ringing. Clear it here too.
                            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            notificationManager.cancel(ringingNotificationId)
                            scheduler.snooze(alarmId, label, challengeType, snoozeDuration)
                            finish()
                        },
                        shakeProgress = if (challengeType == "SHAKE") (shakeCount.value.toFloat() / REQUIRED_SHAKES).coerceIn(0f, 1f) else 0f
                    )
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]

            val gForce = sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH
            val now = System.currentTimeMillis()
            if (gForce > SHAKE_THRESHOLD && now - lastShakeTimeMs >= SHAKE_DEBOUNCE_MS) {
                lastShakeTimeMs = now
                shakeCount.value++
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        super.onDestroy()
        ringtone?.stop()
        sensorManager?.unregisterListener(this)
        if (shellChromeHeld) {
            shellChromeHeld = false
            StuffChromeSuppression.hide()
        }
    }
}

@Composable
fun AlarmTriggerScreen(
    label: String,
    challengeType: String,
    isTimer: Boolean = false,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
    shakeProgress: Float = 0f
) {
    var currentTime by remember { mutableStateOf(Calendar.getInstance().time) }
    val timeFormat = SimpleDateFormat("HH:mm", Locale.UK)

    // Math Challenge State
    val mathProblem = remember {
        val a = (10..50).random()
        val b = (10..50).random()
        "$a + $b" to (a + b)
    }
    var mathInput by remember { mutableStateOf("") }
    var isMathError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = Calendar.getInstance().time
            kotlinx.coroutines.delay(1.seconds)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = timeFormat.format(currentTime),
            fontSize = 80.sp,
            style = MaterialTheme.typography.displayLarge
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = label,
            fontSize = 24.sp,
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(48.dp))

        when (challengeType) {
            "MATH" -> {
                Text("Solve to stop:", style = MaterialTheme.typography.titleLarge)
                Text(mathProblem.first, style = MaterialTheme.typography.displayMedium)
                OutlinedTextField(
                    value = mathInput,
                    onValueChange = { mathInput = it; isMathError = false },
                    label = { Text("Answer") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = isMathError
                )
            }
            "SHAKE" -> {
                Text("Shake to wake up!", style = MaterialTheme.typography.titleLarge)
                LinearProgressIndicator(
                    progress = { shakeProgress },
                    modifier = Modifier.fillMaxWidth().height(12.dp),
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }

        Spacer(modifier = Modifier.height(64.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!isTimer) {
                Button(
                    onClick = onSnooze,
                    modifier = Modifier.weight(1f).height(64.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text("SNOOZE")
                }
            }
            Button(
                onClick = {
                    when (challengeType) {
                        "MATH" -> {
                            if (mathInput.toIntOrNull() == mathProblem.second) onStop()
                            else isMathError = true
                        }
                        "SHAKE" -> {
                            if (shakeProgress >= 1f) onStop()
                        }
                        else -> onStop()
                    }
                },
                modifier = Modifier.weight(1f).height(64.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("STOP")
            }
        }
    }
}
