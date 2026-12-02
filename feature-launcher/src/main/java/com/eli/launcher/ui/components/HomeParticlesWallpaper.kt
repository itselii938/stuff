package com.eli.launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@Stable
class ParticlesTouchState {
    @Volatile
    var active: Boolean = false
    @Volatile
    var x: Float = 0f
    @Volatile
    var y: Float = 0f
    @Volatile
    var vx: Float = 0f
    @Volatile
    var vy: Float = 0f

    fun update(newX: Float, newY: Float, isActive: Boolean) {
        if (isActive && active) {
            vx = ((newX - x) * 18f).coerceIn(-1200f, 1200f)
            vy = ((newY - y) * 18f).coerceIn(-1200f, 1200f)
        } else {
            vx = 0f
            vy = 0f
        }
        x = newX
        y = newY
        active = isActive
    }
}

private class HomeParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val radius: Float,
    val colorMix: Float,
    val phase: Float
)

/**
 * Interactive, theme-colored fluid particle wallpaper rendered directly in Compose Canvas
 * so Liquid Glass (hazeGlass) refracts the particles live behind widgets and the Quick Panel.
 */
@Composable
fun HomeParticlesWallpaper(
    touchState: ParticlesTouchState,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val view = LocalView.current

    val particles = remember {
        val rng = Random(42)
        List(210) {
            val angle = rng.nextFloat() * (2f * PI.toFloat())
            val speed = 18f + rng.nextFloat() * 34f
            HomeParticle(
                x = rng.nextFloat(), // normalized until first layout
                y = rng.nextFloat(),
                vx = cos(angle) * speed,
                vy = sin(angle) * speed,
                radius = 4.5f + rng.nextFloat() * 7.5f,
                colorMix = rng.nextFloat(),
                phase = rng.nextFloat() * 6.28f
            )
        }
    }

    var initializedSize by remember { mutableLongStateOf(0L) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.033f)
                lastNanos = now

                val w = (initializedSize ushr 32).toInt().toFloat()
                val h = (initializedSize and 0xFFFFFFFFL).toInt().toFloat()
                if (w > 1f && h > 1f) {
                    val cutout = view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull()
                    val tx = touchState.x
                    val ty = touchState.y
                    val tActive = touchState.active
                    val tvx = touchState.vx
                    val tvy = touchState.vy
                    val timeSec = now * 1e-9f

                    val touchRadius = min(w, h) * 0.24f
                    val touchRadiusSq = touchRadius * touchRadius

                    for (i in particles.indices) {
                        val p = particles[i]
                        // Gentle ambient drift so the field feels alive even at rest
                        val driftX = cos(timeSec * 0.45f + p.phase) * 14f
                        val driftY = sin(timeSec * 0.38f + p.phase * 1.3f) * 14f
                        p.vx += driftX * dt
                        p.vy += driftY * dt

                        // Interactive touch/drag swirl + radial push on empty home areas
                        if (tActive) {
                            val dx = p.x - tx
                            val dy = p.y - ty
                            val d2 = dx * dx + dy * dy
                            if (d2 < touchRadiusSq && d2 > 1f) {
                                val dist = sqrt(d2)
                                val falloff = 1f - (dist / touchRadius)
                                val nx = dx / dist
                                val ny = dy / dist
                                // Push outward + impart finger drag velocity
                                val push = 1650f * falloff * falloff
                                p.vx += (nx * push + tvx * falloff * 1.8f) * dt
                                p.vy += (ny * push + tvy * falloff * 1.8f) * dt
                            }
                        }

                        // Soft velocity damping
                        val damp = (1f - 1.35f * dt).coerceIn(0.85f, 0.99f)
                        p.vx *= damp
                        p.vy *= damp

                        // Clamp max velocity
                        val speedSq = p.vx * p.vx + p.vy * p.vy
                        if (speedSq > 950f * 950f) {
                            val inv = 950f / sqrt(speedSq)
                            p.vx *= inv
                            p.vy *= inv
                        }

                        p.x += p.vx * dt
                        p.y += p.vy * dt

                        // Bounce softly off screen edges
                        val pad = p.radius + 6f
                        if (p.x < pad) {
                            p.x = pad
                            p.vx = kotlin.math.abs(p.vx) * 0.7f
                        } else if (p.x > w - pad) {
                            p.x = w - pad
                            p.vx = -kotlin.math.abs(p.vx) * 0.7f
                        }
                        if (p.y < pad) {
                            p.y = pad
                            p.vy = kotlin.math.abs(p.vy) * 0.7f
                        } else if (p.y > h - pad) {
                            p.y = h - pad
                            p.vy = -kotlin.math.abs(p.vy) * 0.7f
                        }

                        // Flow around camera cutout
                        if (cutout != null) {
                            val cx = 0.5f * (cutout.left + cutout.right)
                            val cy = 0.5f * (cutout.top + cutout.bottom)
                            val hw = 0.5f * (cutout.right - cutout.left)
                            val hh = 0.5f * (cutout.bottom - cutout.top)
                            val r = max(hw, hh) + p.radius + 14f
                            val cdx = p.x - cx
                            val cdy = p.y - cy
                            val cd2 = cdx * cdx + cdy * cdy
                            if (cd2 < r * r && cd2 > 0.01f) {
                                val cd = sqrt(cd2)
                                val nx = cdx / cd
                                val ny = cdy / cd
                                p.x = cx + nx * r
                                p.y = cy + ny * r
                                val vn = p.vx * nx + p.vy * ny
                                if (vn < 0f) {
                                    p.vx -= 1.4f * vn * nx
                                    p.vy -= 1.4f * vn * ny
                                }
                            }
                        }
                    }
                    frameTick = now
                }
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (w > 0 && h > 0) {
            val packed = (w.toLong() shl 32) or (h.toLong() and 0xFFFFFFFFL)
            if (initializedSize == 0L) {
                particles.forEach { p ->
                    p.x *= size.width
                    p.y *= size.height
                }
                initializedSize = packed
            } else if (initializedSize != packed) {
                val oldW = (initializedSize ushr 32).toInt().toFloat().coerceAtLeast(1f)
                val oldH = (initializedSize and 0xFFFFFFFFL).toInt().toFloat().coerceAtLeast(1f)
                val sx = size.width / oldW
                val sy = size.height / oldH
                particles.forEach { p ->
                    p.x *= sx
                    p.y *= sy
                }
                initializedSize = packed
            }
        }

        // Read frameTick so Canvas redraws each frame
        if (frameTick >= 0L) {
            for (i in particles.indices) {
                val p = particles[i]
                val baseColor = when {
                    p.colorMix < 0.65f -> primary
                    p.colorMix < 0.85f -> lerp(primary, secondary, 0.55f)
                    else -> lerp(primary, tertiary, 0.55f)
                }
                val speed = sqrt(p.vx * p.vx + p.vy * p.vy)
                val boost = (speed / 500f).coerceIn(0f, 0.45f)
                // Soft outer halo + crisp core
                drawCircle(
                    color = baseColor.copy(alpha = 0.16f + boost * 0.22f),
                    radius = p.radius * 2.1f,
                    center = Offset(p.x, p.y)
                )
                drawCircle(
                    color = baseColor.copy(alpha = (0.58f + boost * 0.35f).coerceAtMost(0.95f)),
                    radius = p.radius,
                    center = Offset(p.x, p.y)
                )
            }
        }
    }
}
