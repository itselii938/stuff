package com.eli.cpp.ui

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@Composable
fun ParticlesScreen(
    engine: ParticleEngine,
    motionEnabled: Boolean,
    onMotionChange: (Boolean) -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }
    var particleCount by remember { mutableStateOf("1000") }
    var isRepulsive by remember { mutableStateOf(true) }
    var quality by remember { mutableStateOf("Medium") }
    var bgColor by remember { mutableStateOf(Color.Black) }
    var pColor by remember { mutableStateOf(ParticlePalette.Blue) }
    var viscosity by remember { mutableStateOf(250f) }
    var glSurfaceView by remember { mutableStateOf<GLSurfaceView?>(null) }

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = "Particles",
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    StuffGlassIconButton(
                        icon = Icons.Rounded.Tune,
                        contentDescription = "Simulation settings",
                        onClick = { showSettings = true }
                    )
                }
            )
        }
    ) { sourceModifier ->
        AndroidView(
            modifier = sourceModifier
                .fillMaxSize()
                .pointerInteropFilter { event ->
                    val action = event.actionMasked
                    val pointerIndex = event.actionIndex
                    val pointerId = event.getPointerId(pointerIndex)
                    when (action) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                            engine.setInteraction(pointerId, event.getX(pointerIndex), event.getY(pointerIndex), true)
                        MotionEvent.ACTION_MOVE -> {
                            for (i in 0 until event.pointerCount) {
                                engine.setInteraction(event.getPointerId(i), event.getX(i), event.getY(i), true)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL ->
                            engine.setInteraction(pointerId, event.getX(pointerIndex), event.getY(pointerIndex), false)
                    }
                    true
                },
            factory = { context ->
                GLSurfaceView(context).apply {
                    glSurfaceView = this
                    setEGLContextClientVersion(3)

                    fun syncCutout(rect: android.graphics.Rect?) {
                        val loc = IntArray(2)
                        getLocationOnScreen(loc)
                        val ox = loc[0].toFloat()
                        val oy = loc[1].toFloat()
                        queueEvent {
                            if (rect != null) {
                                engine.setCutout(
                                    rect.left.toFloat() - ox,
                                    rect.top.toFloat() - oy,
                                    rect.right.toFloat() - ox,
                                    rect.bottom.toFloat() - oy
                                )
                            } else {
                                engine.setCutout(0f, 0f, 0f, 0f)
                            }
                        }
                    }

                    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        syncCutout(rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull())
                    }
                    setOnApplyWindowInsetsListener { _, insets ->
                        syncCutout(insets.displayCutout?.boundingRects?.firstOrNull())
                        insets
                    }
                    setRenderer(object : GLSurfaceView.Renderer {
                        private var initialized = false
                        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                            engine.setBackgroundColor(bgColor)
                            engine.setParticleColor(pColor)
                        }

                        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                            if (!initialized) {
                                engine.init((particleCount.toIntOrNull() ?: 1000).coerceIn(10, 20000), width.toFloat(), height.toFloat())
                                initialized = true
                            } else {
                                engine.resize(width, height)
                            }
                            post { syncCutout(rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull()) }
                        }

                        override fun onDrawFrame(gl: GL10?) {
                            engine.step()
                            engine.render()
                        }
                    })
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            }
        )
    }

    if (showSettings) {
        ParticleSettingsSheet(
            particleCount = particleCount,
            onParticleCountChange = {
                particleCount = it.filter { ch -> ch.isDigit() }.take(5)
                val count = particleCount.toIntOrNull()?.coerceIn(10, 20000) ?: return@ParticleSettingsSheet
                glSurfaceView?.queueEvent { engine.setParticleCount(count) }
            },
            isRepulsive = isRepulsive,
            onInteractionTypeChange = {
                isRepulsive = it
                glSurfaceView?.queueEvent { engine.setInteractionType(it) }
            },
            motionEnabled = motionEnabled,
            onMotionChange = onMotionChange,
            quality = quality,
            onQualityChange = {
                quality = it
                glSurfaceView?.queueEvent { engine.setQuality(qualitySteps(it)) }
            },
            viscosity = viscosity,
            onViscosityChange = {
                viscosity = it
                glSurfaceView?.queueEvent { engine.setViscosity(it) }
            },
            particleColor = pColor,
            onParticleColorChange = {
                pColor = it
                glSurfaceView?.queueEvent { engine.setParticleColor(it) }
            },
            backgroundColor = bgColor,
            onBackgroundColorChange = {
                bgColor = it
                glSurfaceView?.queueEvent { engine.setBackgroundColor(it) }
            },
            onClose = { showSettings = false }
        )
    }
}

