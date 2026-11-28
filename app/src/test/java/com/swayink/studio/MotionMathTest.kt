package com.swayink.studio

import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerImage
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.StrokeSmoother
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MotionMathTest {

    @Test
    fun customPivotIsPreservedRegardlessOfStrokeBounds() {
        val layer = DrawingLayer(
            name = "Arm",
            strokes = listOf(
                Stroke(
                    points = listOf(
                        StrokePoint(500f, 500f),
                        StrokePoint(700f, 300f)
                    )
                )
            ),
            motion = LayerMotion(
                pivotMode = PivotMode.CUSTOM,
                pivotX = 1234f,
                pivotY = 567f
            )
        )

        val (px, py) = MotionMath.resolvePivot(layer, 1920, 1200)
        assertEquals(1234f, px, 0.001f)
        assertEquals(567f, py, 0.001f)
    }

    @Test
    fun allMotionEffectsLoopSeamlesslyAtLoopBoundary() {
        val loopSec = 2.0f
        for (effectType in MotionEffectType.entries) {
            for (easing in MotionEasing.entries) {
                val layer = DrawingLayer(
                    motion = LayerMotion(
                        pivotMode = PivotMode.CUSTOM,
                        pivotX = 400f,
                        pivotY = 300f,
                        effects = listOf(
                            LayerTransformEffect(
                                type = effectType,
                                enabled = true,
                                intensity = effectType.defaultIntensity,
                                cyclesPerLoop = 2,
                                phaseDeg = 35f,
                                easing = easing,
                                squashStretch = 0.5f,
                                reverseDirection = false
                            )
                        )
                    )
                )

                val t0 = MotionMath.evaluateLayerTransform(layer, 0f, loopSec, 1920, 1200)
                val tEnd = MotionMath.evaluateLayerTransform(layer, loopSec, loopSec, 1920, 1200)

                assertEquals("TX mismatch for $effectType / $easing", t0.translateX, tEnd.translateX, 0.01f)
                assertEquals("TY mismatch for $effectType / $easing", t0.translateY, tEnd.translateY, 0.01f)
                assertEquals("ScaleX mismatch for $effectType / $easing", t0.scaleX, tEnd.scaleX, 0.001f)
                assertEquals("ScaleY mismatch for $effectType / $easing", t0.scaleY, tEnd.scaleY, 0.001f)

                val rotDiff = abs(((t0.rotationDeg - tEnd.rotationDeg) % 360f + 540f) % 360f - 180f)
                assertTrue("Rotation mismatch for $effectType / $easing: $rotDiff", rotDiff < 0.05f)
            }
        }
    }

    @Test
    fun stackedEffectsCombineSwingAndZoomPulseAroundPivot() {
        val layer = DrawingLayer(
            motion = LayerMotion(
                pivotMode = PivotMode.CUSTOM,
                pivotX = 640f,
                pivotY = 480f,
                effects = listOf(
                    LayerTransformEffect(type = MotionEffectType.SWING, intensity = 25f, cyclesPerLoop = 1),
                    LayerTransformEffect(type = MotionEffectType.ZOOM_PULSE, intensity = 0.2f, cyclesPerLoop = 1)
                )
            )
        )

        val quarter = MotionMath.evaluateLayerTransform(layer, 0.5f, 2.0f, 1920, 1200)
        assertEquals(640f, quarter.pivotX, 0.001f)
        assertEquals(480f, quarter.pivotY, 0.001f)
        assertTrue("Expected positive swing rotation at quarter loop", quarter.rotationDeg > 10f)
        assertTrue("Expected scale expansion at quarter loop", quarter.scaleX > 1.05f)
        assertEquals(quarter.scaleX, quarter.scaleY, 0.0001f)
    }

    @Test
    fun boilOffsetIsDeterministicAndCyclesCleanly() {
        val boilFps = 8
        val loopFrames = 4
        val amp = 3.0f
        val seed = 7711

        val a = MotionMath.boilOffset(seed, 5, timeSec = 0.05f, boilFps = boilFps, loopFrames = loopFrames, amplitudePx = amp)
        val b = MotionMath.boilOffset(seed, 5, timeSec = 0.55f, boilFps = boilFps, loopFrames = loopFrames, amplitudePx = amp)
        val c = MotionMath.boilOffset(seed, 5, timeSec = 0.20f, boilFps = boilFps, loopFrames = loopFrames, amplitudePx = amp)

        assertEquals(a.first, b.first, 0.0001f)
        assertEquals(a.second, b.second, 0.0001f)
        assertNotEquals(a, c)
    }

    @Test
    fun smoothBoilOffsetIsContinuousAlongArcLengthAndLoopsCleanly() {
        val outA = FloatArray(2)
        val outB = FloatArray(2)
        val outC = FloatArray(2)

        MotionMath.smoothBoilOffsetInto(991, arcLen = 10f, knotSpacingPx = 34f, timeSec = 0.05f, boilFps = 8, loopFrames = 4, amplitudePx = 6f, outXY = outA)
        MotionMath.smoothBoilOffsetInto(991, arcLen = 12f, knotSpacingPx = 34f, timeSec = 0.05f, boilFps = 8, loopFrames = 4, amplitudePx = 6f, outXY = outB)
        MotionMath.smoothBoilOffsetInto(991, arcLen = 10f, knotSpacingPx = 34f, timeSec = 0.55f, boilFps = 8, loopFrames = 4, amplitudePx = 6f, outXY = outC)

        // Nearby arcLen samples must vary smoothly rather than jumping wildly
        assertTrue("Expected smooth variation across 2px", abs(outA[0] - outB[0]) < 1.5f)
        // Same loop bucket at t = 0.05s and t = 0.55s (0.5s = 4 frames @ 8fps)
        assertEquals(outA[0], outC[0], 0.0001f)
        assertEquals(outA[1], outC[1], 0.0001f)

        // Different frame bucket produces a different offset
        MotionMath.smoothBoilOffsetInto(991, arcLen = 10f, knotSpacingPx = 34f, timeSec = 0.20f, boilFps = 8, loopFrames = 4, amplitudePx = 6f, outXY = outB)
        assertTrue(abs(outA[0] - outB[0]) > 0.001f || abs(outA[1] - outB[1]) > 0.001f)
    }

    @Test
    fun simplifyStrokeTrimsCollinearPointsWhilePreservingCornersAndEndpoints() {
        val dense = ArrayList<StrokePoint>()
        // Straight horizontal run 0..50px in 1px steps
        for (i in 0..50) {
            dense.add(StrokePoint(i.toFloat(), 10f, 0.5f))
        }
        // Sharp 90-degree corner going down
        for (j in 1..40) {
            dense.add(StrokePoint(50f, 10f + j.toFloat(), 0.5f))
        }

        val simplified = StrokeSmoother.simplifyStroke(dense, minSpacingPx = 4.0f)
        assertTrue("Expected significant reduction from ${dense.size}, got ${simplified.size}", simplified.size < 35)
        assertEquals(dense.first(), simplified.first())
        assertEquals(dense.last(), simplified.last())
        assertTrue("Expected corner vertex near (50, 10) preserved", simplified.any { abs(it.x - 50f) < 1f && abs(it.y - 10f) < 1f })
    }

    @Test
    fun computeLayerBoundsUsesLayerImageWhenNoStrokesExist() {
        val imageOnlyLayer = DrawingLayer(
            name = "Photo Ref",
            image = LayerImage(
                assetFileName = "ref.png",
                x = 100f,
                y = 200f,
                width = 400f,
                height = 300f,
                scale = 0.5f,
                opacity = 0.8f
            )
        )

        val bounds = MotionMath.computeLayerBounds(imageOnlyLayer)
        assertTrue("Expected non-null bounds for image-only layer", bounds != null)
        // center = (100 + 200, 200 + 150) = (300, 350); scaled half-size = (100, 75)
        bounds!!
        assertEquals(200f, bounds.minX, 0.001f)
        assertEquals(275f, bounds.minY, 0.001f)
        assertEquals(400f, bounds.maxX, 0.001f)
        assertEquals(425f, bounds.maxY, 0.001f)
    }

    @Test
    fun simplifyStrokeWithFineZoomSpacingPreservesSmoothCurveFidelity() {
        val curve = ArrayList<StrokePoint>()
        for (i in 0..40) {
            val t = i / 40f
            val x = t * 24f
            val y = kotlin.math.sin(t * kotlin.math.PI.toFloat()) * 6f
            curve.add(StrokePoint(x, y, pressure = 0.3f + 0.5f * t))
        }
        val preserved = StrokeSmoother.simplifyStroke(curve, minSpacingPx = 0.6f)
        assertTrue("Expected high fidelity curve preservation at zoom spacing, got ${preserved.size}", preserved.size >= 28)
        assertEquals(curve.first(), preserved.first())
        assertEquals(curve.last(), preserved.last())
    }

    @Test
    fun longContinuousZigzagPreservesEndpointsAndAllPeaksWithoutTailDrop() {
        val zigzag = ArrayList<StrokePoint>(600)
        for (i in 0 until 600) {
            val wave = kotlin.math.sin(i * 0.25f) * 60f
            zigzag.add(StrokePoint(x = 120f + wave, y = 40f + i * 2.2f, pressure = 0.7f))
        }
        val simplified = StrokeSmoother.simplifyStroke(zigzag, minSpacingPx = 2.0f)
        assertEquals(zigzag.first(), simplified.first())
        assertEquals(zigzag.last(), simplified.last())
        assertTrue("Expected most zigzag samples preserved across full stroke, got ${simplified.size}", simplified.size >= 500)
        assertTrue("Expected bottom tail samples preserved", simplified.any { it.y > 1300f && kotlin.math.abs(it.x - 120f) > 30f })
    }
}
