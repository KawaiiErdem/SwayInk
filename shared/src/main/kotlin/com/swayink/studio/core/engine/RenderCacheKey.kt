package com.swayink.studio.core.engine

import kotlin.math.floor
import kotlin.math.roundToInt

enum class LayerAnimationKind {
    STATIC,
    BOIL_ONLY,
    FULL_LOOP
}

data class LayerBakeKey(
    val projectId: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val loopDurationSec: Float,
    val layerId: String,
    val strokeCount: Int,
    val firstStrokeId: String?,
    val lastStrokeId: String?,
    val lastStrokePoints: Int,
    val opacity: Float,
    val blendMode: LayerBlendMode,
    val motion: LayerMotion,
    val image: LayerImage?,
    val timeBucket: Int
)

object LayerRenderCacheSupport {

    fun classifyLayerAnimation(layer: DrawingLayer): LayerAnimationKind {
        if (layer.motion.hasAnyMotion) return LayerAnimationKind.FULL_LOOP
        var hasBoil = false
        for (stroke in layer.strokes) {
            if (stroke.isEraser) continue
            val spec = BrushCatalog.spec(stroke.brushType)
            if (spec.isAnimated) return LayerAnimationKind.FULL_LOOP
            if (spec.baseBoilPx * stroke.wiggleIntensity > 0.01f) {
                hasBoil = true
            }
        }
        return if (hasBoil) LayerAnimationKind.BOIL_ONLY else LayerAnimationKind.STATIC
    }

    fun quantizeLayerTime(
        layer: DrawingLayer,
        timeSec: Float,
        loopDurationSec: Float
    ): Pair<Int, Float> {
        return when (classifyLayerAnimation(layer)) {
            LayerAnimationKind.STATIC -> 0 to 0f
            LayerAnimationKind.BOIL_ONLY -> {
                var commonSpeed: Float? = null
                var uniformSpeed = true
                for (stroke in layer.strokes) {
                    if (stroke.isEraser) continue
                    val spec = BrushCatalog.spec(stroke.brushType)
                    if (spec.baseBoilPx * stroke.wiggleIntensity > 0.01f) {
                        if (commonSpeed == null) {
                            commonSpeed = stroke.animSpeed
                        } else if (kotlin.math.abs(commonSpeed - stroke.animSpeed) > 0.02f) {
                            uniformSpeed = false
                            break
                        }
                    }
                }
                if (uniformSpeed) {
                    val speed = commonSpeed ?: 1f
                    val boilFps = (8f * speed).roundToInt().coerceIn(1, 30)
                    val loopFrames = layer.motion.boilLoopFrames.coerceAtLeast(2)
                    val rawFrame = floor(timeSec * boilFps).toInt()
                    val bucket = ((rawFrame % loopFrames) + loopFrames) % loopFrames
                    val quantizedSec = (bucket + 0.5f) / boilFps.toFloat()
                    bucket to quantizedSec
                } else {
                    quantizeLoop(timeSec, loopDurationSec)
                }
            }
            LayerAnimationKind.FULL_LOOP -> quantizeLoop(timeSec, loopDurationSec)
        }
    }

    private fun quantizeLoop(timeSec: Float, loopDurationSec: Float): Pair<Int, Float> {
        val loop = loopDurationSec.coerceAtLeast(0.25f)
        val slots = (loop * 24f).roundToInt().coerceIn(12, 72)
        val norm = (((timeSec % loop) + loop) % loop) / loop
        val bucket = (norm * slots).toInt().coerceIn(0, slots - 1)
        val quantizedSec = (bucket.toFloat() / slots.toFloat()) * loop
        return bucket to quantizedSec
    }

    fun buildKey(
        document: ProjectDocument,
        layer: DrawingLayer,
        timeBucket: Int
    ): LayerBakeKey {
        val first = layer.strokes.firstOrNull()
        val last = layer.strokes.lastOrNull()
        return LayerBakeKey(
            projectId = document.id,
            canvasWidth = document.canvasWidth,
            canvasHeight = document.canvasHeight,
            loopDurationSec = document.loopDurationSec,
            layerId = layer.id,
            strokeCount = layer.strokes.size,
            firstStrokeId = first?.id,
            lastStrokeId = last?.id,
            lastStrokePoints = last?.points?.size ?: 0,
            opacity = layer.opacity,
            blendMode = layer.blendMode,
            motion = layer.motion,
            image = layer.image,
            timeBucket = timeBucket
        )
    }
}
