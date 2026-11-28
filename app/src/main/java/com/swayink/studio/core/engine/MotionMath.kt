package com.swayink.studio.core.engine

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

data class LayerBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerY: Float get() = (minY + maxY) * 0.5f
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY
}

data class LayerTransform(
    val pivotX: Float,
    val pivotY: Float,
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    val rotationDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f
)

object MotionMath {
    private const val TWO_PI = (2.0 * PI).toFloat()
    private const val F_PI = PI.toFloat()

    /**
     * Bit-mixed deterministic hash in [-1f, 1f].
     */
    fun deterministicHash(seed: Int, index: Int, bucket: Int): Float {
        var h = seed
        h = h xor (index * 374761393)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (bucket * 668265263)
        h = (h xor (h ushr 16)) * -2048144789
        h = h xor (h ushr 13)
        val normalized = (h and 0x00FFFFFF).toFloat() / 0x00FFFFFF.toFloat()
        return normalized * 2f - 1f
    }

    /**
     * Smooth spatially-filtered boil displacement in pixels.
     * Loops deterministically over [loopFrames] buckets at [boilFps].
     */
    fun boilOffset(
        seed: Int,
        pointIndex: Int,
        timeSec: Float,
        boilFps: Int,
        loopFrames: Int,
        amplitudePx: Float
    ): Pair<Float, Float> {
        if (amplitudePx <= 0.001f || boilFps <= 0 || loopFrames <= 1) {
            return 0f to 0f
        }
        val rawFrame = floor(timeSec * boilFps).toInt()
        val bucket = ((rawFrame % loopFrames) + loopFrames) % loopFrames

        val bx0 = bucket * 2
        val by0 = bucket * 2 + 1

        val dx = (
            0.25f * deterministicHash(seed, pointIndex - 1, bx0) +
                0.50f * deterministicHash(seed, pointIndex, bx0) +
                0.25f * deterministicHash(seed, pointIndex + 1, bx0)
            ) * amplitudePx

        val dy = (
            0.25f * deterministicHash(seed, pointIndex - 1, by0) +
                0.50f * deterministicHash(seed, pointIndex, by0) +
                0.25f * deterministicHash(seed, pointIndex + 1, by0)
            ) * amplitudePx

        return dx to dy
    }

    /**
     * Zero-allocation variant of [boilOffset].
     */
    fun boilOffsetInto(
        seed: Int,
        pointIndex: Int,
        timeSec: Float,
        boilFps: Int,
        loopFrames: Int,
        amplitudePx: Float,
        outXY: FloatArray
    ) {
        if (amplitudePx <= 0.001f || boilFps <= 0 || loopFrames <= 1) {
            outXY[0] = 0f
            outXY[1] = 0f
            return
        }
        val rawFrame = floor(timeSec * boilFps).toInt()
        val bucket = ((rawFrame % loopFrames) + loopFrames) % loopFrames
        val bx0 = bucket * 2
        val by0 = bucket * 2 + 1

        outXY[0] = (
            0.25f * deterministicHash(seed, pointIndex - 1, bx0) +
                0.50f * deterministicHash(seed, pointIndex, bx0) +
                0.25f * deterministicHash(seed, pointIndex + 1, bx0)
            ) * amplitudePx

        outXY[1] = (
            0.25f * deterministicHash(seed, pointIndex - 1, by0) +
                0.50f * deterministicHash(seed, pointIndex, by0) +
                0.25f * deterministicHash(seed, pointIndex + 1, by0)
            ) * amplitudePx
    }

    /**
     * Spatially continuous organic boil displacement along stroke arc-length.
     * Avoids jagged per-vertex noise by interpolating smoothly across spaced knots.
     */
    fun smoothBoilOffsetInto(
        seed: Int,
        arcLen: Float,
        knotSpacingPx: Float,
        timeSec: Float,
        boilFps: Int,
        loopFrames: Int,
        amplitudePx: Float,
        outXY: FloatArray
    ) {
        if (amplitudePx <= 0.001f || boilFps <= 0 || loopFrames <= 1 || knotSpacingPx <= 0.01f) {
            outXY[0] = 0f
            outXY[1] = 0f
            return
        }
        val rawFrame = floor(timeSec * boilFps).toInt()
        val bucket = ((rawFrame % loopFrames) + loopFrames) % loopFrames
        val bx0 = bucket * 2
        val by0 = bucket * 2 + 1

        val knotPos = arcLen / knotSpacingPx
        val k0 = floor(knotPos).toInt()
        val t = (knotPos - k0).coerceIn(0f, 1f)
        val smoothT = t * t * (3f - 2f * t)

        val x0 = deterministicHash(seed, k0, bx0)
        val x1 = deterministicHash(seed, k0 + 1, bx0)
        val y0 = deterministicHash(seed, k0, by0)
        val y1 = deterministicHash(seed, k0 + 1, by0)

        outXY[0] = (x0 + (x1 - x0) * smoothT) * amplitudePx
        outXY[1] = (y0 + (y1 - y0) * smoothT) * amplitudePx
    }

    fun computeLayerBounds(layer: DrawingLayer): LayerBounds? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var found = false

