package com.swayink.studio.core.engine

import kotlin.math.hypot

object StrokeSmoother {

    /**
     * Applies exponential moving average smoothing based on [stabilization] in [0f, 0.9f].
     */
    fun stabilizePoint(
        previous: StrokePoint?,
        raw: StrokePoint,
        stabilization: Float
    ): StrokePoint {
        if (previous == null || stabilization <= 0.01f) return raw
        val clamped = stabilization.coerceIn(0f, 0.9f)
        val alpha = 1f - clamped * 0.78f
        return StrokePoint(
            x = previous.x + (raw.x - previous.x) * alpha,
            y = previous.y + (raw.y - previous.y) * alpha,
            pressure = previous.pressure + (raw.pressure - previous.pressure) * (alpha * 0.7f + 0.3f),
            tilt = raw.tilt,
            orientation = raw.orientation,
            dtMs = raw.dtMs
        )
    }

    /**
     * Filters points that are too close together to avoid redundant geometry while preserving taps.
     */
    fun shouldAppendPoint(
        lastPoint: StrokePoint?,
        candidate: StrokePoint,
        minDistancePx: Float = 1.6f
    ): Boolean {
        if (lastPoint == null) return true
        return hypot((candidate.x - lastPoint.x).toDouble(), (candidate.y - lastPoint.y).toDouble()) >= minDistancePx
    }

    /**
     * Generates smooth midpoint-subdivided points for crisp curved strokes.
     */
    fun subdivideQuadratic(points: List<StrokePoint>): List<StrokePoint> {
        if (points.size < 3) return points
        val out = ArrayList<StrokePoint>(points.size * 2)
        out.add(points.first())
        for (i in 1 until points.size - 1) {
            val p0 = points[i - 1]
            val p1 = points[i]
            val p2 = points[i + 1]
            val mid1 = StrokePoint(
                x = (p0.x + p1.x) * 0.5f,
                y = (p0.y + p1.y) * 0.5f,
                pressure = (p0.pressure + p1.pressure) * 0.5f,
                tilt = (p0.tilt + p1.tilt) * 0.5f,
                orientation = p1.orientation,
                dtMs = p1.dtMs
            )
            val mid2 = StrokePoint(
                x = (p1.x + p2.x) * 0.5f,
                y = (p1.y + p2.y) * 0.5f,
                pressure = (p1.pressure + p2.pressure) * 0.5f,
                tilt = (p1.tilt + p2.tilt) * 0.5f,
                orientation = p1.orientation,
                dtMs = p1.dtMs
            )
            out.add(mid1)
            out.add(p1)
            out.add(mid2)
        }
        out.add(points.last())
        return out
    }

    /**
     * Simplifies dense raw stylus samples while keeping endpoints, pressure dynamics, and corners intact.
     */
    fun simplifyStroke(
        points: List<StrokePoint>,
        minSpacingPx: Float = 3.5f
    ): List<StrokePoint> {
        if (points.size <= 3) return points.toList()
        val out = ArrayList<StrokePoint>(points.size / 2 + 2)
        var lastKept = points.first()
        out.add(lastKept)

        for (i in 1 until points.size - 1) {
            val curr = points[i]
            val next = points[i + 1]
            val dist = hypot((curr.x - lastKept.x).toDouble(), (curr.y - lastKept.y).toDouble()).toFloat()
            val pressureDelta = kotlin.math.abs(curr.pressure - lastKept.pressure)

            val vx1 = curr.x - lastKept.x
            val vy1 = curr.y - lastKept.y
            val vx2 = next.x - curr.x
            val vy2 = next.y - curr.y
            val len1 = hypot(vx1.toDouble(), vy1.toDouble()).toFloat()
            val len2 = hypot(vx2.toDouble(), vy2.toDouble()).toFloat()
            val sharpCorner = if (len1 > 0.5f && len2 > 0.5f) {
                val dot = (vx1 * vx2 + vy1 * vy2) / (len1 * len2)
                dot < 0.96f
            } else {
                false
            }

            if (dist >= minSpacingPx || pressureDelta >= 0.14f || sharpCorner) {
                out.add(curr)
                lastKept = curr
            }
        }
        out.add(points.last())
        return out
    }
}
