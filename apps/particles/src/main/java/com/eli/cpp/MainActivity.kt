package com.eli.cpp

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.eli.cpp.ui.ParticleEngine
import com.eli.cpp.ui.ParticlesScreen
import com.yilai.stuff.core.StuffThemeRoot

open class MainActivity : ComponentActivity(), SensorEventListener, ParticleEngine {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "particles"))
    }


    private lateinit var sensorManager: SensorManager
    private var gravitySensor: Sensor? = null
    private var isMotionEnabled by mutableStateOf(false)
    @Volatile
    private var activeGlSurfaceView: GLSurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        setContent {
            StuffThemeRoot {
                ParticlesScreen(
                    engine = this,
                    motionEnabled = isMotionEnabled,
                    onMotionChange = { enabled ->
                        isMotionEnabled = enabled
                        if (enabled) registerSensor() else unregisterSensor()
                    },
                    onGlSurfaceReady = { glView -> activeGlSurfaceView = glView }
                )
            }
        }
    }

    private fun registerSensor() {
        gravitySensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    private fun unregisterSensor() {
        sensorManager.unregisterListener(this)
        dispatchGravity(0f, 12000f)
    }

    private fun dispatchGravity(x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        val gl = activeGlSurfaceView
        if (gl != null) {
            gl.queueEvent { setGravityNative(x, y) }
        }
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
        dispatchGravity(-event.values[0] * 1200f, event.values[1] * 1200f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun init(count: Int, width: Float, height: Float) = initNative(count, width, height)
    override fun step() = stepNative()
    override fun render() = renderNative()
    override fun resize(width: Int, height: Int) = resizeNative(width, height)
    override fun setParticleCount(count: Int) = setParticleCountNative(count)
    override fun setInteraction(id: Int, x: Float, y: Float, active: Boolean) =
        setInteractionNative(id, x, y, active)
    override fun setCutout(left: Float, top: Float, right: Float, bottom: Float) =
        setCutoutNative(left, top, right, bottom)
    override fun setInteractionType(repulsive: Boolean) = setInteractionTypeNative(repulsive)
    override fun setBackgroundColor(color: Color) =
        setBackgroundColorNative(color.red, color.green, color.blue)
    override fun setParticleColor(color: Color) =
        setParticleColorNative(color.red, color.green, color.blue)
    override fun setQuality(level: Int) = setQualityNative(level)
    override fun setViscosity(viscosity: Float) = setViscosityNative(viscosity)

    private external fun initNative(count: Int, width: Float, height: Float)
    private external fun stepNative()
    private external fun renderNative()
    private external fun resizeNative(width: Int, height: Int)
    private external fun setParticleCountNative(count: Int)
    private external fun setInteractionNative(id: Int, x: Float, y: Float, active: Boolean)
    private external fun setCutoutNative(left: Float, top: Float, right: Float, bottom: Float)
    private external fun setInteractionTypeNative(repulsive: Boolean)
    private external fun setBackgroundColorNative(r: Float, g: Float, b: Float)
    private external fun setParticleColorNative(r: Float, g: Float, b: Float)
    private external fun setQualityNative(level: Int)
    private external fun setGravityNative(x: Float, y: Float)
    private external fun setViscosityNative(viscosity: Float)

    companion object {
        init {
            System.loadLibrary("cpp")
        }
    }
}
