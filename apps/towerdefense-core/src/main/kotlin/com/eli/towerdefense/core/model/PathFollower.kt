package com.eli.towerdefense.core.model

import kotlin.math.atan2
import kotlin.math.hypot

data class PathSample(
    val x: Float,
    val y: Float,
    val angleDeg: Float
)

class PathFollower(rawWaypoints: List<Vec2f>) {
    private data class Segment(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val length: Float,
        val startDist: Float,
        val angleDeg: Float
    )

    val smoothPoints: List<Vec2f> = buildSmoothPoints(rawWaypoints)
    private val segments: List<Segment>
    val totalLength: Float

    init {
        val list = mutableListOf<Segment>()
        var acc = 0f
        for (i in 0 until smoothPoints.size - 1) {
            val a = smoothPoints[i]
            val b = smoothPoints[i + 1]
            val len = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            if (len > 0.001f) {
                val ang = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()
                list.add(Segment(a.x, a.y, b.x, b.y, len, acc, ang))
                acc += len
            }
        }
        segments = list
        totalLength = acc.coerceAtLeast(1f)
    }

    fun startPoint(): Vec2f = smoothPoints.first()
    fun endPoint(): Vec2f = smoothPoints.last()

    fun sampleAt(distance: Float): PathSample {
        if (segments.isEmpty()) return PathSample(0f, 0f, 0f)
        val clamped = distance.coerceIn(0f, totalLength)
        for (seg in segments) {
            val local = clamped - seg.startDist
            if (local <= seg.length) {
                val t = (local / seg.length).coerceIn(0f, 1f)
                return PathSample(
                    x = seg.x1 + (seg.x2 - seg.x1) * t,
                    y = seg.y1 + (seg.y2 - seg.y1) * t,
                    angleDeg = seg.angleDeg
                )
            }
        }
        val last = segments.last()
        return PathSample(last.x2, last.y2, last.angleDeg)
    }

    fun distanceToPath(px: Float, py: Float): Float {
        var best = Float.MAX_VALUE
        for (seg in segments) {
            val dx = seg.x2 - seg.x1
            val dy = seg.y2 - seg.y1
            val l2 = dx * dx + dy * dy
            val d = if (l2 < 1e-6f) {
                hypot((px - seg.x1).toDouble(), (py - seg.y1).toDouble()).toFloat()
            } else {
                val t = (((px - seg.x1) * dx + (py - seg.y1) * dy) / l2).coerceIn(0f, 1f)
                val cx = seg.x1 + t * dx
                val cy = seg.y1 + t * dy
                hypot((px - cx).toDouble(), (py - cy).toDouble()).toFloat()
            }
            if (d < best) best = d
        }
        return best
    }

    fun closestPointOnPath(px: Float, py: Float): Vec2f {
        var bestDist = Float.MAX_VALUE
        var bestPt = smoothPoints.first()
        for (seg in segments) {
            val dx = seg.x2 - seg.x1
            val dy = seg.y2 - seg.y1
            val l2 = dx * dx + dy * dy
            val t = if (l2 < 1e-6f) 0f else (((px - seg.x1) * dx + (py - seg.y1) * dy) / l2).coerceIn(0f, 1f)
            val cx = seg.x1 + t * dx
            val cy = seg.y1 + t * dy
            val d = hypot((px - cx).toDouble(), (py - cy).toDouble()).toFloat()
            if (d < bestDist) {
                bestDist = d
                bestPt = Vec2f(cx, cy)
            }
        }
        return bestPt
    }

    companion object {
        private fun buildSmoothPoints(pts: List<Vec2f>): List<Vec2f> {
            if (pts.size <= 2) return pts
            val out = mutableListOf<Vec2f>()
            out.add(pts.first())
            val cornerRadius = 68f
            val steps = 6
            for (i in 1 until pts.size - 1) {
                val prev = pts[i - 1]
                val curr = pts[i]
                val next = pts[i + 1]
                val dx1 = curr.x - prev.x
                val dy1 = curr.y - prev.y
                val len1 = hypot(dx1.toDouble(), dy1.toDouble()).toFloat()
                val dx2 = next.x - curr.x
                val dy2 = next.y - curr.y
                val len2 = hypot(dx2.toDouble(), dy2.toDouble()).toFloat()
                if (len1 < 1f || len2 < 1f) {
                    out.add(curr)
                    continue
                }
                val cut = minOf(cornerRadius, len1 * 0.42f, len2 * 0.42f)
                val pIn = Vec2f(curr.x - dx1 / len1 * cut, curr.y - dy1 / len1 * cut)
                val pOut = Vec2f(curr.x + dx2 / len2 * cut, curr.y + dy2 / len2 * cut)
                for (s in 0..steps) {
                    val t = s.toFloat() / steps
                    val inv = 1f - t
                    val qx = inv * inv * pIn.x + 2f * inv * t * curr.x + t * t * pOut.x
                    val qy = inv * inv * pIn.y + 2f * inv * t * curr.y + t * t * pOut.y
                    out.add(Vec2f(qx, qy))
                }
            }
            out.add(pts.last())
            return out
        }
    }
}
