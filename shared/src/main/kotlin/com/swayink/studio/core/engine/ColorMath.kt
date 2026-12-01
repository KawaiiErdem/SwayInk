package com.swayink.studio.core.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin RGB <-> HSV color conversions without android.* dependencies.
 */
object ColorMath {

    fun argbToHsv(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        var hue = when {
            delta < 1e-6f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (hue < 0f) hue += 360f

        val sat = if (maxC <= 1e-6f) 0f else delta / maxC
        return floatArrayOf(hue.coerceIn(0f, 359.999f), sat.coerceIn(0f, 1f), maxC.coerceIn(0f, 1f))
    }

    fun hsvToArgb(h: Float, s: Float, v: Float, alpha: Int = 255): Int {
        val hue = (((h % 360f) + 360f) % 360f)
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)

        val c = value * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = value - c

        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val a = alpha.coerceIn(0, 255)
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
