package com.eli.cpp

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

open class MainActivity : ComponentActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var gravitySensor: Sensor? = null
    private var isMotionEnabled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: 
                        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        setContent {
            MaterialTheme(
                colorScheme = com.yilai.stuff.core.rememberStuffColorScheme()
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ParticleSimulationScreen()
                }
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun ParticleSimulationScreen() {
        var showSettings by remember { mutableStateOf(false) }
        var particleCount by remember { mutableStateOf("1000") }
        var isRepulsive by remember { mutableStateOf(true) }
        var quality by remember { mutableStateOf("Medium") }
        var bgColor by remember { mutableStateOf(Color.Black) }
        var pColor by remember { mutableStateOf(Color(0xFF3380FF)) }
        var viscosity by remember { mutableStateOf(250f) }
        var glSurfaceView by remember { mutableStateOf<GLSurfaceView?>(null) }

        Box(modifier = Modifier.fillMaxSize()) {
            // OpenGL View
            AndroidView(
                factory = { context ->
                    GLSurfaceView(context).apply {
                        glSurfaceView = this
                        setEGLContextClientVersion(3)
                        val syncCutout = {
                            val rect = rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull()
                            val loc = IntArray(2)
                            getLocationOnScreen(loc)
                            val ox = loc[0].toFloat()
                            val oy = loc[1].toFloat()
                            queueEvent {
                                if (rect != null) {
                                    setCutoutNative(
                                        rect.left.toFloat() - ox,
                                        rect.top.toFloat() - oy,
                                        rect.right.toFloat() - ox,
                                        rect.bottom.toFloat() - oy
                                    )
                                } else {
                                    setCutoutNative(0f, 0f, 0f, 0f)
                                }
                            }
                        }
                        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncCutout() }
                        setOnApplyWindowInsetsListener { _, insets ->
                            val rect = insets.displayCutout?.boundingRects?.firstOrNull()
                            val loc = IntArray(2)
                            getLocationOnScreen(loc)
                            val ox = loc[0].toFloat()
                            val oy = loc[1].toFloat()
                            queueEvent {
                                if (rect != null) {
                                    setCutoutNative(
                                        rect.left.toFloat() - ox,
                                        rect.top.toFloat() - oy,
                                        rect.right.toFloat() - ox,
                                        rect.bottom.toFloat() - oy
                                    )
                                } else {
                                    setCutoutNative(0f, 0f, 0f, 0f)
                                }
                            }
                            insets
                        }
                        setRenderer(object : GLSurfaceView.Renderer {
                            private var initialized = false
                            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                                setBackgroundColorNative(bgColor.red, bgColor.green, bgColor.blue)
                                setParticleColorNative(pColor.red, pColor.green, pColor.blue)
                            }
                            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                                if (!initialized) {
                                    initNative((particleCount.toIntOrNull() ?: 1000).coerceIn(10, 20000), width.toFloat(), height.toFloat())
                                    initialized = true
                                } else {
                                    resizeNative(width, height)
                                }
                                post { syncCutout() }
                            }
                            override fun onDrawFrame(gl: GL10?) {
                                stepNative()
                                renderNative()
                            }
                        })
                        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInteropFilter { event ->
                        val action = event.actionMasked
                        val pointerIndex = event.actionIndex
                        val pointerId = event.getPointerId(pointerIndex)

                        when (action) {
                            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                                setInteractionNative(pointerId, event.getX(pointerIndex), event.getY(pointerIndex), true)
                            }
                            MotionEvent.ACTION_MOVE -> {
                                for (i in 0 until event.pointerCount) {
                                    val id = event.getPointerId(i)
                                    setInteractionNative(id, event.getX(i), event.getY(i), true)
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                                setInteractionNative(pointerId, event.getX(pointerIndex), event.getY(pointerIndex), false)
                            }
                        }
                        true
                    }
            )

            // UI Overlay
            com.yilai.stuff.core.StuffGlassIconButton(
                icon = Icons.Default.Menu,
                contentDescription = "Settings",
                onClick = { showSettings = true },
                size = 48.dp,
                iconSize = 24.dp,
                tint = Color.White,
                variant = com.yilai.stuff.core.StuffGlassVariant.CLEAR,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 16.dp)
            )

            if (showSettings) {
                SettingsDialog(
                    onClose = { showSettings = false },
                    particleCount = particleCount,
                    onParticleCountChange = {
                        particleCount = it.filter { ch -> ch.isDigit() }.take(5)
                        val count = particleCount.toIntOrNull()?.coerceIn(10, 20000) ?: return@SettingsDialog
                        glSurfaceView?.queueEvent { setParticleCountNative(count) }
                    },
                    isRepulsive = isRepulsive,
                    onInteractionTypeChange = {
                        isRepulsive = it
                        glSurfaceView?.queueEvent { setInteractionTypeNative(it) }
                    },
                    isMotionEnabled = isMotionEnabled,
                    onMotionToggle = {
                        isMotionEnabled = it
                        if (it) registerSensor() else unregisterSensor()
                    },
                    quality = quality,
                    onQualityChange = {
                        quality = it
                        val steps = when (it) {
                            "Extra Low" -> 1
                            "Medium" -> 4
                            "High" -> 8
                            "Ultra" -> 32
                            else -> 4
                        }
                        glSurfaceView?.queueEvent { setQualityNative(steps) }
                    },
                    viscosity = viscosity,
                    onViscosityChange = {
                        viscosity = it
                        glSurfaceView?.queueEvent { setViscosityNative(it) }
                    },
                    particleColor = pColor,
                    onParticleColorChange = {
                        pColor = it
                        glSurfaceView?.queueEvent { setParticleColorNative(it.red, it.green, it.blue) }
                    },
                    backgroundColor = bgColor,
                    onBackgroundColorChange = {
                        bgColor = it
                        glSurfaceView?.queueEvent { setBackgroundColorNative(it.red, it.green, it.blue) }
                    }
                )
            }
        }
    }

    @Composable
    fun SettingsDialog(
        onClose: () -> Unit,
        particleCount: String,
        onParticleCountChange: (String) -> Unit,
        isRepulsive: Boolean,
        onInteractionTypeChange: (Boolean) -> Unit,
        isMotionEnabled: Boolean,
        onMotionToggle: (Boolean) -> Unit,
        quality: String,
        onQualityChange: (String) -> Unit,
        viscosity: Float,
        onViscosityChange: (Float) -> Unit,
        particleColor: Color,
        onParticleColorChange: (Color) -> Unit,
        backgroundColor: Color,
        onBackgroundColorChange: (Color) -> Unit
    ) {
        BackHandler { onClose() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose
                ),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .width(360.dp)
                    .padding(24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF21A1A1A))
            ) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text("Simulation Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(16.dp))

                    Text("Presets", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PresetButton("Water", Modifier.weight(1f)) {
                            onParticleCountChange("2000")
                            onViscosityChange(250f)
                            onParticleColorChange(Color(0xFF3380FF))
                        }
                        PresetButton("Lava", Modifier.weight(1f)) {
                            onParticleCountChange("800")
                            onViscosityChange(1500f)
                            onParticleColorChange(Color(0xFFFF4500))
                        }
                        PresetButton("Void", Modifier.weight(1f)) {
                            onParticleCountChange("5000")
                            onViscosityChange(50f)
                            onParticleColorChange(Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text("Particle Count", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    OutlinedTextField(
                        value = particleCount,
                        onValueChange = onParticleCountChange,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.5f)
                        )
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Text("Viscosity", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    Slider(
                        value = viscosity,
                        onValueChange = onViscosityChange,
                        valueRange = 0f..2000f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Text("Particle Colour", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorOption(Color(0xFF3380FF), particleColor == Color(0xFF3380FF)) { onParticleColorChange(Color(0xFF3380FF)) }
                        ColorOption(Color(0xFFFF4500), particleColor == Color(0xFFFF4500)) { onParticleColorChange(Color(0xFFFF4500)) }
                        ColorOption(Color(0xFF32CD32), particleColor == Color(0xFF32CD32)) { onParticleColorChange(Color(0xFF32CD32)) }
                        ColorOption(Color.White, particleColor == Color.White) { onParticleColorChange(Color.White) }
                        ColorOption(Color.Magenta, particleColor == Color.Magenta) { onParticleColorChange(Color.Magenta) }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text("Background Colour", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorOption(Color.Black, backgroundColor == Color.Black) { onBackgroundColorChange(Color.Black) }
                        ColorOption(Color(0xFF001A33), backgroundColor == Color(0xFF001A33)) { onBackgroundColorChange(Color(0xFF001A33)) }
                        ColorOption(Color(0xFF333333), backgroundColor == Color(0xFF333333)) { onBackgroundColorChange(Color(0xFF333333)) }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text("Touch Mode", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QualityButton("Repel", isRepulsive, Modifier.weight(1f)) { onInteractionTypeChange(true) }
                        QualityButton("Attract", !isRepulsive, Modifier.weight(1f)) { onInteractionTypeChange(false) }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text("Quality", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QualityButton("Low", quality == "Extra Low", Modifier.weight(1f)) { onQualityChange("Extra Low") }
                        QualityButton("Med", quality == "Medium", Modifier.weight(1f)) { onQualityChange("Medium") }
                        QualityButton("High", quality == "High", Modifier.weight(1f)) { onQualityChange("High") }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Motion Controls", modifier = Modifier.weight(1f), color = Color.White, fontSize = 18.sp)
                        Switch(checked = isMotionEnabled, onCheckedChange = onMotionToggle)
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Close", fontSize = 16.sp)
                    }
                }
            }
        }
    }

    @Composable
    fun ColorOption(color: Color, selected: Boolean, onClick: () -> Unit) {
        Surface(
            modifier = Modifier
                .size(40.dp)
                .background(Color.Transparent),
            shape = RoundedCornerShape(20.dp),
            color = color,
            border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, Color.White) else null,
            onClick = onClick
        ) {}
    }

    @Composable
    fun QualityButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (selected) Color.White.copy(alpha = 0.1f) else Color.Transparent
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.3f))
        ) {
            Text(text, fontSize = 12.sp, color = Color.White)
        }
    }

    @Composable
    fun PresetButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            contentPadding = PaddingValues(0.dp)
        ) {
            Text(text, fontSize = 12.sp, color = Color.White)
        }
    }

    private fun registerSensor() {
        gravitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    private fun unregisterSensor() {
        sensorManager.unregisterListener(this)
        setGravityNative(0f, 12000f)
    }

    override fun onResume() {
        super.onResume()
        if (isMotionEnabled) registerSensor()
    }

    override fun onPause() {
        super.onPause()
        unregisterSensor()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!isMotionEnabled || event == null) return
        val x = -event.values[0]
        val y = event.values[1]
        setGravityNative(x * 1200f, y * 1200f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    external fun initNative(count: Int, width: Float, height: Float)
    external fun stepNative()
    external fun renderNative()
    external fun resizeNative(width: Int, height: Int)
    external fun setParticleCountNative(count: Int)
    external fun setInteractionNative(id: Int, x: Float, y: Float, active: Boolean)
    external fun setCutoutNative(left: Float, top: Float, right: Float, bottom: Float)
    external fun setInteractionTypeNative(repulsive: Boolean)
    external fun setBackgroundColorNative(r: Float, g: Float, b: Float)
    external fun setParticleColorNative(r: Float, g: Float, b: Float)
    external fun setQualityNative(level: Int)
    external fun setGravityNative(x: Float, y: Float)
    external fun setViscosityNative(viscosity: Float)

    companion object {
        init {
            System.loadLibrary("cpp")
        }
    }
}
