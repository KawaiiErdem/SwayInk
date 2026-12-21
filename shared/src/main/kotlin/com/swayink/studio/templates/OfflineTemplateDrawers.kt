package com.swayink.studio.templates

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal object OfflineTemplateDrawers {
    private const val INK = TemplateOp.DEFAULT_LINE_INK
    private const val GUIDE = TemplateOp.GUIDE_INK
    private const val SOFT = TemplateOp.SOFT_GUIDE_INK

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float, c: Int = INK, w: Float = 4f, dashed: Boolean = false) =
        TemplateOp.Line(x1, y1, x2, y2, c, w, dashed = dashed)

    private fun circle(cx: Float, cy: Float, r: Float, c: Int = INK, w: Float = 4f, fill: Int? = null, dashed: Boolean = false) =
        TemplateOp.Circle(cx, cy, r, c, w, fill, dashed)

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, c: Int = INK, w: Float = 4f, fill: Int? = null, dashed: Boolean = false) =
        TemplateOp.Ellipse(cx, cy, rx, ry, c, w, fill, dashed)

    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float = 0f, c: Int = INK, sw: Float = 4f, fill: Int? = null, dashed: Boolean = false) =
        TemplateOp.Rect(x, y, w, h, r, c, sw, fill, dashed)

    private fun arc(cx: Float, cy: Float, rx: Float, ry: Float, start: Float, sweep: Float, c: Int = INK, w: Float = 4f) =
        TemplateOp.Arc(cx, cy, rx, ry, start, sweep, c, w)

    private fun poly(pts: List<Pair<Float, Float>>, closed: Boolean = true, c: Int = INK, w: Float = 4f, fill: Int? = null, dashed: Boolean = false) =
        TemplateOp.Polyline(pts, closed, c, w, fill, dashed)

    private fun quad(x1: Float, y1: Float, cx: Float, cy: Float, x2: Float, y2: Float, c: Int = INK, w: Float = 4f) =
        TemplateOp.Quad(x1, y1, cx, cy, x2, y2, c, w)

    private fun regularPoly(cx: Float, cy: Float, r: Float, sides: Int, rotDeg: Float = -90f, c: Int = INK, w: Float = 4f): TemplateOp.Polyline {
        val pts = (0 until sides).map { i ->
            val a = ((rotDeg + 360f * i / sides) * PI / 180.0)
            (cx + (r * cos(a)).toFloat()) to (cy + (r * sin(a)).toFloat())
        }
        return poly(pts, closed = true, c = c, w = w)
    }

    private fun starPoly(cx: Float, cy: Float, rOuter: Float, rInner: Float, points: Int, rotDeg: Float = -90f, c: Int = INK, w: Float = 4f): TemplateOp.Polyline {
        val pts = (0 until points * 2).map { i ->
            val r = if (i % 2 == 0) rOuter else rInner
            val a = ((rotDeg + 180f * i / points) * PI / 180.0)
            (cx + (r * cos(a)).toFloat()) to (cy + (r * sin(a)).toFloat())
        }
        return poly(pts, closed = true, c = c, w = w)
    }

    // =========================================================================
    // 1. ANIME & KARAKTER (70)
    // =========================================================================
    fun animeHead(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 440f
        val rx = when (variant % 4) { 0 -> 215f; 1 -> 235f; 2 -> 195f; else -> 225f }
        val jawDrop = when (variant) { 8 -> 175f; 9 -> 285f; 10 -> 260f; 11 -> 210f; 12 -> 255f; else -> 240f }
        val yaw = when (variant) { 1 -> -75f; 2 -> 75f; 3 -> -135f; 4 -> 135f; 7 -> 30f; else -> 0f }
        val pitch = when (variant) { 5 -> 55f; 6 -> -55f; else -> 0f }

        // Loomis cranium sphere
        ops += circle(cx, cy, rx, GUIDE, 3.5f, dashed = true)
        ops += ellipse(cx + yaw * 0.4f, cy + pitch * 0.35f, rx * 0.92f, rx * 0.98f, SOFT, 2.5f, dashed = true)
        // Side ear plane ellipse
        if (variant in 1..4) {
            val sideX = if (yaw < 0) cx + rx * 0.62f else cx - rx * 0.62f
            ops += ellipse(sideX, cy + 12f, rx * 0.34f, rx * 0.56f, SOFT, 2.5f, dashed = true)
        }
        // Centerline & brow/eye/nose/mouth guides
        ops += quad(cx + yaw * 0.1f, cy - rx * 1.05f, cx + yaw * 0.85f, cy + pitch * 0.5f, cx + yaw * 0.52f, cy + jawDrop, GUIDE, 3.2f)
        val eyeY = cy + 28f + pitch * 0.75f
        val browY = eyeY - 62f
        val noseY = eyeY + 86f
        val mouthY = eyeY + 138f
        ops += quad(cx - rx * 0.98f, eyeY, cx + yaw * 0.55f, eyeY + pitch * 0.25f, cx + rx * 0.98f, eyeY, GUIDE, 3f)
        ops += line(cx - rx * 0.85f, browY, cx + rx * 0.85f, browY, SOFT, 2f, dashed = true)
        ops += line(cx - rx * 0.55f, noseY, cx + rx * 0.55f, noseY, SOFT, 2f, dashed = true)
        ops += line(cx - rx * 0.45f, mouthY, cx + rx * 0.45f, mouthY, SOFT, 2f, dashed = true)

        // Crisp jawline contour
        val chinX = cx + yaw * 0.52f
        val chinY = cy + jawDrop
        val leftCheekX = cx - rx * (if (yaw < 0) 0.72f else 0.92f)
        val rightCheekX = cx + rx * (if (yaw > 0) 0.72f else 0.92f)
        ops += quad(leftCheekX, cy + 10f, leftCheekX + 18f, cy + jawDrop * 0.72f, chinX, chinY, INK, 5f)
        ops += quad(rightCheekX, cy + 10f, rightCheekX - 18f, cy + jawDrop * 0.72f, chinX, chinY, INK, 5f)
        ops += arc(cx, cy, rx, rx, 195f, 150f, INK, 4.5f)
        // Ears
        if (yaw >= -40f) ops += arc(cx - rx * 0.98f, cy + 45f, 28f, 48f, 95f, 180f, INK, 4f)
        if (yaw <= 40f) ops += arc(cx + rx * 0.98f, cy + 45f, 28f, 48f, -85f, 180f, INK, 4f)
        // Neck & shoulders
        val neckW = if (variant == 8) 38f else 54f
        ops += line(cx - neckW, chinY - 22f, cx - neckW - 8f, chinY + 125f, INK, 4.5f)
        ops += line(cx + neckW, chinY - 22f, cx + neckW + 8f, chinY + 125f, INK, 4.5f)
        ops += quad(cx - neckW - 8f, chinY + 105f, cx - 175f, chinY + 128f, cx - 265f, chinY + 195f, INK, 4.5f)
        ops += quad(cx + neckW + 8f, chinY + 105f, cx + 175f, chinY + 128f, cx + 265f, chinY + 195f, INK, 4.5f)
        // Suggested eye ellipses
        if (variant != 3 && variant != 4) {
            val spread = 88f
            val eSizeX = if (variant == 8) 46f else 40f
            val eSizeY = if (variant == 8) 48f else 34f
            ops += ellipse(cx - spread + yaw * 0.4f, eyeY, eSizeX, eSizeY, SOFT, 2.8f)
            ops += ellipse(cx + spread + yaw * 0.4f, eyeY, eSizeX, eSizeY, SOFT, 2.8f)
        } else {
            val px = if (variant == 3) cx - rx * 0.55f else cx + rx * 0.55f
            ops += ellipse(px, eyeY, 26f, 36f, SOFT, 2.8f)
        }
        return ops
    }

    fun animeEye(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 512f
        val open = variant != 5 && variant != 13
        val sharp = variant == 1 || variant == 3 || variant == 7
        val wide = variant == 0 || variant == 6 || variant == 11
        val rx = if (wide) 220f else if (sharp) 235f else 210f
        val ry = if (wide) 145f else if (sharp) 95f else 120f

        // Brow
        val browOffset = when (variant) { 6 -> 205f; 7 -> 145f; else -> 175f }
        val browTilt = when (variant) { 7 -> 35f; 4 -> -25f; else -> -8f }
        ops += quad(cx - rx * 1.05f, cy - browOffset + browTilt, cx, cy - browOffset - 38f, cx + rx * 1.05f, cy - browOffset - browTilt * 0.5f, INK, 8f)

        if (!open) {
            ops += quad(cx - rx, cy + 12f, cx, cy - (if (variant == 5) 95f else -75f), cx + rx, cy + 12f, INK, 11f)
            ops += line(cx - rx * 0.7f, cy + 20f, cx - rx * 0.9f, cy + 62f, INK, 5f)
            ops += line(cx + rx * 0.7f, cy + 20f, cx + rx * 0.9f, cy + 62f, INK, 5f)
            return ops
        }

        // Upper lid heavy stroke
        val lidPeak = if (sharp) -ry * 0.85f else -ry * 1.15f
        ops += quad(cx - rx, cy + 20f, cx - rx * 0.1f, cy + lidPeak, cx + rx, cy + 10f, INK, 16f)
        ops += quad(cx - rx * 0.85f, cy - 22f, cx, cy + lidPeak - 36f, cx + rx * 0.85f, cy - 28f, INK, 4f)
        // Lower lid
        ops += quad(cx - rx * 0.72f, cy + ry * 0.88f, cx, cy + ry * 1.1f, cx + rx * 0.78f, cy + ry * 0.82f, INK, 7f)
        // Crease & eyelashes
        val lashCount = if (variant == 9 || variant == 0) 6 else 3
        for (i in 0 until lashCount) {
            val t = i.toFloat() / lashCount
            val lx = cx + rx * (0.45f + t * 0.55f)
            val ly = cy - ry * (0.65f - t * 0.5f)
            ops += line(lx, ly, lx + 42f + i * 8f, ly - 32f + i * 10f, INK, 5.5f)
        }
        // Iris & pupil
        val irisRx = if (wide) 118f else if (sharp) 95f else 108f
        val irisRy = if (wide) 132f else if (sharp) 96f else 118f
        ops += ellipse(cx, cy + 12f, irisRx, irisRy, INK, 6.5f)
        ops += ellipse(cx, cy + 16f, irisRx * 0.45f, irisRy * 0.46f, INK, 5f, fill = INK)
        // Highlights
        ops += circle(cx - irisRx * 0.36f, cy - irisRy * 0.24f, if (variant == 10) 28f else 24f, INK, 3f, fill = TemplateOp.PAPER_WHITE)
        if (variant == 10 || variant == 0 || variant == 11) {
            ops += circle(cx + irisRx * 0.34f, cy + irisRy * 0.28f, 15f, INK, 2.5f, fill = TemplateOp.PAPER_WHITE)
        }
        if (variant == 8) {
            // Tears
            ops += quad(cx - rx * 0.6f, cy + ry * 0.9f, cx - rx * 0.78f, cy + ry * 1.45f, cx - rx * 0.55f, cy + ry * 1.7f, GUIDE, 5f)
            ops += circle(cx - rx * 0.55f, cy + ry * 1.85f, 18f, GUIDE, 4f)
        }
        if (variant == 12) {
            // Glasses frame
            ops += rect(cx - rx - 48f, cy - ry - 48f, (rx + 48f) * 2f, (ry + 55f) * 2f, 44f, INK, 10f)
        }
        return ops
    }

    fun animeHairAndExpr(variant: Int): List<TemplateOp> {
        val ops = animeHead(if (variant % 3 == 0) 8 else 0).toMutableList()
        val cx = 512f
        val cy = 440f
        // Hair crown & bangs
        val spikeCount = 5 + (variant % 4) * 2
        val bangLen = when (variant % 5) { 0 -> 135f; 1 -> 170f; 2 -> 100f; 3 -> 195f; else -> 145f }
        for (i in 0 until spikeCount) {
            val t = -1f + 2f * i / (spikeCount - 1)
            val bx = cx + t * 185f
            val tipX = bx + (if (variant == 8) 38f else t * 20f)
            val tipY = cy - 165f + bangLen + ((i % 2) * 32f)
            ops += quad(bx - 24f, cy - 190f, bx - 6f, cy - 85f, tipX, tipY, INK, 5f)
            ops += quad(tipX, tipY, bx + 18f, cy - 85f, bx + 26f, cy - 190f, INK, 5f)
        }
        // Hair outer styles
        when (variant % 9) {
            0 -> { // Bob cut
                ops += quad(cx - 240f, cy - 10f, cx - 280f, cy + 200f, cx - 190f, cy + 310f, INK, 6f)
                ops += quad(cx + 240f, cy - 10f, cx + 280f, cy + 200f, cx + 190f, cy + 310f, INK, 6f)
            }
            1 -> { // Long wavy
                ops += quad(cx - 235f, cy, cx - 320f, cy + 260f, cx - 245f, cy + 470f, INK, 6f)
                ops += quad(cx + 235f, cy, cx + 320f, cy + 260f, cx + 245f, cy + 470f, INK, 6f)
            }
            2 -> { // Ponytail
                ops += quad(cx + 120f, cy - 210f, cx + 360f, cy - 220f, cx + 340f, cy + 220f, INK, 6f)
                ops += ellipse(cx + 135f, cy - 195f, 34f, 22f, INK, 5f)
            }
            3 -> { // Twin braids
                for (side in listOf(-1f, 1f)) {
                    for (k in 0..3) {
                        ops += ellipse(cx + side * 245f, cy + 80f + k * 78f, 34f, 44f, INK, 5f)
                    }
                }
            }
            4 -> { // Spiky shonen
                for (side in listOf(-1f, 1f)) {
                    ops += poly(listOf(
                        (cx + side * 165f) to (cy - 175f),
                        (cx + side * 320f) to (cy - 225f),
                        (cx + side * 255f) to (cy - 70f),
                        (cx + side * 340f) to (cy - 15f),
                        (cx + side * 225f) to (cy + 55f)
                    ), closed = false, c = INK, w = 6f)
                }
            }
            6 -> { // Top bun
                ops += circle(cx, cy - 295f, 88f, INK, 6f)
                ops += arc(cx, cy - 295f, 62f, 52f, 20f, 160f, INK, 4f)
            }
            7 -> { // Curly puffs
                for (a in 0..6) {
                    val ang = PI + a * PI / 6.0
                    ops += circle(cx + (255f * cos(ang)).toFloat(), cy + (235f * sin(ang)).toFloat(), 65f, INK, 5f)
                }
            }
            else -> {
                ops += quad(cx - 245f, cy - 15f, cx - 340f, cy + 120f, cx - 260f, cy + 280f, INK, 6f)
                ops += quad(cx + 245f, cy - 15f, cx + 340f, cy + 120f, cx + 260f, cy + 280f, INK, 6f)
            }
        }
        // Expression mouth override
        val mouthY = cy + 165f
        when (variant % 5) {
            0 -> ops += quad(cx - 42f, mouthY, cx, mouthY + 38f, cx + 42f, mouthY, INK, 5f)
            1 -> ops += quad(cx - 38f, mouthY + 22f, cx, mouthY - 12f, cx + 38f, mouthY + 22f, INK, 5f)
            2 -> ops += line(cx - 42f, mouthY + 6f, cx + 42f, mouthY - 4f, INK, 5.5f)
            3 -> ops += ellipse(cx, mouthY + 10f, 20f, 26f, INK, 5f)
            else -> ops += quad(cx - 32f, mouthY + 4f, cx + 8f, mouthY + 32f, cx + 44f, mouthY - 6f, INK, 5f)
        }
        return ops
    }

    fun poseMannequin(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val isChibi = variant in 8..10 || variant == 13
        val headR = if (isChibi) 118f else 66f
        val headY = if (isChibi) 275f else 170f
        val cx = 512f
        val torsoLen = if (isChibi) 210f else 265f
        val lean = when (variant) { 2 -> 68f; 3 -> 40f; 6 -> -32f; 7 -> 52f; 11 -> 80f; else -> 0f }
        val hipX = cx - lean * 0.45f
        val hipY = headY + headR + torsoLen
        val shoulderX = cx + lean * 0.35f
        val shoulderY = headY + headR + 42f

        // Head & cross guide
        ops += circle(cx + lean * 0.5f, headY, headR, INK, 5f)
        ops += line(cx + lean * 0.5f, headY - headR, cx + lean * 0.5f, headY + headR, GUIDE, 2.5f)
        ops += line(cx + lean * 0.5f - headR, headY + 10f, cx + lean * 0.5f + headR, headY + 10f, GUIDE, 2.5f)

        // Torso & pelvis blocks
        val sw = if (isChibi) 74f else 108f
        ops += line(cx + lean * 0.5f, headY + headR, shoulderX, shoulderY, INK, 5f)
        ops += line(shoulderX - sw, shoulderY, shoulderX + sw, shoulderY, INK, 6f)
        ops += line(hipX - sw * 0.72f, hipY, hipX + sw * 0.72f, hipY, INK, 6f)
        ops += line(shoulderX, shoulderY, hipX, hipY, GUIDE, 3.5f, dashed = true)
        ops += poly(listOf(
            (shoulderX - sw * 0.85f) to shoulderY,
            (shoulderX + sw * 0.85f) to shoulderY,
            (hipX + sw * 0.65f) to hipY,
            (hipX - sw * 0.65f) to hipY
        ), closed = true, c = INK, w = 4.5f)

        // Limb angles by pose
        val lArm = when (variant) { 5 -> (-110f to -130f); 7 -> (-95f to -40f); 3 -> (-130f to -115f); else -> (-45f to 135f) }
        val rArm = when (variant) { 2 -> (145f to 35f); 3 -> (125f to -105f); 5 -> (60f to 125f); else -> (45f to 135f) }
        val legScale = if (isChibi) 0.55f else 1f
        val lKnee = when (variant) { 2 -> (-115f to 95f); 3 -> (-85f to 65f); 4 -> (-125f to 15f); else -> (-48f to 180f) }
        val rKnee = when (variant) { 2 -> (125f to 60f); 3 -> (95f to 75f); 4 -> (125f to 15f); else -> (48f to 180f) }

        fun drawLimb(jx: Float, jy: Float, dx1: Float, dy1: Float, dx2: Float, dy2: Float) {
            val mx = jx + dx1
            val my = jy + dy1
            val ex = mx + dx2
            val ey = my + dy2
            ops += circle(jx, jy, 14f, GUIDE, 3f)
            ops += line(jx, jy, mx, my, INK, 5.5f)
            ops += circle(mx, my, 12f, GUIDE, 3f)
            ops += line(mx, my, ex, ey, INK, 5.5f)
            ops += circle(ex, ey, 16f, INK, 4f)
        }
        drawLimb(shoulderX - sw, shoulderY, lArm.first, lArm.second, lArm.first * 0.4f, if (variant == 5) -110f else 110f)
        drawLimb(shoulderX + sw, shoulderY, rArm.first, rArm.second, rArm.first * 0.4f, if (variant == 3) -95f else 110f)
        drawLimb(hipX - sw * 0.52f, hipY, lKnee.first * legScale, lKnee.second * legScale, -18f * legScale, 175f * legScale)
        drawLimb(hipX + sw * 0.52f, hipY, rKnee.first * legScale, rKnee.second * legScale, 18f * legScale, 175f * legScale)

        if (variant == 7) {
            // Sword line
            ops += line(shoulderX + sw + 65f, shoulderY + 125f, shoulderX + sw + 240f, shoulderY - 220f, INK, 8f)
            ops += line(shoulderX + sw + 40f, shoulderY + 110f, shoulderX + sw + 95f, shoulderY + 145f, INK, 8f)
        }
        return ops
    }

    fun handAndAccessory(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 540f
        when (variant % 7) {
            0, 1, 2, 5 -> { // Hand variants
                ops += rect(cx - 115f, cy - 30f, 230f, 225f, 62f, INK, 6f)
                val curl = variant % 7 == 1
                val peace = variant % 7 == 2
                val thumbUp = variant % 7 == 5
                for (i in 0..3) {
                    val fx = cx - 95f + i * 62f
                    val h = when {
                        curl -> 68f
                        peace && (i == 0 || i == 1) -> 270f
                        peace -> 72f
                        thumbUp -> 65f
                        else -> if (i == 1 || i == 2) 250f else 210f
                    }
                    val tilt = if (peace && i == 0) -28f else if (peace && i == 1) 28f else 0f
                    ops += quad(fx, cy - 15f, fx + tilt, cy - h, fx + 36f + tilt, cy - h, INK, 5f)
                    ops += line(fx + 36f + tilt, cy - h, fx + 38f, cy - 15f, INK, 5f)
                }
                if (thumbUp) {
                    ops += rect(cx - 175f, cy - 230f, 70f, 225f, 35f, INK, 5.5f)
                } else {
                    ops += quad(cx - 115f, cy + 95f, cx - 220f, cy + 15f, cx - 180f, cy - 65f, INK, 5.5f)
                    ops += quad(cx - 180f, cy - 65f, cx - 125f, cy - 45f, cx - 110f, cy + 35f, INK, 5f)
                }
            }
            3 -> { // Heart hands
                ops += arc(cx - 110f, cy - 55f, 120f, 120f, 180f, 180f, INK, 6f)
                ops += arc(cx + 110f, cy - 55f, 120f, 120f, 180f, 180f, INK, 6f)
                ops += quad(cx - 230f, cy - 55f, cx - 180f, cy + 160f, cx, cy + 290f, INK, 6f)
                ops += quad(cx + 230f, cy - 55f, cx + 180f, cy + 160f, cx, cy + 290f, INK, 6f)
            }
            4 -> { // Ribbon bow
                ops += poly(listOf(cx to cy, 230f to 360f, 250f to 660f), true, INK, 6f)
                ops += poly(listOf(cx to cy, 794f to 360f, 774f to 660f), true, INK, 6f)
                ops += circle(cx, cy, 58f, INK, 6f, TemplateOp.PAPER_WHITE)
                ops += poly(listOf((cx - 35f) to (cy + 50f), 320f to 830f, 435f to 780f, cx to (cy + 55f)), true, INK, 5.5f)
                ops += poly(listOf((cx + 35f) to (cy + 50f), 704f to 830f, 589f to 780f, cx to (cy + 55f)), true, INK, 5.5f)
            }
            else -> { // Cat ear headband / Fox mask / Glasses
                ops += arc(cx, cy + 120f, 255f, 275f, 195f, 150f, INK, 9f)
                ops += poly(listOf(310f to 420f, 250f to 160f, 435f to 345f), true, INK, 6f)
                ops += poly(listOf(714f to 420f, 774f to 160f, 589f to 345f), true, INK, 6f)
                ops += poly(listOf(325f to 395f, 285f to 220f, 405f to 345f), true, GUIDE, 3.5f)
                ops += poly(listOf(699f to 395f, 739f to 220f, 619f to 345f), true, GUIDE, 3.5f)
            }
        }
        if (variant >= 7) {
            ops += ellipse(cx, cy, 310f, 310f, SOFT, 2.5f, dashed = true)
        }
        return ops
    }

    // =========================================================================
    // 2. EV & MIMARI (65)
    // =========================================================================
    fun house(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val groundY = 790f
        ops += line(110f, groundY, 914f, groundY, INK, 5f)
        val w = when (variant % 5) { 0 -> 420f; 1 -> 540f; 2 -> 340f; 3 -> 480f; else -> 390f }
        val h = when (variant % 4) { 0 -> 300f; 1 -> 380f; 2 -> 250f; else -> 330f }
        val x = 512f - w / 2f
        val y = groundY - h

        // Main wall
        ops += rect(x, y, w, h, if (variant == 10) 90f else 6f, INK, 6f)
        // Roof styles
        when (variant % 5) {
            0, 2 -> ops += poly(listOf((x - 45f) to y, 512f to (y - 210f), (x + w + 45f) to y), true, INK, 6.5f)
            1 -> { // Pagoda / curved roof
                ops += quad(x - 85f, y + 18f, x + w * 0.2f, y - 110f, 512f, y - 190f, INK, 6.5f)
                ops += quad(512f, y - 190f, x + w * 0.8f, y - 110f, x + w + 85f, y + 18f, INK, 6.5f)
                ops += line(x - 85f, y + 18f, x + w + 85f, y + 18f, INK, 5.5f)
            }
            3 -> ops += rect(x - 28f, y - 55f, w + 56f, 55f, 8f, INK, 6f)
            else -> { // Dome / mushroom / igloo roof
                ops += arc(512f, y + 10f, w * 0.62f, 220f, 180f, 180f, INK, 6.5f)
                ops += line(512f - w * 0.62f, y + 10f, 512f + w * 0.62f, y + 10f, INK, 5.5f)
            }
        }
        // Chimney
        if (variant % 3 == 0) {
            ops += rect(x + w * 0.72f, y - 185f, 58f, 120f, 4f, INK, 5f)
            ops += rect(x + w * 0.72f - 10f, y - 198f, 78f, 20f, 4f, INK, 5f)
        }
        // Door
        val dw = 92f
        val dh = min(155f, h * 0.56f)
        val dx = 512f - dw / 2f
        ops += rect(dx, groundY - dh, dw, dh, if (variant % 2 == 0) 42f else 6f, INK, 5.5f)
        ops += circle(dx + dw - 20f, groundY - dh * 0.45f, 8f, INK, 4f)
        // Windows
        for (side in listOf(-1f, 1f)) {
            val wx = 512f + side * (w * 0.31f) - 42f
            val wy = y + 58f
            if (wx > x + 16f && wx + 84f < x + w - 16f) {
                ops += rect(wx, wy, 84f, 84f, if (variant % 4 == 2) 42f else 8f, INK, 5f)
                ops += line(wx + 42f, wy, wx + 42f, wy + 84f, INK, 3.5f)
                ops += line(wx, wy + 42f, wx + 84f, wy + 42f, INK, 3.5f)
            }
        }
        // Fence or garden bushes
        if (variant % 2 == 1) {
            for (fx in listOf(140f, 185f, 230f, 790f, 835f, 880f)) {
                ops += rect(fx, groundY - 75f, 24f, 75f, 8f, INK, 4f)
            }
        } else {
            ops += circle(195f, groundY - 40f, 48f, INK, 4.5f)
            ops += circle(829f, groundY - 40f, 48f, INK, 4.5f)
        }
        return ops
    }

    fun landmark(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val gy = 840f
        ops += line(100f, gy, 924f, gy, INK, 5f)
        when (variant % 5) {
            0 -> { // Pagoda / Tower tiers
                val tiers = 3 + (variant % 3)
                for (t in 0 until tiers) {
                    val tw = 380f - t * 68f
                    val ty = gy - (t + 1) * 145f
                    ops += rect(512f - tw / 2f, ty, tw, 130f, 4f, INK, 5f)
                    ops += poly(listOf((512f - tw * 0.68f) to (ty + 10f), 512f to (ty - 50f), (512f + tw * 0.68f) to (ty + 10f)), true, INK, 5.5f)
                }
                ops += line(512f, gy - tiers * 145f - 50f, 512f, gy - tiers * 145f - 140f, INK, 6f)
            }
            1 -> { // Castle
                ops += rect(300f, 430f, 424f, 410f, 4f, INK, 6f)
                ops += rect(210f, 310f, 120f, 530f, 4f, INK, 6f)
                ops += rect(694f, 310f, 120f, 530f, 4f, INK, 6f)
                ops += poly(listOf(190f to 310f, 270f to 160f, 350f to 310f), true, INK, 6f)
                ops += poly(listOf(674f to 310f, 754f to 160f, 834f to 310f), true, INK, 6f)
                ops += rect(452f, 650f, 120f, 190f, 60f, INK, 5.5f)
                for (k in 0..4) {
                    ops += rect(340f + k * 76f, 395f, 44f, 35f, 2f, INK, 5f)
                }
            }
            2 -> { // Lighthouse
                ops += poly(listOf(420f to gy, 462f to 290f, 562f to 290f, 604f to gy), true, INK, 6f)
                for (s in 1..4) {
                    val ly = 290f + s * 110f
                    ops += line(430f + (5 - s) * 8f, ly, 594f - (5 - s) * 8f, ly, INK, 4.5f)
                }
                ops += rect(450f, 210f, 124f, 80f, 6f, INK, 5.5f)
                ops += poly(listOf(435f to 210f, 512f to 135f, 589f to 210f), true, INK, 6f)
                ops += line(585f, 235f, 850f, 175f, GUIDE, 3f, dashed = true)
                ops += line(585f, 265f, 850f, 325f, GUIDE, 3f, dashed = true)
            }
            3 -> { // Windmill
                ops += poly(listOf(410f to gy, 460f to 350f, 564f to 350f, 614f to gy), true, INK, 6f)
                ops += arc(512f, 355f, 56f, 52f, 180f, 180f, INK, 6f)
                for (i in 0..3) {
                    val a = (i * 90f + 45f) * PI / 180.0
                    val ex = 512f + (255f * cos(a)).toFloat()
                    val ey = 390f + (255f * sin(a)).toFloat()
                    ops += line(512f, 390f, ex, ey, INK, 6f)
                    ops += circle(ex, ey, 28f, INK, 4f)
                }
                ops += circle(512f, 390f, 22f, INK, 5f, TemplateOp.PAPER_WHITE)
            }
            else -> { // Arch bridge / Torii
                ops += quad(150f, gy, 512f, 440f, 874f, gy, INK, 7f)
                ops += quad(150f, 690f, 512f, 320f, 874f, 690f, INK, 6f)
                for (k in 0..6) {
                    val px = 210f + k * 100f
                    ops += line(px, 560f, px, 640f, INK, 4f)
                }
            }
        }
        return ops
    }

    fun streetAndInterior(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        if (variant % 2 == 0) {
            // Room corner / window interior
            ops += line(120f, 140f, 904f, 140f, INK, 5f)
            ops += line(120f, 820f, 904f, 820f, INK, 5f)
            ops += rect(280f, 210f, 464f, 360f, 12f, INK, 6f)
            ops += line(512f, 210f, 512f, 570f, INK, 5f)
            ops += line(280f, 390f, 744f, 390f, INK, 5f)
            // Curtains
            ops += quad(250f, 190f, 360f, 380f, 270f, 610f, INK, 5f)
            ops += quad(774f, 190f, 664f, 380f, 754f, 610f, INK, 5f)
            // Desk/shelf below
            val deskY = 635f + (variant % 4) * 18f
            ops += rect(210f, deskY, 604f, 36f, 6f, INK, 5.5f)
            ops += line(240f, deskY + 36f, 240f, 820f, INK, 5.5f)
            ops += line(784f, deskY + 36f, 784f, 820f, INK, 5.5f)
            // Books or lamp on desk
            ops += rect(290f, deskY - 82f, 32f, 82f, 3f, INK, 4f)
            ops += rect(326f, deskY - 96f, 34f, 96f, 3f, INK, 4f)
            ops += circle(690f, deskY - 62f, 36f, INK, 4.5f)
        } else {
            // Shop / cafe facade row
            val gy = 820f
            ops += line(90f, gy, 934f, gy, INK, 5f)
            val cols = 2 + (variant % 2)
            val bw = 720f / cols
            for (i in 0 until cols) {
                val bx = 152f + i * bw
                val bh = 380f + ((i + variant) % 3) * 85f
                val by = gy - bh
                ops += rect(bx, by, bw - 16f, bh, 6f, INK, 5.5f)
                // Awning stripes
                if (i == 0) {
                    ops += rect(bx - 12f, gy - 205f, bw + 8f, 48f, 12f, INK, 5f)
                }
                for (r in 0..1) {
                    for (c in 0..1) {
                        val wx = bx + 28f + c * ((bw - 88f) * 0.6f)
                        val wy = by + 55f + r * 95f
                        if (wy + 68f < gy - 210f) {
                            ops += rect(wx, wy, 56f, 64f, 6f, INK, 4f)
                        }
                    }
                }
                ops += rect(bx + bw * 0.3f, gy - 135f, 70f, 135f, 6f, INK, 5f)
            }
        }
        return ops
    }

    // =========================================================================
    // 3. HAYVANLAR (65)
    // =========================================================================
    fun animal(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 500f
        when (variant % 6) {
            0 -> { // Cat / Dog / Fox face
                val earH = if (variant % 12 < 6) 240f else 170f
                ops += ellipse(cx, cy + 45f, 220f, 195f, INK, 6f)
                ops += poly(listOf(330f to 420f, 270f to (420f - earH), 445f to 365f), true, INK, 6f)
                ops += poly(listOf(694f to 420f, 754f to (420f - earH), 579f to 365f), true, INK, 6f)
                ops += circle(cx - 82f, cy + 15f, 26f, INK, 5f, fill = INK)
                ops += circle(cx + 82f, cy + 15f, 26f, INK, 5f, fill = INK)
                ops += poly(listOf((cx - 22f) to (cy + 78f), (cx + 22f) to (cy + 78f), cx to (cy + 108f)), true, INK, 4.5f)
                ops += quad(cx - 56f, cy + 125f, cx - 22f, cy + 158f, cx, cy + 108f, INK, 5f)
                ops += quad(cx, cy + 108f, cx + 22f, cy + 158f, cx + 56f, cy + 125f, INK, 5f)
                for (side in listOf(-1f, 1f)) {
                    for (k in -1..1) {
                        ops += line(cx + side * 145f, cy + 92f + k * 24f, cx + side * 265f, cy + 84f + k * 36f, INK, 4f)
                    }
                }
            }
            1 -> { // Rabbit / Bear / Panda
                val longEars = variant % 12 < 6
                ops += ellipse(cx, cy + 85f, 215f, 185f, INK, 6f)
                if (longEars) {
                    ops += ellipse(cx - 95f, cy - 190f, 52f, 165f, INK, 6f)
                    ops += ellipse(cx + 95f, cy - 190f, 52f, 165f, INK, 6f)
                } else {
                    ops += circle(cx - 170f, cy - 95f, 75f, INK, 6f)
                    ops += circle(cx + 170f, cy - 95f, 75f, INK, 6f)
                }
                ops += circle(cx - 82f, cy + 58f, 24f, INK, 5f, fill = INK)
                ops += circle(cx + 82f, cy + 58f, 24f, INK, 5f, fill = INK)
                ops += ellipse(cx, cy + 145f, 72f, 48f, INK, 4.5f)
                ops += ellipse(cx, cy + 128f, 24f, 16f, INK, 4f, fill = INK)
            }
            2 -> { // Bird / Owl / Penguin
                ops += ellipse(cx, cy + 40f, 190f, 245f, INK, 6f)
                ops += ellipse(cx, cy + 100f, 125f, 150f, INK, 4.5f)
                ops += circle(cx - 66f, cy - 55f, 52f, INK, 5.5f)
                ops += circle(cx + 66f, cy - 55f, 52f, INK, 5.5f)
                ops += circle(cx - 66f, cy - 55f, 20f, INK, 4f, fill = INK)
                ops += circle(cx + 66f, cy - 55f, 20f, INK, 4f, fill = INK)
                ops += poly(listOf((cx - 26f) to (cy - 10f), (cx + 26f) to (cy - 10f), cx to (cy + 36f)), true, INK, 5f)
                ops += quad(cx - 185f, cy - 20f, cx - 280f, cy + 100f, cx - 165f, cy + 195f, INK, 5.5f)
                ops += quad(cx + 185f, cy - 20f, cx + 280f, cy + 100f, cx + 165f, cy + 195f, INK, 5.5f)
            }
            3 -> { // Butterfly / Insect
                val wingR = 140f + (variant % 3) * 28f
                ops += ellipse(cx, cy, 26f, 185f, INK, 5.5f)
                ops += quad(cx - 12f, cy - 175f, cx - 75f, cy - 265f, cx - 115f, cy - 245f, INK, 5f)
                ops += quad(cx + 12f, cy - 175f, cx + 75f, cy - 265f, cx + 115f, cy - 245f, INK, 5f)
                for (side in listOf(-1f, 1f)) {
                    ops += ellipse(cx + side * 190f, cy - 95f, wingR, wingR * 0.72f, INK, 6f)
                    ops += ellipse(cx + side * 155f, cy + 110f, wingR * 0.72f, wingR * 0.65f, INK, 6f)
                    ops += circle(cx + side * 190f, cy - 95f, wingR * 0.34f, INK, 4f)
                    ops += circle(cx + side * 155f, cy + 110f, wingR * 0.28f, INK, 4f)
                }
            }
            4 -> { // Fish / Whale / Dolphin
                ops += ellipse(cx - 35f, cy, 265f, 145f, INK, 6f)
                ops += poly(listOf((cx + 210f) to cy, 855f to (cy - 145f), 815f to cy, 855f to (cy + 145f)), true, INK, 6f)
                ops += quad(cx - 110f, cy - 135f, cx - 15f, cy - 245f, cx + 85f, cy - 125f, INK, 5.5f)
                ops += circle(cx - 190f, cy - 28f, 22f, INK, 5f, fill = INK)
                ops += arc(cx - 120f, cy + 15f, 45f, 75f, -60f, 120f, INK, 4.5f)
                ops += circle(cx - 320f, cy - 115f, 26f, GUIDE, 4f)
                ops += circle(cx - 360f, cy - 190f, 18f, GUIDE, 3.5f)
            }
            else -> { // Dino / Unicorn / Dragon silhouette
                ops += ellipse(cx, cy + 110f, 195f, 125f, INK, 6f)
                ops += quad(cx - 120f, cy + 35f, cx - 195f, cy - 145f, cx - 135f, cy - 245f, INK, 6f)
                ops += ellipse(cx - 95f, cy - 245f, 78f, 52f, INK, 6f)
                ops += circle(cx - 110f, cy - 255f, 14f, INK, 4f, fill = INK)
                ops += quad(cx + 185f, cy + 90f, cx + 315f, cy + 135f, cx + 355f, cy + 35f, INK, 6f)
                ops += rect(cx - 135f, cy + 205f, 68f, 120f, 24f, INK, 5.5f)
                ops += rect(cx + 65f, cy + 205f, 68f, 120f, 24f, INK, 5.5f)
                if (variant % 2 == 0) {
                    ops += poly(listOf((cx - 125f) to (cy - 285f), (cx - 185f) to (cy - 390f), (cx - 85f) to (cy - 295f)), true, INK, 5f)
                }
            }
        }
        return ops
    }

    // =========================================================================
    // 4. DOGA & BITKILER (65)
    // =========================================================================
    fun nature(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 470f
        when (variant % 4) {
            0 -> { // Flower
                val petals = 5 + (variant % 7) * 2
                val rPetal = 165f + (variant % 3) * 22f
                for (i in 0 until petals) {
                    val a = (i * 360f / petals) * PI / 180.0
                    val px = cx + (rPetal * cos(a)).toFloat()
                    val py = cy - 40f + (rPetal * sin(a)).toFloat()
                    ops += circle(px, py, 78f - (petals > 9).compareTo(false) * 18f, INK, 5f)
                }
                ops += circle(cx, cy - 40f, 74f, INK, 5.5f, TemplateOp.PAPER_WHITE)
                ops += line(cx, cy + 34f, cx, 880f, INK, 6.5f)
                ops += ellipse(cx - 115f, 710f, 95f, 44f, INK, 5f)
                ops += ellipse(cx + 115f, 660f, 95f, 44f, INK, 5f)
            }
            1 -> { // Tree / Cactus / Mushroom
                val sub = variant % 3
                if (sub == 0) { // Pine / oak
                    ops += rect(474f, 560f, 76f, 290f, 12f, INK, 6f)
                    ops += poly(listOf(270f to 580f, 512f to 260f, 754f to 580f), true, INK, 6f)
                    ops += poly(listOf(310f to 430f, 512f to 160f, 714f to 430f), true, INK, 6f)
                } else if (sub == 1) { // Cactus
                    ops += rect(446f, 280f, 132f, 560f, 66f, INK, 6f)
                    ops += rect(310f, 460f, 138f, 88f, 44f, INK, 5.5f)
                    ops += rect(310f, 360f, 76f, 155f, 38f, INK, 5.5f)
                    ops += rect(576f, 510f, 138f, 88f, 44f, INK, 5.5f)
                    ops += rect(638f, 390f, 76f, 185f, 38f, INK, 5.5f)
                } else { // Mushroom
                    ops += rect(436f, 520f, 152f, 310f, 44f, INK, 6f)
                    ops += arc(512f, 540f, 280f, 240f, 180f, 180f, INK, 6.5f)
                    ops += line(232f, 540f, 792f, 540f, INK, 6f)
                    ops += circle(380f, 430f, 42f, INK, 4.5f)
                    ops += circle(540f, 380f, 50f, INK, 4.5f)
                    ops += circle(650f, 460f, 34f, INK, 4.5f)
                }
            }
            2 -> { // Landscape (mountains, water, sun/moon)
                ops += circle(512f, 512f, 380f, INK, 6f)
                ops += circle(645f, 325f, 68f, INK, 5f)
                ops += poly(listOf(180f to 620f, 380f to 360f, 580f to 620f), false, INK, 5.5f)
                ops += poly(listOf(420f to 620f, 620f to 410f, 820f to 620f), false, INK, 5.5f)
                ops += line(145f, 620f, 879f, 620f, INK, 5f)
                for (w in 0..2) {
                    ops += quad(240f, 690f + w * 46f, 512f, 650f + w * 46f, 784f, 690f + w * 46f, INK, 4f)
                }
            }
            else -> { // Sky / Sun / Moon / Snowflake
                if (variant % 8 == 3) { // Snowflake
                    for (i in 0 until 6) {
                        val a = i * 60.0 * PI / 180.0
                        val ex = cx + (310f * cos(a)).toFloat()
                        val ey = 512f + (310f * sin(a)).toFloat()
                        ops += line(cx, 512f, ex, ey, INK, 6f)
                        val mx = cx + (200f * cos(a)).toFloat()
                        val my = 512f + (200f * sin(a)).toFloat()
                        ops += line(mx, my, mx + (75f * cos(a + 0.7)).toFloat(), my + (75f * sin(a + 0.7)).toFloat(), INK, 4.5f)
                        ops += line(mx, my, mx + (75f * cos(a - 0.7)).toFloat(), my + (75f * sin(a - 0.7)).toFloat(), INK, 4.5f)
                    }
                } else {
                    ops += circle(cx, 512f, 165f, INK, 6f)
                    val rays = 8 + (variant % 5) * 2
                    for (i in 0 until rays) {
                        val a = i * 360.0 / rays * PI / 180.0
                        ops += line(
                            cx + (205f * cos(a)).toFloat(),
                            512f + (205f * sin(a)).toFloat(),
                            cx + (315f * cos(a)).toFloat(),
                            512f + (315f * sin(a)).toFloat(),
                            INK, 6f
                        )
                    }
                }
            }
        }
        return ops
    }

    // =========================================================================
    // 5. MANDALA & BOYAMA (65)
    // =========================================================================
    fun mandala(petals: Int, rings: Int, motif: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 512f
        val outerR = 430f
        ops += circle(cx, cy, 44f, INK, 4.5f)
        for (ring in 1..rings) {
            val rIn = 44f + (ring - 1) * (outerR - 44f) / rings
            val rOut = 44f + ring * (outerR - 44f) / rings
            val rMid = (rIn + rOut) * 0.5f
            ops += circle(cx, cy, rOut, INK, if (ring == rings) 5.5f else 3.5f)
            val count = if (ring % 2 == 0) petals else maxOf(6, petals)
            val rotOffset = if (ring % 2 == 0) 180f / count else 0f
            for (i in 0 until count) {
                val a1 = ((rotOffset + i * 360f / count) * PI / 180.0)
                val aMid = ((rotOffset + (i + 0.5f) * 360f / count) * PI / 180.0)
                val a2 = ((rotOffset + (i + 1) * 360f / count) * PI / 180.0)
                when ((motif + ring) % 5) {
                    0 -> { // Pointed lotus petal
                        ops += quad(cx + (rIn * cos(a1)).toFloat(), cy + (rIn * sin(a1)).toFloat(),
                            cx + (rMid * 1.05f * cos(a1)).toFloat(), cy + (rMid * 1.05f * sin(a1)).toFloat(),
                            cx + (rOut * cos(aMid)).toFloat(), cy + (rOut * sin(aMid)).toFloat(), INK, 3.8f)
                        ops += quad(cx + (rOut * cos(aMid)).toFloat(), cy + (rOut * sin(aMid)).toFloat(),
                            cx + (rMid * 1.05f * cos(a2)).toFloat(), cy + (rMid * 1.05f * sin(a2)).toFloat(),
                            cx + (rIn * cos(a2)).toFloat(), cy + (rIn * sin(a2)).toFloat(), INK, 3.8f)
                    }
                    1 -> { // Circle scallops
                        ops += circle(cx + (rMid * cos(aMid)).toFloat(), cy + (rMid * sin(aMid)).toFloat(), (rOut - rIn) * 0.42f, INK, 3.5f)
                    }
                    2 -> { // Diamond lattice
                        ops += poly(listOf(
                            (cx + (rIn * cos(aMid)).toFloat()) to (cy + (rIn * sin(aMid)).toFloat()),
                            (cx + (rMid * cos(a1)).toFloat()) to (cy + (rMid * sin(a1)).toFloat()),
                            (cx + (rOut * cos(aMid)).toFloat()) to (cy + (rOut * sin(aMid)).toFloat()),
                            (cx + (rMid * cos(a2)).toFloat()) to (cy + (rMid * sin(a2)).toFloat())
                        ), true, INK, 3.5f)
                    }
                    3 -> { // Radial rays + inner dot
                        ops += line(cx + (rIn * cos(a1)).toFloat(), cy + (rIn * sin(a1)).toFloat(),
                            cx + (rOut * cos(a1)).toFloat(), cy + (rOut * sin(a1)).toFloat(), INK, 3.5f)
                        ops += circle(cx + (rMid * cos(aMid)).toFloat(), cy + (rMid * sin(aMid)).toFloat(), 9f, INK, 3f)
                    }
                    else -> { // Heart/arch wave
                        ops += quad(cx + (rIn * cos(a1)).toFloat(), cy + (rIn * sin(a1)).toFloat(),
                            cx + (rOut * 1.02f * cos(aMid)).toFloat(), cy + (rOut * 1.02f * sin(aMid)).toFloat(),
                            cx + (rIn * cos(a2)).toFloat(), cy + (rIn * sin(a2)).toFloat(), INK, 3.8f)
                    }
                }
            }
        }
        return ops
    }

    fun geometricPattern(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        when (variant % 4) {
            0 -> { // Stained glass polygons
                ops += rect(100f, 100f, 824f, 824f, 16f, INK, 6f)
                ops += starPoly(512f, 512f, 360f, 180f, 6 + (variant % 5), 0f, INK, 5f)
                ops += regularPoly(512f, 512f, 220f, 8, 22.5f, INK, 4.5f)
                ops += circle(512f, 512f, 120f, INK, 4.5f)
            }
            1 -> { // Concentric wave mosaic
                for (row in 0..5) {
                    val y = 160f + row * 135f
                    for (col in 0..5) {
                        val x = 140f + col * 148f + (if (row % 2 == 0) 0f else 74f)
                        if (x < 940f) {
                            ops += arc(x, y, 74f, 74f, 180f, 180f, INK, 4f)
                        }
                    }
                }
            }
            2 -> { // Honeycomb cells
                val r = 68f
                for (row in 0..5) {
                    for (col in 0..4) {
                        val cx = 200f + col * r * 1.9f + (if (row % 2 == 0) 0f else r * 0.95f)
                        val cy = 175f + row * r * 1.65f
                        ops += regularPoly(cx, cy, r, 6, 30f, INK, 4f)
                    }
                }
            }
            else -> { // Checkered diamond quilt
                for (i in 0..6) {
                    val p = 112f + i * 133f
                    ops += line(p, 112f, 912f, 912f - (p - 112f), INK, 4f)
                    ops += line(112f, p, 912f - (p - 112f), 912f, INK, 4f)
                    ops += line(p, 912f, 912f, p, INK, 4f)
                    ops += line(112f, 912f - (p - 112f), p, 112f, INK, 4f)
                }
                ops += rect(112f, 112f, 800f, 800f, 8f, INK, 6f)
            }
        }
        return ops
    }

    // =========================================================================
    // 6. ESYA & GUNLUK HAYAT (60)
    // =========================================================================
    fun dailyObject(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 512f
        when (variant % 5) {
            0 -> { // Cup / Mug / Teapot / Vase
                ops += rect(340f, 360f, 300f, 340f, 48f, INK, 6.5f)
                ops += arc(640f, 520f, 92f, 105f, -90f, 180f, INK, 6.5f)
                ops += ellipse(490f, 360f, 150f, 34f, INK, 5f)
                ops += quad(430f, 290f, 405f, 235f, 445f, 185f, GUIDE, 5f)
                ops += quad(525f, 290f, 505f, 225f, 545f, 175f, GUIDE, 5f)
            }
            1 -> { // Cake / Ice cream / Donut
                if (variant % 10 < 5) {
                    ops += circle(cx, cy, 290f, INK, 6.5f)
                    ops += circle(cx, cy, 105f, INK, 6.5f)
                    for (i in 0..9) {
                        val a = i * 36.0 * PI / 180.0
                        ops += line(cx + (185f * cos(a)).toFloat(), cy + (185f * sin(a)).toFloat(),
                            cx + (225f * cos(a + 0.1)).toFloat(), cy + (225f * sin(a + 0.1)).toFloat(), INK, 7f)
                    }
                } else {
                    ops += poly(listOf(375f to 520f, 649f to 520f, 512f to 870f), true, INK, 6f)
                    ops += circle(512f, 420f, 145f, INK, 6f)
                    ops += circle(512f, 265f, 105f, INK, 6f)
                }
            }
            2 -> { // Book / Camera / Headphones / Gamepad
                ops += rect(210f, 320f, 604f, 400f, 42f, INK, 6.5f)
                ops += circle(cx, cy + 10f, 130f, INK, 6f)
                ops += circle(cx, cy + 10f, 75f, INK, 5f)
                ops += rect(390f, 250f, 244f, 70f, 18f, INK, 6f)
                ops += circle(710f, 405f, 28f, INK, 4.5f)
            }
            3 -> { // Rocket / Hot air balloon / Boat
                ops += quad(cx, 135f, cx - 180f, 390f, cx - 135f, 695f, INK, 6.5f)
                ops += quad(cx, 135f, cx + 180f, 390f, cx + 135f, 695f, INK, 6.5f)
                ops += line(cx - 135f, 695f, cx + 135f, 695f, INK, 6f)
                ops += circle(cx, 415f, 72f, INK, 5.5f)
                ops += poly(listOf((cx - 135f) to 560f, (cx - 255f) to 730f, (cx - 125f) to 695f), true, INK, 5.5f)
                ops += poly(listOf((cx + 135f) to 560f, (cx + 255f) to 730f, (cx + 125f) to 695f), true, INK, 5.5f)
                ops += poly(listOf((cx - 65f) to 695f, cx to 875f, (cx + 65f) to 695f), true, INK, 5f)
            }
            else -> { // Guitar / Key / Lamp / Potion
                ops += circle(cx, 620f, 185f, INK, 6.5f)
                ops += circle(cx, 430f, 130f, INK, 6.5f)
                ops += rect(484f, 165f, 56f, 240f, 10f, INK, 5.5f)
                ops += circle(cx, 540f, 52f, INK, 5f)
                ops += line(502f, 165f, 502f, 700f, GUIDE, 2.5f)
                ops += line(522f, 165f, 522f, 700f, GUIDE, 2.5f)
            }
        }
        return ops
    }

    // =========================================================================
    // 7. KAWAII & CIZGI (55)
    // =========================================================================
    fun kawaiiItem(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        val cx = 512f
        val cy = 512f
        // Body shape
        when (variant % 6) {
            0 -> { // Cloud
                ops += circle(350f, 545f, 135f, INK, 6f)
                ops += circle(512f, 450f, 165f, INK, 6f)
                ops += circle(674f, 545f, 135f, INK, 6f)
                ops += rect(340f, 520f, 344f, 160f, 72f, INK, 6f, fill = TemplateOp.PAPER_WHITE)
            }
            1 -> ops += starPoly(cx, cy, 340f, 165f, 5, -90f, INK, 6.5f)
            2 -> { // Heart
                ops += quad(cx, 795f, 165f, 565f, 235f, 330f, INK, 6.5f)
                ops += arc(372f, 330f, 138f, 138f, 180f, 180f, INK, 6.5f)
                ops += arc(652f, 330f, 138f, 138f, 180f, 180f, INK, 6.5f)
                ops += quad(789f, 330f, 859f, 565f, cx, 795f, INK, 6.5f)
            }
            3 -> { // Strawberry / Fruit / Cupcake
                ops += quad(cx, 815f, 210f, 620f, 265f, 330f, INK, 6.5f)
                ops += quad(cx, 815f, 814f, 620f, 759f, 330f, INK, 6.5f)
                ops += arc(cx, 355f, 248f, 120f, 180f, 180f, INK, 6.5f)
                ops += poly(listOf(420f to 245f, 512f to 160f, 604f to 245f), true, INK, 5.5f)
            }
            4 -> { // Ghost / Boba / Gift
                ops += arc(cx, 415f, 225f, 245f, 180f, 180f, INK, 6.5f)
                ops += line(287f, 415f, 287f, 765f, INK, 6.5f)
                ops += line(737f, 415f, 737f, 765f, INK, 6.5f)
                for (k in 0..3) {
                    ops += arc(343f + k * 112.5f, 765f, 56f, 42f, 0f, 180f, INK, 6f)
                }
            }
            else -> ops += circle(cx, cy, 275f, INK, 6.5f)
        }
        // Cute face expression variations
        val faceY = cy + 25f
        when (variant % 5) {
            0 -> {
                ops += circle(cx - 88f, faceY, 22f, INK, 4f, fill = INK)
                ops += circle(cx + 88f, faceY, 22f, INK, 4f, fill = INK)
                ops += quad(cx - 32f, faceY + 38f, cx, faceY + 72f, cx + 32f, faceY + 38f, INK, 5f)
            }
            1 -> { // Wink
                ops += circle(cx - 88f, faceY, 22f, INK, 4f, fill = INK)
                ops += quad(cx + 60f, faceY + 6f, cx + 88f, faceY - 22f, cx + 116f, faceY + 6f, INK, 5.5f)
                ops += quad(cx - 28f, faceY + 42f, cx, faceY + 68f, cx + 28f, faceY + 42f, INK, 5f)
            }
            2 -> { // Happy ^ ^
                ops += quad(cx - 116f, faceY + 8f, cx - 88f, faceY - 24f, cx - 60f, faceY + 8f, INK, 5.5f)
                ops += quad(cx + 60f, faceY + 8f, cx + 88f, faceY - 24f, cx + 116f, faceY + 8f, INK, 5.5f)
                ops += arc(cx, faceY + 40f, 34f, 28f, 0f, 180f, INK, 5f)
            }
            3 -> { // Sleepy
                ops += quad(cx - 114f, faceY, cx - 88f, faceY + 18f, cx - 62f, faceY, INK, 5f)
                ops += quad(cx + 62f, faceY, cx + 88f, faceY + 18f, cx + 114f, faceY, INK, 5f)
                ops += ellipse(cx, faceY + 52f, 18f, 22f, INK, 4.5f)
            }
            else -> { // Cat mouth
                ops += circle(cx - 88f, faceY, 20f, INK, 4f, fill = INK)
                ops += circle(cx + 88f, faceY, 20f, INK, 4f, fill = INK)
                ops += quad(cx - 38f, faceY + 38f, cx - 18f, faceY + 64f, cx, faceY + 40f, INK, 5f)
                ops += quad(cx, faceY + 40f, cx + 18f, faceY + 64f, cx + 38f, faceY + 38f, INK, 5f)
            }
        }
        // Cheeks
        ops += ellipse(cx - 135f, faceY + 32f, 28f, 14f, 0xFFE58C9E.toInt(), 3.5f)
        ops += ellipse(cx + 135f, faceY + 32f, 28f, 14f, 0xFFE58C9E.toInt(), 3.5f)
        return ops
    }

    // =========================================================================
    // 8. REHBER & IZGARA (55)
    // =========================================================================
    fun guide(variant: Int): List<TemplateOp> {
        val ops = mutableListOf<TemplateOp>()
        when (variant % 4) {
            0 -> { // Perspective vanishing points
                val vpMode = (variant / 4) % 3
                val hy = 512f + ((variant % 5) - 2) * 85f
                ops += line(0f, hy, 1024f, hy, GUIDE, 3.5f)
                if (vpMode == 0) { // 1-point
                    val vx = 512f + ((variant % 3) - 1) * 210f
                    ops += circle(vx, hy, 14f, INK, 4f)
                    for (i in 0 until 16) {
                        val a = i * 22.5 * PI / 180.0
                        ops += line(vx, hy, vx + (900f * cos(a)).toFloat(), hy + (900f * sin(a)).toFloat(), SOFT, 2.5f)
                    }
                } else { // 2-point
                    val v1x = 80f
                    val v2x = 944f
                    ops += circle(v1x, hy, 12f, INK, 4f)
                    ops += circle(v2x, hy, 12f, INK, 4f)
                    for (i in -5..5) {
                        val ty = hy + i * 95f
                        ops += line(v1x, hy, 1024f, ty, SOFT, 2.2f)
                        ops += line(v2x, hy, 0f, ty, SOFT, 2.2f)
                    }
                }
            }
            1 -> { // Comic / Manga panels
                val pad = 48f
                val gap = 24f
                val inner = 1024f - pad * 2f
                when ((variant / 4) % 4) {
                    0 -> {
                        ops += rect(pad, pad, inner, inner * 0.48f, 4f, INK, 6f)
                        ops += rect(pad, pad + inner * 0.48f + gap, inner, inner * 0.52f - gap, 4f, INK, 6f)
                    }
                    1 -> {
                        ops += rect(pad, pad, inner * 0.48f, inner * 0.5f, 4f, INK, 6f)
                        ops += rect(pad + inner * 0.48f + gap, pad, inner * 0.52f - gap, inner * 0.5f, 4f, INK, 6f)
                        ops += rect(pad, pad + inner * 0.5f + gap, inner, inner * 0.5f - gap, 4f, INK, 6f)
                    }
                    2 -> {
                        for (r in 0..1) {
                            for (c in 0..1) {
                                val w = (inner - gap) / 2f
                                val h = (inner - gap) / 2f
                                ops += rect(pad + c * (w + gap), pad + r * (h + gap), w, h, 4f, INK, 6f)
                            }
                        }
                    }
                    else -> {
                        ops += rect(pad, pad, inner, inner * 0.31f, 4f, INK, 6f)
                        ops += rect(pad, pad + inner * 0.34f, inner * 0.56f, inner * 0.31f, 4f, INK, 6f)
                        ops += rect(pad + inner * 0.56f + gap, pad + inner * 0.34f, inner * 0.44f - gap, inner * 0.31f, 4f, INK, 6f)
                        ops += rect(pad, pad + inner * 0.68f, inner, inner * 0.32f, 4f, INK, 6f)
                    }
                }
            }
            2 -> { // Composition / Rule of thirds / Golden ratio
                ops += rect(32f, 32f, 960f, 960f, 4f, GUIDE, 3.5f)
                if (variant % 8 == 2) {
                    ops += line(352f, 32f, 352f, 992f, GUIDE, 3f)
                    ops += line(672f, 32f, 672f, 992f, GUIDE, 3f)
                    ops += line(32f, 352f, 992f, 352f, GUIDE, 3f)
                    ops += line(32f, 672f, 992f, 672f, GUIDE, 3f)
                    ops += circle(352f, 352f, 12f, INK, 4f)
                    ops += circle(672f, 352f, 12f, INK, 4f)
                    ops += circle(352f, 672f, 12f, INK, 4f)
                    ops += circle(672f, 672f, 12f, INK, 4f)
                } else {
                    ops += line(32f, 32f, 992f, 992f, SOFT, 2.5f)
                    ops += line(992f, 32f, 32f, 992f, SOFT, 2.5f)
                    ops += line(512f, 32f, 512f, 992f, GUIDE, 3f)
                    ops += line(32f, 512f, 992f, 512f, GUIDE, 3f)
                    ops += circle(512f, 512f, 260f, GUIDE, 3f)
                    ops += circle(512f, 512f, 420f, SOFT, 2.5f)
                }
            }
            else -> { // Grids: square / dot / isometric / concentric
                val mode = (variant / 4) % 3
                val step = if (variant % 2 == 1) 64f else 96f
                if (mode == 0) {
                    var p = step
                    while (p < 1024f) {
                        ops += line(p, 0f, p, 1024f, SOFT, 2f)
                        ops += line(0f, p, 1024f, p, SOFT, 2f)
                        p += step
                    }
                } else if (mode == 1) {
                    var y = 64f
                    while (y < 1024f) {
                        var x = 64f
                        while (x < 1024f) {
                            ops += circle(x, y, 5f, GUIDE, 3f, fill = GUIDE)
                            x += 64f
                        }
                        y += 64f
                    }
                } else {
                    for (r in 1..6) {
                        ops += circle(512f, 512f, r * 72f, GUIDE, 3f)
                    }
                    for (i in 0 until 12) {
                        val a = i * 30.0 * PI / 180.0
                        ops += line(512f, 512f, 512f + (450f * cos(a)).toFloat(), 512f + (450f * sin(a)).toFloat(), SOFT, 2f)
                    }
                }
            }
        }
        return ops
    }
}
