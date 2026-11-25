package com.yilai.pao.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.yilai.pao.data.db.LocationPointEntity

@Composable
fun RouteMapCanvas(
    points: List<LocationPointEntity>,
    modifier: Modifier = Modifier,
    pathColor: Color = MaterialTheme.colorScheme.primary,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        if (points.size < 2) {
            Text(
                text = if (points.isEmpty()) "GPS route track will appear here" else "Recording GPS route...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
            return@Box
        }

        Canvas(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            val canvasWidth = size.width
            val canvasHeight = size.height

            var minLat = Double.MAX_VALUE
            var maxLat = -Double.MAX_VALUE
            var minLng = Double.MAX_VALUE
            var maxLng = -Double.MAX_VALUE

            points.forEach { pt ->
                if (pt.latitude < minLat) minLat = pt.latitude
                if (pt.latitude > maxLat) maxLat = pt.latitude
                if (pt.longitude < minLng) minLng = pt.longitude
                if (pt.longitude > maxLng) maxLng = pt.longitude
            }

            val latSpan = (maxLat - minLat).coerceAtLeast(0.0001)
            val lngSpan = (maxLng - minLng).coerceAtLeast(0.0001)

            fun mapToOffset(pt: LocationPointEntity): Offset {
                val x = ((pt.longitude - minLng) / lngSpan * canvasWidth).toFloat()
                val y = (canvasHeight - ((pt.latitude - minLat) / latSpan * canvasHeight)).toFloat()
                return Offset(x, y)
            }

            // Draw polyline route
            val path = Path()
            val startOffset = mapToOffset(points.first())
            path.moveTo(startOffset.x, startOffset.y)

            for (i in 1 until points.size) {
                val offset = mapToOffset(points[i])
                path.lineTo(offset.x, offset.y)
            }

            drawPath(
                path = path,
                color = pathColor,
                style = Stroke(width = 8f)
            )

            // Draw start point (Green dot)
            drawCircle(
                color = Color(0xFF4CAF50),
                radius = 12f,
                center = startOffset
            )

            // Draw end point (Red dot)
            val endOffset = mapToOffset(points.last())
            drawCircle(
                color = Color(0xFFF44336),
                radius = 12f,
                center = endOffset
            )
        }
    }
}