        for (stroke in layer.strokes) {
            if (stroke.isEraser) continue
            for (pt in stroke.points) {
                found = true
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
            }
        }
        val img = layer.image
        if (img != null) {
            val cx = img.x + img.width * 0.5f
            val cy = img.y + img.height * 0.5f
            val halfW = img.width * img.scale * 0.5f
            val halfH = img.height * img.scale * 0.5f
            found = true
            if (cx - halfW < minX) minX = cx - halfW
            if (cy - halfH < minY) minY = cy - halfH
            if (cx + halfW > maxX) maxX = cx + halfW
            if (cy + halfH > maxY) maxY = cy + halfH
        }
        return if (found) LayerBounds(minX, minY, maxX, maxY) else null
    }

    fun resolvePivot(
        layer: DrawingLayer,
        canvasWidth: Int,
        canvasHeight: Int
    ): Pair<Float, Float> {
        return when (layer.motion.pivotMode) {
            PivotMode.CANVAS_CENTER -> (canvasWidth * 0.5f) to (canvasHeight * 0.5f)
            PivotMode.CUSTOM -> layer.motion.pivotX to layer.motion.pivotY
            PivotMode.AUTO_CENTER -> {
                val bounds = computeLayerBounds(layer)
                if (bounds != null) {
                    bounds.centerX to bounds.centerY
                } else {
                    (canvasWidth * 0.5f) to (canvasHeight * 0.5f)
                }
            }
        }
    }

    fun evaluateWave(theta: Float, easing: MotionEasing): Float {
        return when (easing) {
            MotionEasing.SINE -> sin(theta)
            MotionEasing.SPRING -> 0.85f * sin(theta) + 0.15f * sin(3f * theta)
            MotionEasing.LINEAR -> (2f / F_PI) * asin(sin(theta).coerceIn(-1f, 1f))
            MotionEasing.SNAP -> {
                val denom = tanh(2.4)
                (tanh(2.4 * sin(theta).toDouble()) / denom).toFloat()
            }
        }
    }

    /**
     * Evaluates all active transform effects stacked around the layer's resolved pivot.
     * Guarantees exact loop continuity between timeSec = 0f and timeSec = loopDurationSec
     * when cyclesPerLoop is a positive integer.
     */
    fun evaluateLayerTransform(
        layer: DrawingLayer,
        timeSec: Float,
        loopDurationSec: Float,
        canvasWidth: Int,
        canvasHeight: Int
    ): LayerTransform {
        val (pivotX, pivotY) = resolvePivot(layer, canvasWidth, canvasHeight)
        val effects = layer.motion.effects
        if (effects.isEmpty() || loopDurationSec <= 0.001f) {
            return LayerTransform(pivotX = pivotX, pivotY = pivotY)
        }

        val normalizedLoop = (((timeSec / loopDurationSec) % 1f) + 1f) % 1f
        var tx = 0f
        var ty = 0f
        var rotDeg = 0f
        var sx = 1f
        var sy = 1f

        for (effect in effects) {
            if (!effect.enabled) continue
            val cycles = max(1, effect.cyclesPerLoop)
            val dir = if (effect.reverseDirection) -1f else 1f
            val cyclePos = (((normalizedLoop * cycles + effect.phaseDeg / 360f) % 1f) + 1f) % 1f
            val theta = TWO_PI * cyclePos
            val wave = evaluateWave(theta, effect.easing)

            when (effect.type) {
                MotionEffectType.SWING -> {
                    rotDeg += wave * effect.intensity * dir
                }

                MotionEffectType.BOUNCE -> {
                    val arc = 4f * cyclePos * (1f - cyclePos)
                    val shapedArc = when (effect.easing) {
                        MotionEasing.SINE -> sin(F_PI * cyclePos)
                        MotionEasing.SPRING -> sin(F_PI * cyclePos).pow(0.82f)
                        MotionEasing.LINEAR -> 1f - kotlin.math.abs(2f * cyclePos - 1f)
                        MotionEasing.SNAP -> arc
                    }
                    ty -= shapedArc * effect.intensity
                    if (effect.squashStretch > 0.001f) {
                        val impact = (1f - sin(F_PI * cyclePos)).coerceIn(0f, 1f).pow(3f)
                        val stretch = impact * effect.squashStretch
                        sx *= (1f + 0.25f * stretch).coerceAtLeast(0.4f)
                        sy *= (1f - 0.22f * stretch).coerceAtLeast(0.4f)
                    }
                }

                MotionEffectType.ZOOM_PULSE -> {
                    val factor = (1f + wave * effect.intensity).coerceIn(0.15f, 3.0f)
                    sx *= factor
                    sy *= factor
                }

                MotionEffectType.FLOAT -> {
                    ty += -sin(theta) * effect.intensity * 0.7f
                    tx += cos(theta) * effect.intensity * 0.35f * dir
                    rotDeg += sin(theta) * min(8f, effect.intensity * 0.08f) * dir
                }

                MotionEffectType.SHAKE -> {
                    val dx = (
                        0.50f * sin(3f * theta) +
                            0.30f * cos(7f * theta) +
                            0.20f * sin(11f * theta)
                        ) * effect.intensity
                    val dy = (
                        0.50f * cos(5f * theta) +
                            0.30f * sin(9f * theta) +
                            0.20f * cos(13f * theta)
                        ) * effect.intensity
                    tx += dx
                    ty += dy
                }

                MotionEffectType.SPIN -> {
                    rotDeg += cyclePos * 360f * dir
                }

                MotionEffectType.ORBIT -> {
                    val angle = theta * dir
                    tx += cos(angle) * effect.intensity
                    ty += sin(angle) * effect.intensity
                }
            }
        }

        return LayerTransform(
            pivotX = pivotX,
            pivotY = pivotY,
            translateX = tx,
            translateY = ty,
            rotationDeg = rotDeg,
            scaleX = sx,
            scaleY = sy
        )
    }
}