private fun qualitySteps(quality: String): Int = when (quality) {
    "Extra Low" -> 1
    "Medium" -> 4
    "High" -> 8
    "Ultra" -> 32
    else -> 4
}

@Composable
private fun ParticleSettingsSheet(
    particleCount: String,
    onParticleCountChange: (String) -> Unit,
    isRepulsive: Boolean,
    onInteractionTypeChange: (Boolean) -> Unit,
    motionEnabled: Boolean,
    onMotionChange: (Boolean) -> Unit,
    quality: String,
    onQualityChange: (String) -> Unit,
    viscosity: Float,
    onViscosityChange: (Float) -> Unit,
    particleColor: Color,
    onParticleColorChange: (Color) -> Unit,
    backgroundColor: Color,
    onBackgroundColorChange: (Color) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        StuffLiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = StuffRadii.largeShape,
            variant = StuffGlassVariant.SHEET
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(StuffSpace.gutter),
                verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
            ) {
                Text(
                    text = "Simulation",
                    style = StuffType.title,
                    color = MaterialTheme.colorScheme.onSurface
                )

                SectionLabel("Presets")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    ChoicePill(text = "Water", selected = false, modifier = Modifier.weight(1f)) {
                        onParticleCountChange("2000")
                        onViscosityChange(250f)
                        onParticleColorChange(ParticlePalette.Blue)
                    }
                    ChoicePill(text = "Lava", selected = false, modifier = Modifier.weight(1f)) {
                        onParticleCountChange("800")
                        onViscosityChange(1500f)
                        onParticleColorChange(ParticlePalette.Orange)
                    }
                    ChoicePill(text = "Void", selected = false, modifier = Modifier.weight(1f)) {
                        onParticleCountChange("5000")
                        onViscosityChange(50f)
                        onParticleColorChange(ParticlePalette.White)
                    }
                }

                SectionLabel("Particle count")
                OutlinedTextField(
                    value = particleCount,
                    onValueChange = onParticleCountChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = StuffRadii.smallShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                SectionLabel("Viscosity")
                Slider(
                    value = viscosity,
                    onValueChange = onViscosityChange,
                    valueRange = 0f..2000f
                )

                SectionLabel("Particle colour")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    ParticlePalette.particleColors.forEach { (label, color) ->
                        ColorDot(color = color, label = label, selected = particleColor == color) {
                            onParticleColorChange(color)
                        }
                    }
                }

                SectionLabel("Background")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    ParticlePalette.backgroundColors.forEach { (label, color) ->
                        ColorDot(color = color, label = label, selected = backgroundColor == color) {
                            onBackgroundColorChange(color)
                        }
                    }
                }

                SectionLabel("Touch mode")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    ChoicePill(text = "Repel", selected = isRepulsive, modifier = Modifier.weight(1f)) { onInteractionTypeChange(true) }
                    ChoicePill(text = "Attract", selected = !isRepulsive, modifier = Modifier.weight(1f)) { onInteractionTypeChange(false) }
                }

                SectionLabel("Quality")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                    ChoicePill(text = "Low", selected = quality == "Extra Low", modifier = Modifier.weight(1f)) { onQualityChange("Extra Low") }
                    ChoicePill(text = "Medium", selected = quality == "Medium", modifier = Modifier.weight(1f)) { onQualityChange("Medium") }
                    ChoicePill(text = "High", selected = quality == "High", modifier = Modifier.weight(1f)) { onQualityChange("High") }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tilt gravity",
                        style = StuffType.body,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = motionEnabled, onCheckedChange = onMotionChange)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = StuffType.secondary,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ChoicePill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.13f)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = StuffRadii.pillShape,
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
            contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, border)
    ) {
        Text(text = text, style = StuffType.secondary, maxLines = 1)
    }
}

@Composable
private fun ColorDot(color: Color, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = 2.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.13f),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
    )
}
