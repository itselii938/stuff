package com.eli.towerdefense.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.eli.towerdefense.core.model.TowerId

@Composable
fun TowerVectorIcon(
    towerId: TowerId,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)

        when (towerId) {
            TowerId.SENTRY -> {
                // Twin-barrel sentry turret
                drawCircle(color = tint.copy(alpha = 0.22f), radius = w * 0.34f, center = Offset(cx, cy + h * 0.04f))
                drawCircle(color = tint, radius = w * 0.22f, center = Offset(cx, cy + h * 0.04f), style = stroke)
                drawLine(color = tint, start = Offset(cx - w * 0.08f, cy), end = Offset(cx - w * 0.08f, h * 0.14f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(cx + w * 0.08f, cy), end = Offset(cx + w * 0.08f, h * 0.14f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
            }
            TowerId.HOWITZER -> {
                // Heavy artillery cannon + breech
                drawRect(color = tint.copy(alpha = 0.22f), topLeft = Offset(w * 0.22f, h * 0.44f), size = Size(w * 0.56f, h * 0.34f))
                drawRect(color = tint, topLeft = Offset(w * 0.22f, h * 0.44f), size = Size(w * 0.56f, h * 0.34f), style = stroke)
                drawLine(color = tint, start = Offset(cx, h * 0.48f), end = Offset(w * 0.72f, h * 0.16f), strokeWidth = w * 0.14f, cap = StrokeCap.Round)
            }
            TowerId.SAM -> {
                // Angled dual missile pod
                val pod = Path().apply {
                    moveTo(w * 0.22f, h * 0.74f)
                    lineTo(w * 0.54f, h * 0.20f)
                    lineTo(w * 0.78f, h * 0.36f)
                    lineTo(w * 0.46f, h * 0.84f)
                    close()
                }
                drawPath(path = pod, color = tint.copy(alpha = 0.22f))
                drawPath(path = pod, color = tint, style = stroke)
                drawLine(color = tint, start = Offset(w * 0.60f, h * 0.24f), end = Offset(w * 0.80f, h * 0.14f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
            }
            TowerId.CRYO -> {
                // Cryo / EMP crystal ring + core
                drawCircle(color = tint.copy(alpha = 0.18f), radius = w * 0.36f, center = Offset(cx, cy))
                drawCircle(color = tint, radius = w * 0.30f, center = Offset(cx, cy), style = stroke)
                drawLine(color = tint, start = Offset(cx, h * 0.16f), end = Offset(cx, h * 0.84f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.16f, cy), end = Offset(w * 0.84f, cy), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }
            TowerId.SAPPER -> {
                // Mine depot octagon / diamond + studs
                val mine = Path().apply {
                    moveTo(cx, h * 0.18f)
                    lineTo(w * 0.82f, cy)
                    lineTo(cx, h * 0.82f)
                    lineTo(w * 0.18f, cy)
                    close()
                }
                drawPath(path = mine, color = tint.copy(alpha = 0.22f))
                drawPath(path = mine, color = tint, style = stroke)
                drawCircle(color = tint, radius = w * 0.10f, center = Offset(cx, cy))
            }
            TowerId.RADAR -> {
                // Command radar dish + signal arcs
                drawArc(
                    color = tint,
                    startAngle = -140f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(w * 0.20f, h * 0.16f),
                    size = Size(w * 0.60f, h * 0.60f),
                    style = stroke
                )
                drawLine(color = tint, start = Offset(cx, h * 0.80f), end = Offset(cx, h * 0.42f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(cx, h * 0.42f))
            }
        }
    }
}
