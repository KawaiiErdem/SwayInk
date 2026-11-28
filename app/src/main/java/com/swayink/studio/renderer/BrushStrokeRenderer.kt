package com.swayink.studio.renderer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class BrushStrokeRenderer {

    private class ResolvedPoint {
        var x: Float = 0f
        var y: Float = 0f
        var pressure: Float = 0.5f
        var tilt: Float = 0f
        var orientation: Float = 0f
        var arcLen: Float = 0f
    }

    private class RibbonSample {
        var x: Float = 0f
        var y: Float = 0f
        var radius: Float = 1f
        var alpha: Int = 255
        var color: Int = Color.BLACK
        var tx: Float = 1f
        var ty: Float = 0f
        var nx: Float = 0f
        var ny: Float = 1f
    }

    private val pointPool = ArrayList<ResolvedPoint>(512)
    private val activePoints = ArrayList<ResolvedPoint>(512)
    private val stridedPoints = ArrayList<ResolvedPoint>(660)
    private val ribbonPool = ArrayList<RibbonSample>(768)
    private val ribbonSamples = ArrayList<RibbonSample>(768)
    private val boilOut = FloatArray(2)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val aliasedFillPaint = Paint(0).apply {
        style = Paint.Style.FILL
    }
    private val layerAlphaPaint = Paint()
    private val dstInMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
        alpha = 255
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val clearFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val scratchPath = Path()
    private val scratchPath2 = Path()
    private val quadPath = Path()
    private val scratchRect = RectF()
    private val saveLayerBounds = RectF()
    private val scratchHsv = FloatArray(3)
    private val stitchIntervals = FloatArray(2)

    private fun obtainPoint(index: Int): ResolvedPoint {
        while (pointPool.size <= index) {
            pointPool.add(ResolvedPoint())
        }
        return pointPool[index]
    }

    private fun obtainRibbonSample(index: Int): RibbonSample {
        while (ribbonPool.size <= index) {
            ribbonPool.add(RibbonSample())
        }
        return ribbonPool[index]
    }

    fun drawStroke(
        canvas: Canvas,
        stroke: Stroke,
        layerMotion: LayerMotion,
        timeSec: Float,
        loopDurationSec: Float,
        revealFraction: Float = 1f,
        tintColorOverride: Int? = null
    ) {
        val rawPoints = stroke.points
        if (rawPoints.isEmpty()) return

        val clampedReveal = revealFraction.coerceIn(0f, 1f)
        if (clampedReveal <= 0.001f) return

        val maxPointCount = if (clampedReveal >= 0.999f) {
            rawPoints.size
        } else {
            ceil(rawPoints.size * clampedReveal).toInt().coerceIn(1, rawPoints.size)
        }

        val spec = BrushCatalog.spec(stroke.brushType)
        val brushBoil = spec.baseBoilPx * stroke.wiggleIntensity
        val layerBoil = if (layerMotion.boilEnabled && !stroke.isEraser) layerMotion.boilAmplitude else 0f
        val totalBoil = if (stroke.isEraser) 0f else (brushBoil + layerBoil)
        val boilFps = ((if (layerMotion.boilEnabled) layerMotion.boilFps else 8) * stroke.animSpeed)
            .roundToInt().coerceIn(1, 30)
        val loopFrames = layerMotion.boilLoopFrames.coerceAtLeast(2)

        activePoints.clear()
        var accumRawArc = 0f
        var prevRawX = 0f
        var prevRawY = 0f

        for (i in 0 until maxPointCount) {
            val src = rawPoints[i]
            if (i > 0) {
                accumRawArc += hypot((src.x - prevRawX).toDouble(), (src.y - prevRawY).toDouble()).toFloat()
            }
            prevRawX = src.x
            prevRawY = src.y

            if (totalBoil > 0.01f) {
                MotionMath.smoothBoilOffsetInto(
                    seed = stroke.seed,
                    arcLen = accumRawArc,
                    knotSpacingPx = 34f,
                    timeSec = timeSec,
                    boilFps = boilFps,
                    loopFrames = loopFrames,
                    amplitudePx = totalBoil,
                    outXY = boilOut
                )
            } else {
                boilOut[0] = 0f
                boilOut[1] = 0f
            }

            val rp = obtainPoint(i)
            rp.x = src.x + boilOut[0]
            rp.y = src.y + boilOut[1]
            rp.pressure = src.pressure.coerceIn(0.05f, 1f)
            rp.tilt = src.tilt.coerceIn(0f, 1.5f)
            rp.orientation = src.orientation
            rp.arcLen = accumRawArc
            activePoints.add(rp)
        }

        val baseColor = tintColorOverride ?: stroke.colorArgb
        val baseAlpha = (stroke.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        if (baseAlpha == 0 && !stroke.isEraser) return

        val safeDuration = loopDurationSec.coerceAtLeast(0.25f)
        val loopPhase = (((timeSec * stroke.animSpeed / safeDuration) % 1f) + 1f) % 1f

        when (stroke.brushType) {
            BrushType.GRAPHITE_PENCIL -> drawGraphitePencil(canvas, stroke, baseColor, baseAlpha)
            BrushType.INK_GPEN -> drawVariableRibbon(canvas, stroke, baseColor, baseAlpha, pressureScale = 1.1f)
            BrushType.WAX_CRAYON -> drawWaxCrayon(canvas, stroke, baseColor, baseAlpha)
            BrushType.CHARCOAL -> drawCharcoal(canvas, stroke, baseColor, baseAlpha)
            BrushType.CHISEL_MARKER -> drawChiselMarker(canvas, stroke, baseColor, baseAlpha)
            BrushType.WATERCOLOR -> drawWatercolor(canvas, stroke, baseColor, baseAlpha)
            BrushType.WIGGLE_INK -> drawWiggleInk(canvas, stroke, baseColor, baseAlpha)
            BrushType.WAVE_LIQUID -> drawWaveLiquid(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.PULSE_BREATH -> drawPulseBreath(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.FRAME_ECHO -> drawFrameEcho(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.ELECTRIC_NEON -> drawElectricNeon(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.SPARKLE_DUST -> drawSparkleDust(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.CHROMATIC_FLOW -> drawChromaticFlow(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.BUBBLE_POP -> drawBubblePop(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.MARCHING_STITCH -> drawMarchingStitch(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.FLAME_EMBER -> drawFlameEmber(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.ORBIT_RIBBON -> drawOrbitRibbon(canvas, stroke, baseColor, baseAlpha, loopPhase)
            BrushType.PIXEL_RETRO -> drawPixelRetro(canvas, stroke, baseColor, baseAlpha)
            BrushType.HARD_ERASER -> drawEraser(canvas, stroke, soft = false)
            BrushType.SOFT_ERASER -> drawEraser(canvas, stroke, soft = true)
        }
    }

    private fun segmentWidth(
        baseSize: Float,
        pressure: Float,
        tilt: Float,
        pressureWeight: Float,
        tiltStrength: Float,
        pressureToSize: Boolean = true
    ): Float {
        val activeWeight = if (pressureToSize) pressureWeight else 0f
        val pFactor = (1f - activeWeight * 0.72f) + activeWeight * 1.15f * pressure
        val tFactor = 1f + tilt * tiltStrength * 0.75f
        return (baseSize * pFactor * tFactor).coerceAtLeast(1f)
    }

    private fun computeAlpha(baseAlpha: Int, stroke: Stroke, pressure: Float, scale: Float = 1f): Int {
        val pAlpha = if (stroke.pressureToOpacity) (0.28f + 0.72f * pressure) else 1f
        return (baseAlpha * pAlpha * scale).roundToInt().coerceIn(0, 255)
    }

    private fun totalArcLength(): Float = activePoints.lastOrNull()?.arcLen ?: 0f

    private inline fun populateRibbonSamples(
        stroke: Stroke,
        baseColor: Int,
        baseAlpha: Int,
        radiusProvider: (pressure: Float, tilt: Float, arcLen: Float) -> Float,
        colorProvider: (arcLen: Float) -> Int = { baseColor }
    ) {
        ribbonSamples.clear()
        val rawCount = activePoints.size
        if (rawCount == 0) return

        val pts: List<ResolvedPoint> = if (rawCount <= 650) {
            activePoints
        } else {
            stridedPoints.clear()
            val stride = ceil(rawCount.toDouble() / 650.0).toInt().coerceAtLeast(2)
            var idx = 0
            while (idx < rawCount - 1) {
                stridedPoints.add(activePoints[idx])
                idx += stride
            }
            stridedPoints.add(activePoints[rawCount - 1])
            stridedPoints
        }

        val n = pts.size
        val p0 = pts[0]
        pushRibbonSample(
            x = p0.x,
            y = p0.y,
            radius = radiusProvider(p0.pressure, p0.tilt, p0.arcLen),
            alpha = computeAlpha(baseAlpha, stroke, p0.pressure),
            color = colorProvider(p0.arcLen),
            forceAppend = true
        )
        if (n == 1) {
            finalizeRibbonTangents()
            return
        }

        val totalArc = totalArcLength()
        val stepLen = max(max(2.0f, stroke.baseSize * 0.35f), totalArc / 500f)
        val perSpanCap = when {
            n <= 30 -> 24
            n <= 100 -> 6
            n <= 250 -> 2
            else -> 1
        }

        if (n == 2) {
            val p1 = pts[1]
            appendRibbonSpan(
                sx = p0.x, sy = p0.y, sp = p0.pressure, st = p0.tilt, sa = p0.arcLen,
                cx = (p0.x + p1.x) * 0.5f, cy = (p0.y + p1.y) * 0.5f,
                cp = (p0.pressure + p1.pressure) * 0.5f, ct = (p0.tilt + p1.tilt) * 0.5f, ca = (p0.arcLen + p1.arcLen) * 0.5f,
                ex = p1.x, ey = p1.y, ep = p1.pressure, et = p1.tilt, ea = p1.arcLen,
                stroke = stroke, baseAlpha = baseAlpha, stepLen = stepLen, perSpanCap = perSpanCap,
                isFinalSpan = true, radiusProvider = radiusProvider, colorProvider = colorProvider
            )
            finalizeRibbonTangents()
            return
        }

        var sx = p0.x
        var sy = p0.y
        var sp = p0.pressure
        var st = p0.tilt
        var sa = p0.arcLen

        for (i in 1 until n - 1) {
            val curr = pts[i]
            val next = pts[i + 1]
            val mx = (curr.x + next.x) * 0.5f
            val my = (curr.y + next.y) * 0.5f
            val mp = (curr.pressure + next.pressure) * 0.5f
            val mt = (curr.tilt + next.tilt) * 0.5f
            val ma = (curr.arcLen + next.arcLen) * 0.5f

            appendRibbonSpan(
                sx = sx, sy = sy, sp = sp, st = st, sa = sa,
                cx = curr.x, cy = curr.y, cp = curr.pressure, ct = curr.tilt, ca = curr.arcLen,
                ex = mx, ey = my, ep = mp, et = mt, ea = ma,
                stroke = stroke, baseAlpha = baseAlpha, stepLen = stepLen, perSpanCap = perSpanCap,
                isFinalSpan = false, radiusProvider = radiusProvider, colorProvider = colorProvider
            )
            sx = mx
            sy = my
            sp = mp
            st = mt
            sa = ma
        }

        val lastPt = pts[n - 1]
        appendRibbonSpan(
            sx = sx, sy = sy, sp = sp, st = st, sa = sa,
            cx = (sx + lastPt.x) * 0.5f, cy = (sy + lastPt.y) * 0.5f,
            cp = (sp + lastPt.pressure) * 0.5f, ct = (st + lastPt.tilt) * 0.5f, ca = (sa + lastPt.arcLen) * 0.5f,
            ex = lastPt.x, ey = lastPt.y, ep = lastPt.pressure, et = lastPt.tilt, ea = lastPt.arcLen,
            stroke = stroke, baseAlpha = baseAlpha, stepLen = stepLen, perSpanCap = perSpanCap,
            isFinalSpan = true, radiusProvider = radiusProvider, colorProvider = colorProvider
        )
        finalizeRibbonTangents()
    }

    private inline fun appendRibbonSpan(
        sx: Float, sy: Float, sp: Float, st: Float, sa: Float,
        cx: Float, cy: Float, cp: Float, ct: Float, ca: Float,
        ex: Float, ey: Float, ep: Float, et: Float, ea: Float,
        stroke: Stroke,
        baseAlpha: Int,
        stepLen: Float,
        perSpanCap: Int,
        isFinalSpan: Boolean,
        radiusProvider: (pressure: Float, tilt: Float, arcLen: Float) -> Float,
        colorProvider: (arcLen: Float) -> Int
    ) {
        val v1x = cx - sx
        val v1y = cy - sy
        val v2x = ex - cx
        val v2y = ey - cy
        val l1 = hypot(v1x.toDouble(), v1y.toDouble()).toFloat()
        val l2 = hypot(v2x.toDouble(), v2y.toDouble()).toFloat()
        val bendDot = if (l1 > 0.05f && l2 > 0.05f) {
            (v1x * v2x + v1y * v2y) / (l1 * l2)
        } else {
            1f
        }
        val cap = if (bendDot < 0.96f) max(perSpanCap, 3).coerceAtMost(4) else perSpanCap

        val chord = l1 + l2
        val alphaS = computeAlpha(baseAlpha, stroke, sp)
        val alphaE = computeAlpha(baseAlpha, stroke, ep)
        val stepsByLen = ceil((chord / stepLen).toDouble()).toInt()
        val stepsByAlpha = ceil((abs(alphaE - alphaS) / 4.0)).toInt()
        val steps = max(1, max(stepsByLen, stepsByAlpha)).coerceAtMost(cap)

        for (s in 1..steps) {
            val u = s.toFloat() / steps.toFloat()
            val inv = 1f - u
            val w0 = inv * inv
            val w1 = 2f * inv * u
            val w2 = u * u
            val x = w0 * sx + w1 * cx + w2 * ex
            val y = w0 * sy + w1 * cy + w2 * ey
            val p = w0 * sp + w1 * cp + w2 * ep
            val t = w0 * st + w1 * ct + w2 * et
            val a = w0 * sa + w1 * ca + w2 * ea
            pushRibbonSample(
                x = x,
                y = y,
                radius = radiusProvider(p, t, a),
                alpha = computeAlpha(baseAlpha, stroke, p),
                color = colorProvider(a),
                forceAppend = isFinalSpan && s == steps
            )
        }
    }

    private fun pushRibbonSample(
        x: Float,
        y: Float,
        radius: Float,
        alpha: Int,
        color: Int,
        forceAppend: Boolean
    ) {
        val clampedRadius = radius.coerceAtLeast(0.45f)
        val count = ribbonSamples.size
        if (count > 0) {
            val prev = ribbonSamples[count - 1]
            val dist = hypot((x - prev.x).toDouble(), (y - prev.y).toDouble()).toFloat()
            if (dist < 0.05f) {
                if (forceAppend) {
                    prev.radius = clampedRadius
                    prev.alpha = alpha
                    prev.color = color
                }
                return
            }
        }
        val slot = obtainRibbonSample(count)
        slot.x = x
        slot.y = y
        slot.radius = clampedRadius
        slot.alpha = alpha.coerceIn(0, 255)
        slot.color = color
        ribbonSamples.add(slot)
    }

    private fun finalizeRibbonTangents() {
        val m = ribbonSamples.size
        if (m == 0) return
        if (m == 1) {
            ribbonSamples[0].tx = 1f
            ribbonSamples[0].ty = 0f
            ribbonSamples[0].nx = 0f
            ribbonSamples[0].ny = 1f
            return
        }
        for (k in 0 until m) {
            val prev = ribbonSamples[max(0, k - 1)]
            val next = ribbonSamples[min(m - 1, k + 1)]
            var dx = next.x - prev.x
            var dy = next.y - prev.y
            var len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (len < 0.001f && k > 0) {
                val curr = ribbonSamples[k]
                dx = curr.x - prev.x
                dy = curr.y - prev.y
                len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            }
            val tx = if (len > 0.0001f) dx / len else 1f
            val ty = if (len > 0.0001f) dy / len else 0f
            val s = ribbonSamples[k]
            s.tx = tx
            s.ty = ty
            s.nx = -ty
            s.ny = tx
        }
    }

    private fun drawSmoothRibbonGeometry(
        canvas: Canvas,
        color: Int,
        uniformRadius: Boolean
    ) {
        val m = ribbonSamples.size
        if (m == 0) return
        strokePaint.pathEffect = null
        strokePaint.color = color
        strokePaint.alpha = 255
        if (m == 1) {
            fillPaint.color = color
            fillPaint.alpha = 255
            val s0 = ribbonSamples[0]
            canvas.drawCircle(s0.x, s0.y, s0.radius, fillPaint)
            return
        }
        if (uniformRadius) {
            scratchPath.reset()
            val s0 = ribbonSamples[0]
            scratchPath.moveTo(s0.x, s0.y)
            if (m == 2) {
                scratchPath.lineTo(ribbonSamples[1].x, ribbonSamples[1].y)
            } else {
                for (k in 1 until m - 1) {
                    val curr = ribbonSamples[k]
                    val next = ribbonSamples[k + 1]
                    scratchPath.quadTo(curr.x, curr.y, (curr.x + next.x) * 0.5f, (curr.y + next.y) * 0.5f)
                }
                val last = ribbonSamples[m - 1]
                scratchPath.lineTo(last.x, last.y)
            }
            strokePaint.strokeWidth = s0.radius * 2f
            canvas.drawPath(scratchPath, strokePaint)
            return
        }
        var prev = ribbonSamples[0]
        for (k in 1 until m) {
            val curr = ribbonSamples[k]
            strokePaint.strokeWidth = prev.radius + curr.radius
            canvas.drawLine(prev.x, prev.y, curr.x, curr.y, strokePaint)
            prev = curr
        }
    }

    private fun renderRibbonSamples(canvas: Canvas) {
        val m = ribbonSamples.size
        if (m == 0) return
        if (m == 1) {
            val s0 = ribbonSamples[0]
            fillPaint.color = s0.color
            fillPaint.alpha = s0.alpha
            canvas.drawCircle(s0.x, s0.y, s0.radius, fillPaint)
            return
        }

        val firstColor = ribbonSamples[0].color
        var uniformColor = true
        var minAlpha = 255
        var maxAlpha = 0
        var alphaSum = 0
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minRadius = Float.POSITIVE_INFINITY
        var maxRadius = 0f

        for (k in 0 until m) {
            val sk = ribbonSamples[k]
            if (sk.color != firstColor) uniformColor = false
            if (sk.alpha < minAlpha) minAlpha = sk.alpha
            if (sk.alpha > maxAlpha) maxAlpha = sk.alpha
            alphaSum += sk.alpha
            if (sk.x < minX) minX = sk.x
            if (sk.y < minY) minY = sk.y
            if (sk.x > maxX) maxX = sk.x
            if (sk.y > maxY) maxY = sk.y
            if (sk.radius < minRadius) minRadius = sk.radius
            if (sk.radius > maxRadius) maxRadius = sk.radius
        }

        val uniformRadius = (maxRadius - minRadius) <= 0.35f

        // Constant color & constant alpha: smooth round-capped geometry (zero swallowtails, zero sharp corners)
        if (uniformColor && (maxAlpha - minAlpha) <= 6) {
            val avgAlpha = (alphaSum.toFloat() / m.toFloat()).roundToInt().coerceIn(0, 255)
            if (avgAlpha == 0) return
            if (avgAlpha >= 253) {
                drawSmoothRibbonGeometry(canvas, firstColor, uniformRadius)
                return
            }
            val boundPad = maxRadius * 1.4f + 6f
            saveLayerBounds.set(minX - boundPad, minY - boundPad, maxX + boundPad, maxY + boundPad)
            layerAlphaPaint.alpha = avgAlpha
            val saveId = canvas.saveLayer(saveLayerBounds, layerAlphaPaint)
            try {
                drawSmoothRibbonGeometry(canvas, firstColor, uniformRadius)
            } finally {
                canvas.restoreToCount(saveId)
            }
            return
        }

        val boundPad = maxRadius * 1.85f + 8f
        saveLayerBounds.set(minX - boundPad, minY - boundPad, maxX + boundPad, maxY + boundPad)
        val saveId = canvas.saveLayer(saveLayerBounds, null)
        try {
            val s0 = ribbonSamples[0]
            val hw0 = s0.radius + max(3f, s0.radius * 0.75f)
            val pad0 = s0.radius + 3f
            var prevCenterX = s0.x - s0.tx * pad0
            var prevCenterY = s0.y - s0.ty * pad0
            var prevLx = prevCenterX + s0.nx * hw0
            var prevLy = prevCenterY + s0.ny * hw0
            var prevRx = prevCenterX - s0.nx * hw0
            var prevRy = prevCenterY - s0.ny * hw0

            for (k in 1 until m) {
                val sPrev = ribbonSamples[k - 1]
                val sCurr = ribbonSamples[k]
                val hwCurr = sCurr.radius + max(3f, sCurr.radius * 0.75f)
                val endPush = if (k == m - 1) sCurr.radius + 3f else 0f
                val currCenterX = sCurr.x + sCurr.tx * endPush
                val currCenterY = sCurr.y + sCurr.ty * endPush

                val segDx = currCenterX - prevCenterX
                val segDy = currCenterY - prevCenterY
                val segLen = hypot(segDx.toDouble(), segDy.toDouble()).toFloat().coerceAtLeast(0.001f)
                val dirX = segDx / segLen
                val dirY = segDy / segLen

                var currLx = currCenterX + sCurr.nx * hwCurr
                var currLy = currCenterY + sCurr.ny * hwCurr
                var currRx = currCenterX - sCurr.nx * hwCurr
                var currRy = currCenterY - sCurr.ny * hwCurr

                // Prevent quad fold-back overlap on concave inner bends
                if ((currLx - prevLx) * dirX + (currLy - prevLy) * dirY < 0f) {
                    currLx = prevLx
                    currLy = prevLy
                }
                if ((currRx - prevRx) * dirX + (currRy - prevRy) * dirY < 0f) {
                    currRx = prevRx
                    currRy = prevRy
                }

                quadPath.reset()
                quadPath.moveTo(prevLx, prevLy)
                quadPath.lineTo(currLx, currLy)
                quadPath.lineTo(currRx, currRy)
                quadPath.lineTo(prevRx, prevRy)
                quadPath.close()

                aliasedFillPaint.color = sCurr.color
                aliasedFillPaint.alpha = ((sPrev.alpha + sCurr.alpha) / 2).coerceIn(0, 255)
                canvas.drawPath(quadPath, aliasedFillPaint)

                prevCenterX = currCenterX
                prevCenterY = currCenterY
                prevLx = currLx
                prevLy = currLy
                prevRx = currRx
                prevRy = currRy
            }

            val maskId = canvas.saveLayer(saveLayerBounds, dstInMaskPaint)
            try {
                drawSmoothRibbonGeometry(canvas, Color.WHITE, uniformRadius)
            } finally {
                canvas.restoreToCount(maskId)
            }
        } finally {
            canvas.restoreToCount(saveId)
        }
    }

    private fun drawVariableRibbon(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        pressureScale: Float
    ) {
        val spec = BrushCatalog.spec(stroke.brushType)
        populateRibbonSamples(
            stroke = stroke,
            baseColor = color,
            baseAlpha = baseAlpha,
            radiusProvider = { p, t, _ ->
                segmentWidth(
                    baseSize = stroke.baseSize,
                    pressure = p,
                    tilt = t,
                    pressureWeight = spec.pressureWeight * pressureScale,
                    tiltStrength = spec.tiltStrength,
                    pressureToSize = stroke.pressureToSize
                ) * 0.5f
            }
        )
        renderRibbonSamples(canvas)
    }

    private fun drawWiggleInk(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        val spec = BrushCatalog.spec(BrushType.WIGGLE_INK)
        populateRibbonSamples(
            stroke = stroke,
            baseColor = color,
            baseAlpha = baseAlpha,
            radiusProvider = { p, t, _ ->
                segmentWidth(
                    baseSize = stroke.baseSize,
                    pressure = p,
                    tilt = t,
                    pressureWeight = spec.pressureWeight * 0.95f,
                    tiltStrength = 0f,
                    pressureToSize = stroke.pressureToSize
                ) * 0.5f
            }
        )
        renderRibbonSamples(canvas)
    }

    private fun drawGraphitePencil(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        fillPaint.color = color
        val arc = totalArcLength()
        val stepSize = max(max(2.2f, stroke.baseSize * 0.28f), arc / 150f)
        var stepIdx = 0

        for (i in 0 until activePoints.size) {
            val a = activePoints[i]
            val b = if (i + 1 < activePoints.size) activePoints[i + 1] else a
            val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            val subSteps = max(1, ceil((dist / stepSize).toDouble()).toInt()).coerceAtMost(12)

            for (s in 0 until subSteps) {
                val u = if (subSteps == 1) 0f else s.toFloat() / subSteps.toFloat()
                val x = a.x + (b.x - a.x) * u
                val y = a.y + (b.y - a.y) * u
                val p = a.pressure + (b.pressure - a.pressure) * u
                val t = a.tilt + (b.tilt - a.tilt) * u
                val width = stroke.baseSize * (0.35f + 0.85f * p) * (1f + t * 1.6f)
                val grainDensity = if (t > 0.25f) 4 else 3
                val alphaBase = computeAlpha(baseAlpha, stroke, p, if (t > 0.25f) 0.42f else 0.65f)

                for (g in 0 until grainDensity) {
                    val h1 = MotionMath.deterministicHash(stroke.seed, stepIdx * 7 + g, 11)
                    val h2 = MotionMath.deterministicHash(stroke.seed, stepIdx * 7 + g, 23)
                    val h3 = MotionMath.deterministicHash(stroke.seed, stepIdx * 7 + g, 37)
                    if (h3 < -0.52f) continue
                    val gx = x + h1 * width * 0.46f
                    val gy = y + h2 * width * 0.46f
                    val r = max(0.9f, width * (0.14f + 0.14f * (h3 + 1f)))
                    fillPaint.alpha = (alphaBase * (0.45f + 0.55f * p)).roundToInt().coerceIn(8, 255)
                    canvas.drawCircle(gx, gy, r, fillPaint)
                }
                stepIdx++
            }
        }
    }

    private fun drawWaxCrayon(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        fillPaint.color = color
        val arc = totalArcLength()
        val stepSize = max(max(2.5f, stroke.baseSize * 0.25f), arc / 140f)
        var stepIdx = 0

        for (i in 0 until activePoints.size) {
            val a = activePoints[i]
            val b = if (i + 1 < activePoints.size) activePoints[i + 1] else a
            val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            val subSteps = max(1, ceil((dist / stepSize).toDouble()).toInt()).coerceAtMost(12)

            for (s in 0 until subSteps) {
                val u = if (subSteps == 1) 0f else s.toFloat() / subSteps.toFloat()
                val x = a.x + (b.x - a.x) * u
                val y = a.y + (b.y - a.y) * u
                val p = a.pressure + (b.pressure - a.pressure) * u
                val width = stroke.baseSize * (0.55f + 0.65f * p)

                for (bristle in 0 until 4) {
                    val skipHash = MotionMath.deterministicHash(stroke.seed, stepIdx, bristle * 13 + 3)
                    if (skipHash < -0.35f) continue
                    val ox = MotionMath.deterministicHash(stroke.seed, stepIdx, bristle * 19 + 5) * width * 0.42f
                    val oy = MotionMath.deterministicHash(stroke.seed, stepIdx, bristle * 29 + 7) * width * 0.42f
                    fillPaint.alpha = computeAlpha(baseAlpha, stroke, p, 0.48f + 0.3f * (skipHash + 1f))
                    canvas.drawCircle(x + ox, y + oy, max(1.3f, width * 0.24f), fillPaint)
                }
                stepIdx++
            }
        }
    }

    private fun drawCharcoal(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        fillPaint.color = color
        val arc = totalArcLength()
        val stepSize = max(max(3.2f, stroke.baseSize * 0.28f), arc / 130f)
        var stepIdx = 0

        for (i in 0 until activePoints.size) {
            val a = activePoints[i]
            val b = if (i + 1 < activePoints.size) activePoints[i + 1] else a
            val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            val subSteps = max(1, ceil((dist / stepSize).toDouble()).toInt()).coerceAtMost(10)

            for (s in 0 until subSteps) {
                val u = if (subSteps == 1) 0f else s.toFloat() / subSteps.toFloat()
                val x = a.x + (b.x - a.x) * u
                val y = a.y + (b.y - a.y) * u
                val p = a.pressure + (b.pressure - a.pressure) * u
                val t = a.tilt + (b.tilt - a.tilt) * u
                val w = stroke.baseSize * (0.5f + 0.8f * p) * (1f + t * 2.0f)

                val ox = MotionMath.deterministicHash(stroke.seed, stepIdx, 41) * w * 0.16f
                val oy = MotionMath.deterministicHash(stroke.seed, stepIdx, 43) * w * 0.16f

                // Fast soft charcoal two-ring dab without BlurMaskFilter
                fillPaint.alpha = computeAlpha(baseAlpha, stroke, p, 0.18f)
                canvas.drawCircle(x + ox, y + oy, w * 0.62f, fillPaint)
                fillPaint.alpha = computeAlpha(baseAlpha, stroke, p, 0.34f)
                canvas.drawCircle(x - ox * 0.5f, y - oy * 0.5f, w * 0.36f, fillPaint)
                stepIdx++
            }
        }
    }

    private fun drawChiselMarker(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        fillPaint.color = color
        val arc = totalArcLength()
        val stepSize = max(max(0.8f, stroke.baseSize * 0.18f), arc / 200f)

        for (i in 0 until activePoints.size) {
            val a = activePoints[i]
            val b = if (i + 1 < activePoints.size) activePoints[i + 1] else a
            val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            val subSteps = max(1, ceil((dist / stepSize).toDouble()).toInt()).coerceAtMost(48)

            for (s in 0 until subSteps) {
                val u = if (subSteps == 1) 0f else s.toFloat() / subSteps.toFloat()
                val x = a.x + (b.x - a.x) * u
                val y = a.y + (b.y - a.y) * u
                val p = a.pressure + (b.pressure - a.pressure) * u
                val t = a.tilt + (b.tilt - a.tilt) * u
                val angleDeg = Math.toDegrees(a.orientation.toDouble()).toFloat() + 35f
                val major = stroke.baseSize * (0.75f + 0.4f * p) * (1f + t * 0.5f)
                val minor = max(2.5f, stroke.baseSize * 0.28f)

                fillPaint.alpha = computeAlpha(baseAlpha, stroke, p, 0.24f)
                canvas.save()
                canvas.translate(x, y)
                canvas.rotate(angleDeg)
                scratchRect.set(-major * 0.5f, -minor * 0.5f, major * 0.5f, minor * 0.5f)
                canvas.drawRoundRect(scratchRect, minor * 0.3f, minor * 0.3f, fillPaint)
                canvas.restore()
            }
        }
    }

    private fun drawWatercolor(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        strokePaint.color = color
        strokePaint.pathEffect = null
        buildSmoothPath(activePoints, scratchPath)

        // Multi-pass layered watercolor pigment without BlurMaskFilter
        strokePaint.strokeWidth = stroke.baseSize * 1.48f
        strokePaint.alpha = computeAlpha(baseAlpha, stroke, 0.7f, 0.14f)
        canvas.drawPath(scratchPath, strokePaint)

        strokePaint.strokeWidth = stroke.baseSize * 1.05f
        strokePaint.alpha = computeAlpha(baseAlpha, stroke, 0.75f, 0.22f)
        canvas.drawPath(scratchPath, strokePaint)

        strokePaint.strokeWidth = stroke.baseSize * 0.62f
        strokePaint.alpha = computeAlpha(baseAlpha, stroke, 0.85f, 0.32f)
        canvas.drawPath(scratchPath, strokePaint)
    }

    private fun drawWaveLiquid(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        if (activePoints.size == 1) {
            fillPaint.color = color
            fillPaint.alpha = baseAlpha
            canvas.drawCircle(activePoints[0].x, activePoints[0].y, stroke.baseSize * 0.5f, fillPaint)
            return
        }

        val amp = max(6f, stroke.baseSize * 0.75f * stroke.wiggleIntensity)
        val twoPi = (2.0 * PI).toFloat()

        scratchPath.reset()
        scratchPath2.reset()

        val n = activePoints.size
        var prevWx = 0f
        var prevWy = 0f
        var prevHx = 0f
        var prevHy = 0f
        for (i in 0 until n) {
            val pt = activePoints[i]
            val next = activePoints[min(i + 1, n - 1)]
            val prev = activePoints[max(i - 1, 0)]
            val tx = next.x - prev.x
            val ty = next.y - prev.y
            val len = hypot(tx.toDouble(), ty.toDouble()).toFloat().coerceAtLeast(0.001f)
            val nx = -ty / len
            val ny = tx / len

            val wave = sin(pt.arcLen * 0.055f - loopPhase * twoPi) * amp
            val wx = pt.x + nx * wave
            val wy = pt.y + ny * wave
            val hx = wx - nx * stroke.baseSize * 0.14f
            val hy = wy - ny * stroke.baseSize * 0.14f

            when (i) {
                0 -> {
                    scratchPath.moveTo(wx, wy)
                    scratchPath2.moveTo(hx, hy)
                }
                1 -> {
                    if (n == 2) {
                        scratchPath.lineTo(wx, wy)
                        scratchPath2.lineTo(hx, hy)
                    }
                }
                else -> {
                    scratchPath.quadTo(prevWx, prevWy, (prevWx + wx) * 0.5f, (prevWy + wy) * 0.5f)
                    scratchPath2.quadTo(prevHx, prevHy, (prevHx + hx) * 0.5f, (prevHy + hy) * 0.5f)
                    if (i == n - 1) {
                        scratchPath.lineTo(wx, wy)
                        scratchPath2.lineTo(hx, hy)
                    }
                }
            }
            prevWx = wx
            prevWy = wy
            prevHx = hx
            prevHy = hy
        }

        // Translucent liquid halo
        strokePaint.pathEffect = null
        strokePaint.color = color
        strokePaint.strokeWidth = stroke.baseSize * 1.35f
        strokePaint.alpha = (baseAlpha * 0.30f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        // Saturated liquid ribbon
        strokePaint.strokeWidth = stroke.baseSize * 0.9f
        strokePaint.alpha = baseAlpha
        canvas.drawPath(scratchPath, strokePaint)

        // Crisp glossy highlight spine
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = max(1.5f, stroke.baseSize * 0.24f)
        strokePaint.alpha = (baseAlpha * 0.48f).roundToInt()
        canvas.drawPath(scratchPath2, strokePaint)
    }

    private fun drawPulseBreath(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        val twoPi = (2.0 * PI).toFloat()
        strokePaint.pathEffect = null

        if (activePoints.size == 1) {
            val pt = activePoints[0]
            val pulse = 1f + 0.55f * sin(loopPhase * twoPi)
            fillPaint.color = color
            fillPaint.alpha = (baseAlpha * 0.28f).roundToInt()
            canvas.drawCircle(pt.x, pt.y, stroke.baseSize * 0.72f * pulse, fillPaint)
            fillPaint.alpha = computeAlpha(baseAlpha, stroke, pt.pressure)
            canvas.drawCircle(pt.x, pt.y, stroke.baseSize * 0.5f * pulse, fillPaint)
            return
        }

        // Soft pulsing outer aura path
        val globalBreath = 1f + 0.35f * sin(loopPhase * twoPi)
        buildSmoothPath(activePoints, scratchPath)
        strokePaint.color = color
        strokePaint.strokeWidth = stroke.baseSize * 1.45f * globalBreath
        strokePaint.alpha = (baseAlpha * 0.22f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        // Seamless bead-free pulsing ribbon along stroke
        val seedPhase = (stroke.seed and 255) * 0.03f
        populateRibbonSamples(
            stroke = stroke,
            baseColor = color,
            baseAlpha = baseAlpha,
            radiusProvider = { p, _, arcLen ->
                val wave = sin(loopPhase * twoPi - arcLen * 0.024f + seedPhase)
                val pulse = 0.62f + 0.68f * ((wave + 1f) * 0.5f)
                val pFactor = if (stroke.pressureToSize) (0.45f + 0.75f * p) else 0.9f
                max(2f, stroke.baseSize * pFactor * pulse) * 0.5f
            }
        )
        renderRibbonSamples(canvas)
    }

    private fun drawFrameEcho(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        strokePaint.color = color
        strokePaint.pathEffect = null
        val twoPi = (2.0 * PI).toFloat()
        val shiftMag = max(8f, stroke.baseSize * 1.15f * stroke.wiggleIntensity)

        for (ghost in 2 downTo 1) {
            val phase = loopPhase - ghost * 0.16f
            val dx = cos(phase * twoPi) * shiftMag * ghost * 0.65f
            val dy = sin(phase * twoPi) * shiftMag * ghost * 0.65f
            strokePaint.alpha = (baseAlpha * if (ghost == 1) 0.48f else 0.24f).roundToInt()
            strokePaint.strokeWidth = max(2f, stroke.baseSize * (1f - ghost * 0.12f))
            buildSmoothPath(activePoints, scratchPath, dx, dy)
            canvas.drawPath(scratchPath, strokePaint)
        }

        buildSmoothPath(activePoints, scratchPath)
        strokePaint.alpha = baseAlpha
        strokePaint.strokeWidth = stroke.baseSize * 0.92f
        canvas.drawPath(scratchPath, strokePaint)
    }

    private fun drawElectricNeon(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        val twoPi = (2.0 * PI).toFloat()
        val flicker = 0.84f + 0.16f * sin(loopPhase * twoPi * 4f + (stroke.seed and 63))
        buildSmoothPath(activePoints, scratchPath)
        strokePaint.pathEffect = null

        // Pure GPU-native multi-pass glow halo (zero BlurMaskFilter stall)
        strokePaint.color = color
        strokePaint.strokeWidth = stroke.baseSize * 2.85f
        strokePaint.alpha = (baseAlpha * 0.14f * flicker).roundToInt().coerceIn(0, 255)
        canvas.drawPath(scratchPath, strokePaint)

        strokePaint.strokeWidth = stroke.baseSize * 1.85f
        strokePaint.alpha = (baseAlpha * 0.34f * flicker).roundToInt().coerceIn(0, 255)
        canvas.drawPath(scratchPath, strokePaint)

        strokePaint.strokeWidth = stroke.baseSize * 1.10f
        strokePaint.alpha = (baseAlpha * 0.86f * flicker).roundToInt().coerceIn(0, 255)
        canvas.drawPath(scratchPath, strokePaint)

        // Bright white neon tube core
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = max(1.6f, stroke.baseSize * 0.36f)
        strokePaint.alpha = (baseAlpha * 0.98f * flicker).roundToInt().coerceIn(0, 255)
        canvas.drawPath(scratchPath, strokePaint)

        // Animated crackling electric arc zigzag jumping along stroke
        if (activePoints.size >= 2) {
            val arcBucket = floor(loopPhase * 12f).toInt()
            val zapAmp = max(5f, stroke.baseSize * 0.72f)
            scratchPath2.reset()
            for (i in 0 until activePoints.size) {
                val pt = activePoints[i]
                val jx = MotionMath.deterministicHash(stroke.seed, i, arcBucket * 3 + 1) * zapAmp
                val jy = MotionMath.deterministicHash(stroke.seed, i, arcBucket * 3 + 2) * zapAmp
                if (i == 0) {
                    scratchPath2.moveTo(pt.x + jx, pt.y + jy)
                } else {
                    scratchPath2.lineTo(pt.x + jx, pt.y + jy)
                }
            }
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = max(1.2f, stroke.baseSize * 0.16f)
            strokePaint.alpha = (baseAlpha * 0.78f).roundToInt()
            canvas.drawPath(scratchPath2, strokePaint)
        }
    }

    private fun drawSparkleDust(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        buildSmoothPath(activePoints, scratchPath)
        strokePaint.pathEffect = null
        strokePaint.color = color
        strokePaint.strokeWidth = max(2f, stroke.baseSize * 0.85f)
        strokePaint.alpha = (baseAlpha * 0.20f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        strokePaint.strokeWidth = max(1.5f, stroke.baseSize * 0.38f)
        strokePaint.alpha = (baseAlpha * 0.45f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        val arc = totalArcLength()
        val spacing = max(max(14f, stroke.baseSize * 1.25f), arc / 48f)
        val twoPi = (2.0 * PI).toFloat()
        var nextSparkDist = 0f
        var starIdx = 0

        for (i in 0 until activePoints.size) {
            val pt = activePoints[i]
            if (pt.arcLen >= nextSparkDist || i == activePoints.lastIndex) {
                val hAngle = MotionMath.deterministicHash(stroke.seed, starIdx, 5)
                val hDist = MotionMath.deterministicHash(stroke.seed, starIdx, 9)
                val angle = hAngle * PI.toFloat()
                val offset = hDist * stroke.baseSize * 0.85f
                val sx = pt.x + cos(angle) * offset
                val sy = pt.y + sin(angle) * offset
                val twinkle = 0.25f + 0.95f * abs(sin(loopPhase * twoPi + starIdx * 0.85f))
                val radius = max(3.5f, stroke.baseSize * 0.56f * pt.pressure * twinkle)

                // Soft bokeh halo
                fillPaint.color = color
                fillPaint.alpha = (baseAlpha * 0.28f * twinkle.coerceIn(0f, 1f)).roundToInt()
                canvas.drawCircle(sx, sy, radius * 0.85f, fillPaint)

                // Crisp 4-point diamond star
                fillPaint.color = if (starIdx % 2 == 0) Color.WHITE else color
                fillPaint.alpha = (baseAlpha * twinkle.coerceIn(0.3f, 1f)).roundToInt()
                drawFourPointStar(canvas, sx, sy, radius, loopPhase * 90f + starIdx * 29f, fillPaint)

                nextSparkDist = pt.arcLen + spacing
                starIdx++
            }
        }
    }

    private fun drawFourPointStar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        rotDeg: Float,
        paint: Paint
    ) {
        val inner = radius * 0.24f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotDeg)
        scratchPath2.reset()
        scratchPath2.moveTo(0f, -radius)
        scratchPath2.lineTo(inner, -inner)
        scratchPath2.lineTo(radius, 0f)
        scratchPath2.lineTo(inner, inner)
        scratchPath2.lineTo(0f, radius)
        scratchPath2.lineTo(-inner, inner)
        scratchPath2.lineTo(-radius, 0f)
        scratchPath2.lineTo(-inner, -inner)
        scratchPath2.close()
        canvas.drawPath(scratchPath2, paint)
        canvas.restore()
    }

    private fun drawChromaticFlow(
        canvas: Canvas,
        stroke: Stroke,
        baseColor: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        Color.colorToHSV(baseColor, scratchHsv)
        val startHue = scratchHsv[0]
        val sat = scratchHsv[1].coerceAtLeast(0.76f)
        val value = scratchHsv[2].coerceAtLeast(0.84f)
        strokePaint.pathEffect = null

        populateRibbonSamples(
            stroke = stroke,
            baseColor = baseColor,
            baseAlpha = baseAlpha,
            radiusProvider = { p, _, _ ->
                segmentWidth(
                    baseSize = stroke.baseSize,
                    pressure = p,
                    tilt = 0f,
                    pressureWeight = 0.75f,
                    tiltStrength = 0f,
                    pressureToSize = stroke.pressureToSize
                ) * 0.5f
            },
            colorProvider = { arcLen ->
                scratchHsv[0] = ((startHue + arcLen * 0.45f - loopPhase * 360f) % 360f + 360f) % 360f
                scratchHsv[1] = sat
                scratchHsv[2] = value
                Color.HSVToColor(255, scratchHsv)
            }
        )
        renderRibbonSamples(canvas)

        if (activePoints.size >= 2) {
            // Silky inner sheen
            buildSmoothPath(activePoints, scratchPath)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = max(1.2f, stroke.baseSize * 0.22f)
            strokePaint.alpha = (baseAlpha * 0.34f).roundToInt()
            canvas.drawPath(scratchPath, strokePaint)
        }
    }

    private fun drawBubblePop(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        val arc = totalArcLength()
        val spacing = max(max(12f, stroke.baseSize * 1.15f), arc / 48f)
        val twoPi = (2.0 * PI).toFloat()
        var nextDist = 0f
        var idx = 0

        for (i in 0 until activePoints.size) {
            val pt = activePoints[i]
            if (pt.arcLen >= nextDist || i == activePoints.lastIndex) {
                val pulse = 0.75f + 0.32f * sin(loopPhase * twoPi + idx * 0.9f)
                val r = max(3.5f, stroke.baseSize * 0.48f * (0.4f + 0.7f * pt.pressure) * pulse)
                val bobX = cos(loopPhase * twoPi + idx * 1.1f) * stroke.baseSize * 0.14f
                val bobY = sin(loopPhase * twoPi + idx * 1.4f) * stroke.baseSize * 0.18f
                val bx = pt.x + bobX
                val by = pt.y + bobY

                fillPaint.color = color
                fillPaint.alpha = (baseAlpha * 0.24f).roundToInt()
                canvas.drawCircle(bx, by, r, fillPaint)

                strokePaint.pathEffect = null
                strokePaint.color = color
                strokePaint.strokeWidth = max(1.5f, r * 0.17f)
                strokePaint.alpha = (baseAlpha * 0.92f).roundToInt()
                canvas.drawCircle(bx, by, r, strokePaint)

                fillPaint.color = Color.WHITE
                fillPaint.alpha = (baseAlpha * 0.85f).roundToInt()
                canvas.drawCircle(bx - r * 0.34f, by - r * 0.34f, max(1.2f, r * 0.20f), fillPaint)
                fillPaint.alpha = (baseAlpha * 0.50f).roundToInt()
                canvas.drawCircle(bx + r * 0.28f, by + r * 0.30f, max(0.8f, r * 0.10f), fillPaint)

                nextDist = pt.arcLen + spacing
                idx++
            }
        }
    }

    private fun drawMarchingStitch(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        val dashOn = max(4f, stroke.baseSize * 1.4f)
        val dashOff = max(4f, stroke.baseSize * 1.05f)
        val cycleLen = dashOn + dashOff
        stitchIntervals[0] = dashOn
        stitchIntervals[1] = dashOff
        strokePaint.color = color
        strokePaint.alpha = baseAlpha
        strokePaint.strokeWidth = max(2f, stroke.baseSize * 0.58f)
        strokePaint.pathEffect = DashPathEffect(stitchIntervals, -loopPhase * cycleLen * 2f)
        buildSmoothPath(activePoints, scratchPath)
        canvas.drawPath(scratchPath, strokePaint)
        strokePaint.pathEffect = null
    }

    private fun drawFlameEmber(
        canvas: Canvas,
        stroke: Stroke,
        baseColor: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        val twoPi = (2.0 * PI).toFloat()
        val flicker = 0.85f + 0.15f * sin(loopPhase * twoPi * 3f)
        buildSmoothPath(activePoints, scratchPath)
        strokePaint.pathEffect = null

        // Outer wide flame glow
        strokePaint.color = baseColor
        strokePaint.strokeWidth = stroke.baseSize * 1.9f * flicker
        strokePaint.alpha = (baseAlpha * 0.24f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        // Mid flame tongue
        strokePaint.strokeWidth = stroke.baseSize * 1.12f
        strokePaint.alpha = (baseAlpha * 0.78f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        // Hot luminous core
        strokePaint.color = blendWarmCore(baseColor)
        strokePaint.strokeWidth = stroke.baseSize * 0.46f
        strokePaint.alpha = (baseAlpha * 0.94f).roundToInt()
        canvas.drawPath(scratchPath, strokePaint)

        // Rising embers
        val arc = totalArcLength()
        val spacing = max(max(16f, stroke.baseSize * 1.35f), arc / 40f)
        var nextDist = 0f
        var emberIdx = 0
        for (i in 0 until activePoints.size) {
            val pt = activePoints[i]
            if (pt.arcLen >= nextDist) {
                val lifeOffset = (MotionMath.deterministicHash(stroke.seed, emberIdx, 17) + 1f) * 0.5f
                val life = ((loopPhase + lifeOffset) % 1f + 1f) % 1f
                val driftX = sin(life * twoPi + emberIdx) * stroke.baseSize * 0.48f
                val driftY = -life * stroke.baseSize * 3.2f
                val r = max(1.4f, stroke.baseSize * 0.24f * (1f - life * 0.75f))

                fillPaint.color = if (life < 0.45f) Color.rgb(255, 228, 150) else baseColor
                fillPaint.alpha = (baseAlpha * (1f - life) * 0.92f).roundToInt().coerceIn(0, 255)
                canvas.drawCircle(pt.x + driftX, pt.y + driftY, r, fillPaint)

                nextDist = pt.arcLen + spacing
                emberIdx++
            }
        }
    }

    private fun drawOrbitRibbon(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int,
        loopPhase: Float
    ) {
        if (activePoints.size == 1) {
            fillPaint.color = color
            fillPaint.alpha = baseAlpha
            canvas.drawCircle(activePoints[0].x, activePoints[0].y, stroke.baseSize * 0.5f, fillPaint)
            return
        }

        val amp = max(5f, stroke.baseSize * 0.65f * stroke.wiggleIntensity)
        val twoPi = (2.0 * PI).toFloat()
        val n = activePoints.size

        scratchPath.reset()
        scratchPath2.reset()

        var prevAx = 0f
        var prevAy = 0f
        var prevBx = 0f
        var prevBy = 0f
        for (i in 0 until n) {
            val pt = activePoints[i]
            val next = activePoints[min(i + 1, n - 1)]
            val prev = activePoints[max(i - 1, 0)]
            val tx = next.x - prev.x
            val ty = next.y - prev.y
            val len = hypot(tx.toDouble(), ty.toDouble()).toFloat().coerceAtLeast(0.001f)
            val nx = -ty / len
            val ny = tx / len

            val phase = pt.arcLen * 0.055f - loopPhase * twoPi
            val offset = sin(phase) * amp
            val ax = pt.x + nx * offset
            val ay = pt.y + ny * offset
            val bx = pt.x - nx * offset
            val by = pt.y - ny * offset

            when (i) {
                0 -> {
                    scratchPath.moveTo(ax, ay)
                    scratchPath2.moveTo(bx, by)
                }
                1 -> {
                    if (n == 2) {
                        scratchPath.lineTo(ax, ay)
                        scratchPath2.lineTo(bx, by)
                    }
                }
                else -> {
                    scratchPath.quadTo(prevAx, prevAy, (prevAx + ax) * 0.5f, (prevAy + ay) * 0.5f)
                    scratchPath2.quadTo(prevBx, prevBy, (prevBx + bx) * 0.5f, (prevBy + by) * 0.5f)
                    if (i == n - 1) {
                        scratchPath.lineTo(ax, ay)
                        scratchPath2.lineTo(bx, by)
                    }
                }
            }
            prevAx = ax
            prevAy = ay
            prevBx = bx
            prevBy = by
        }

        // Ribbon A (primary)
        strokePaint.pathEffect = null
        strokePaint.color = color
        strokePaint.strokeWidth = max(2f, stroke.baseSize * 0.55f)
        strokePaint.alpha = baseAlpha
        canvas.drawPath(scratchPath, strokePaint)

        // Ribbon B (lighter luminous companion)
        strokePaint.color = blendWarmCore(color)
        strokePaint.strokeWidth = max(1.6f, stroke.baseSize * 0.36f)
        strokePaint.alpha = (baseAlpha * 0.85f).roundToInt()
        canvas.drawPath(scratchPath2, strokePaint)
    }

    private fun blendWarmCore(color: Int): Int {
        val r = (Color.red(color) + 255) / 2
        val g = (Color.green(color) + 224) / 2
        val b = (Color.blue(color) + 150) / 2
        return Color.rgb(r, g, b)
    }

    private fun drawPixelRetro(
        canvas: Canvas,
        stroke: Stroke,
        color: Int,
        baseAlpha: Int
    ) {
        val cell = max(4f, stroke.baseSize * 0.65f)
        fillPaint.color = color
        fillPaint.alpha = baseAlpha

        var lastGx = Int.MIN_VALUE
        var lastGy = Int.MIN_VALUE

        for (i in 0 until activePoints.size) {
            val a = activePoints[i]
            val b = if (i + 1 < activePoints.size) activePoints[i + 1] else a
            val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            val steps = max(1, ceil((dist / (cell * 0.5f)).toDouble()).toInt()).coerceAtMost(24)
            for (s in 0..steps) {
                val u = if (steps == 0) 0f else s.toFloat() / steps.toFloat()
                val px = a.x + (b.x - a.x) * u
                val py = a.y + (b.y - a.y) * u
                val gx = floor(px / cell).toInt()
                val gy = floor(py / cell).toInt()
                if (gx != lastGx || gy != lastGy) {
                    canvas.drawRect(gx * cell, gy * cell, (gx + 1) * cell, (gy + 1) * cell, fillPaint)
                    lastGx = gx
                    lastGy = gy
                }
            }
        }
    }

    private fun drawEraser(canvas: Canvas, stroke: Stroke, soft: Boolean) {
        if (activePoints.size == 1) {
            val pt = activePoints[0]
            val w = segmentWidth(stroke.baseSize, pt.pressure, pt.tilt, 0.65f, 0f, stroke.pressureToSize)
            if (soft) {
                clearFillPaint.alpha = (stroke.opacity * 95f).roundToInt().coerceIn(0, 255)
                canvas.drawCircle(pt.x, pt.y, w * 0.72f, clearFillPaint)
            }
            clearFillPaint.alpha = (stroke.opacity * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(pt.x, pt.y, w * (if (soft) 0.42f else 0.5f), clearFillPaint)
            return
        }

        if (soft) {
            buildSmoothPath(activePoints, scratchPath)
            clearPaint.strokeWidth = stroke.baseSize * 1.45f
            clearPaint.alpha = (stroke.opacity * 95f).roundToInt().coerceIn(0, 255)
            canvas.drawPath(scratchPath, clearPaint)

            clearPaint.strokeWidth = stroke.baseSize * 0.85f
            clearPaint.alpha = (stroke.opacity * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawPath(scratchPath, clearPaint)
            return
        }

        val eraseAlpha = (stroke.opacity * 255f).roundToInt().coerceIn(0, 255)
        if (eraseAlpha >= 253 && stroke.pressureToSize) {
            populateRibbonSamples(
                stroke = stroke,
                baseColor = Color.BLACK,
                baseAlpha = eraseAlpha,
                radiusProvider = { p, _, _ ->
                    segmentWidth(stroke.baseSize, p, 0f, 0.65f, 0f, true) * 0.5f
                }
            )
            val m = ribbonSamples.size
            if (m == 0) return
            if (m == 1) {
                val s0 = ribbonSamples[0]
                clearFillPaint.alpha = eraseAlpha
                canvas.drawCircle(s0.x, s0.y, s0.radius, clearFillPaint)
                return
            }
            clearPaint.alpha = 255
            var prev = ribbonSamples[0]
            for (k in 1 until m) {
                val curr = ribbonSamples[k]
                clearPaint.strokeWidth = prev.radius + curr.radius
                canvas.drawLine(prev.x, prev.y, curr.x, curr.y, clearPaint)
                prev = curr
            }
            return
        }
        buildSmoothPath(activePoints, scratchPath)
        clearPaint.strokeWidth = stroke.baseSize
        clearPaint.alpha = eraseAlpha
        canvas.drawPath(scratchPath, clearPaint)
    }

    private fun buildSmoothPath(
        points: List<ResolvedPoint>,
        outPath: Path,
        dx: Float = 0f,
        dy: Float = 0f
    ) {
        outPath.reset()
        if (points.isEmpty()) return
        val p0 = points[0]
        outPath.moveTo(p0.x + dx, p0.y + dy)
        if (points.size == 1) {
            outPath.lineTo(p0.x + dx + 0.1f, p0.y + dy + 0.1f)
            return
        }
        if (points.size == 2) {
            outPath.lineTo(points[1].x + dx, points[1].y + dy)
            return
        }
        for (i in 1 until points.size - 1) {
            val curr = points[i]
            val next = points[i + 1]
            val mx = (curr.x + next.x) * 0.5f + dx
            val my = (curr.y + next.y) * 0.5f + dy
            outPath.quadTo(curr.x + dx, curr.y + dy, mx, my)
        }
        val last = points.last()
        outPath.lineTo(last.x + dx, last.y + dy)
    }
}
