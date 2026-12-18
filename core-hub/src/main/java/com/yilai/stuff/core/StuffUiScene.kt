package com.yilai.stuff.core

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One light-castable surface in the traced scene. Coordinates are normalised to the root
 * (0..1, y down), matching AGSL fragment coordinates.
 */
data class StuffSlabSpec(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val height: Float = 0.012f,
    val corner: Float = 0.03f,
    val glass: Boolean = false,
    val color: Int = 0xFF23242B.toInt()
)

data class StuffLightSpec(
    val x: Float = 0.35f,
    val y: Float = 0.25f,
    val z: Float = 0.52f,
    val r: Float = 1.55f,
    val g: Float = 1.34f,
    val b: Float = 1.05f,
    val radius: Float = 0.065f
)

enum class StuffLightMotionMode(val label: String) {
    STATIC("Static"),
    TOUCH_FOLLOW("Touch follow"),
    TILT_GYRO("Tilt gyro"),
    ORBIT("Orbit")
}

/**
 * Screen-space registry of the home UI's visible surfaces. Real elements push their normalised
 * bounds here through [uiSlab] and the path tracer lifts those rects into floating slabs, so the
 * actual UI is the content of the traced scene instead of a made-up demo.
 */
object StuffUiScene {
    const val MAX_SLABS = 32
    const val MAX_LIGHTS = 3

    private class Slot {
        var id: String = ""
        var spec: StuffSlabSpec = StuffSlabSpec(0f, 0f, 0f, 0f)
    }

    private val slots = Array(MAX_SLABS) { Slot() }

    /** Bumped on every change; the tracer polls it to know when to re-render. */
    @Volatile
    var version: Int = 0
        private set

    private val _motionMode = MutableStateFlow(StuffLightMotionMode.STATIC)
    val motionMode: StateFlow<StuffLightMotionMode> = _motionMode.asStateFlow()

    private val _lights = MutableStateFlow(listOf(StuffLightSpec()))
    val lights: StateFlow<List<StuffLightSpec>> = _lights.asStateFlow()

    private val _touchTarget = MutableStateFlow<Pair<Float, Float>?>(null)
    val touchTarget: StateFlow<Pair<Float, Float>?> = _touchTarget.asStateFlow()

    fun setMotionMode(mode: StuffLightMotionMode) {
        _motionMode.value = mode
        version++
    }

    fun setLights(newLights: List<StuffLightSpec>) {
        val clamped = newLights.take(MAX_LIGHTS).ifEmpty { listOf(StuffLightSpec()) }
        _lights.value = clamped
        version++
    }

    fun setTouchLight(x: Float, y: Float) {
        _touchTarget.value = x.coerceIn(0.05f, 0.95f) to y.coerceIn(0.05f, 0.95f)
    }

    fun submit(id: String, rect: Rect, glass: Boolean, color: Color, height: Float, corner: Float) {
        // Off-screen rects (neighbouring pager pages) must not eat slab slots.
        if (rect.right < -0.02f || rect.left > 1.02f || rect.bottom < -0.02f || rect.top > 1.02f) return
        val spec = StuffSlabSpec(
            rect.left, rect.top, rect.right, rect.bottom,
            height, corner, glass, color.toArgb()
        )
        synchronized(slots) {
            var idx = -1
            var free = -1
            for (i in slots.indices) {
                if (slots[i].id == id) { idx = i; break }
                if (free < 0 && slots[i].id.isEmpty()) free = i
            }
            if (idx < 0) {
                if (free < 0) return
                idx = free
                slots[idx].id = id
            }
            val s = slots[idx].spec
            if (s.x0 != spec.x0 || s.y0 != spec.y0 || s.x1 != spec.x1 || s.y1 != spec.y1 ||
                s.glass != spec.glass || s.color != spec.color || s.height != spec.height ||
                s.corner != spec.corner
            ) {
                slots[idx].spec = spec
                version++
            }
        }
    }

    /** Drop every registered slab whose id starts with [prefix] and is not in [keep]. */
    fun removeStale(prefix: String, keep: Set<String>) {
        synchronized(slots) {
            var changed = false
            for (slot in slots) {
                if (slot.id.startsWith(prefix) && slot.id !in keep) {
                    slot.id = ""
                    changed = true
                }
            }
            if (changed) version++
        }
    }

    fun removeExact(id: String) {
        synchronized(slots) {
            for (slot in slots) {
                if (slot.id == id) {
                    slot.id = ""
                    version++
                    return
                }
            }
        }
    }

    /**
     * Copies the current scene into flat uniform arrays. Returns the slab count.
     * rects: 4 floats per slab (x0, y0, x1, y1), params: (height, corner, glass), colors: (r, g, b).
     */
    fun copyInto(rects: FloatArray, params: FloatArray, colors: FloatArray): Int {
        synchronized(slots) {
            var n = 0
            for (slot in slots) {
                if (slot.id.isEmpty()) continue
                if (n >= MAX_SLABS) break
                val s = slot.spec
                rects[n * 4] = s.x0
                rects[n * 4 + 1] = s.y0
                rects[n * 4 + 2] = s.x1
                rects[n * 4 + 3] = s.y1
                params[n * 3] = s.height
                params[n * 3 + 1] = s.corner
                params[n * 3 + 2] = if (s.glass) 1f else 0f
                val c = s.color
                colors[n * 3] = ((c ushr 16) and 0xFF) / 255f
                colors[n * 3 + 1] = ((c ushr 8) and 0xFF) / 255f
                colors[n * 3 + 2] = (c and 0xFF) / 255f
                n++
            }
            return n
        }
    }
}

/**
 * Registers this element as a scene slab: a real shadow caster (and, for [glass] surfaces, a
 * refracting one) in the path-traced background. Positions follow the element automatically.
 */
fun Modifier.uiSlab(
    id: String,
    glass: Boolean = false,
    color: Color = Color(0xFF23242B),
    height: Float = 0.012f,
    corner: Float = 0.03f
): Modifier = this.onGloballyPositioned { coords ->
    val root = coords.findRootCoordinates()
    if (root.size.width <= 0 || root.size.height <= 0) return@onGloballyPositioned
    val pos = coords.positionInRoot()
    val w = coords.size.width.toFloat()
    val h = coords.size.height.toFloat()
    if (w <= 0f || h <= 0f) return@onGloballyPositioned
    StuffUiScene.submit(
        id,
        Rect(
            pos.x / root.size.width,
            pos.y / root.size.height,
            (pos.x + w) / root.size.width,
            (pos.y + h) / root.size.height
        ),
        glass,
        color,
        height,
        corner
    )
}
