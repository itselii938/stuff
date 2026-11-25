package com.eli.launcher.ui.shapes

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import com.eli.launcher.data.IconShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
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

val SquircleShape: Shape = GenericShape { size, _ ->
    val width = size.width
    val height = size.height
    val halfW = width / 2f
    val halfH = height / 2f

    moveTo(0f, halfH)
    cubicTo(0f, 0f, 0f, 0f, halfW, 0f)
    cubicTo(width, 0f, width, 0f, width, halfH)
    cubicTo(width, height, width, height, halfW, height)
    cubicTo(0f, height, 0f, height, 0f, halfH)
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
