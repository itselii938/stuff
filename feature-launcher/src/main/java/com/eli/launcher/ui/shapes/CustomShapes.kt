package com.eli.launcher.ui.shapes

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import com.eli.launcher.data.IconShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

fun getIconShape(shapeType: IconShape): Shape {
    return when (shapeType) {
        IconShape.CIRCLE -> CircleShape
        IconShape.SQUIRCLE -> SquircleShape
        IconShape.FLOWER -> FlowerShape
        IconShape.SCALLOPED -> ScallopedShape
        IconShape.ARCH -> ArchShape
    }
}

/**
 * True Android superellipse squircle (|x|^n + |y|^n = 1, n = 4.2) rather than a soft square.
 */
val SquircleShape: Shape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val rx = cx
    val ry = cy
    val exp = 2.0 / 4.2
    val steps = 72
    for (i in 0..steps) {
        val theta = (2.0 * PI * i) / steps
        val cosT = cos(theta)
        val sinT = sin(theta)
        val x = cx + rx * (abs(cosT).pow(exp) * sign(cosT)).toFloat()
        val y = cy + ry * (abs(sinT).pow(exp) * sign(sinT)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun radialWaveShape(lobes: Int, innerFraction: Float, stepDegrees: Int): Shape {
    return GenericShape { size, _ ->
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(cx, cy)
        val innerR = r * innerFraction
        val amplitude = r * (1f - innerFraction)

        for (deg in 0 until 360 step stepDegrees) {
            val angle = deg * PI / 180.0
            val currR = innerR + amplitude * cos(lobes * angle)
            val x = (cx + currR * cos(angle)).toFloat()
            val y = (cy + currR * sin(angle)).toFloat()
            if (deg == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

val FlowerShape: Shape = radialWaveShape(lobes = 4, innerFraction = 0.8f, stepDegrees = 5)

val ScallopedShape: Shape = radialWaveShape(lobes = 12, innerFraction = 0.85f, stepDegrees = 3)

val ArchShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val arcHeight = min(w, h)

    moveTo(0f, h)
    lineTo(0f, arcHeight / 2f)
    arcTo(Rect(0f, 0f, w, arcHeight), 180f, 180f, false)
    lineTo(w, h)
    close()
}
