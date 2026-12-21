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
    val boilEnabled: Boolean,
    val boilAmplitude: Float,
    val boilFps: Int,
    val boilLoopFrames: Int,
    val image: LayerImage?,
    val timeBucket: Int
)

object LayerRenderCacheSupport {

    fun usesContinuousLoopPhase(brushType: BrushType): Boolean = when (brushType) {
        BrushType.WAVE_LIQUID,
        BrushType.PULSE_BREATH,
        BrushType.FRAME_ECHO,
        BrushType.ELECTRIC_NEON,
        BrushType.SPARKLE_DUST,
        BrushType.CHROMATIC_FLOW,
        BrushType.BUBBLE_POP,
        BrushType.MARCHING_STITCH,
        BrushType.FLAME_EMBER,
        BrushType.ORBIT_RIBBON -> true
        else -> false
    }

    fun classifyLayerAnimation(layer: DrawingLayer): LayerAnimationKind {
        var hasBoil = layer.motion.boilEnabled && layer.motion.boilAmplitude > 0.01f
        for (stroke in layer.strokes) {
            if (stroke.isEraser) continue
            if (usesContinuousLoopPhase(stroke.brushType)) return LayerAnimationKind.FULL_LOOP
            val spec = BrushCatalog.spec(stroke.brushType)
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
                    val strokeBoil = spec.baseBoilPx * stroke.wiggleIntensity
                    val layerBoil = if (layer.motion.boilEnabled) layer.motion.boilAmplitude else 0f
                    if (strokeBoil + layerBoil > 0.01f) {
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
                    val baseFps = if (layer.motion.boilEnabled) layer.motion.boilFps else 8
                    val boilFps = (baseFps * speed).roundToInt().coerceIn(1, 30)
                    val loopFrames = layer.motion.boilLoopFrames.coerceAtLeast(2)
                    val rawFrame = floor(timeSec * boilFps).toInt()
                    val bucket = ((rawFrame % loopFrames) + loopFrames) % loopFrames
                    val quantizedSec = (bucket + 0.5f) / boilFps.toFloat()
                    bucket to quantizedSec
                } else {
                    // Mixed animSpeed boil strokes: quantize to a compact 12-bucket loop instead of 72
                    // so cache hit rate stays high on mobile and desktop GPUs.
                    val slots = 12
                    val rawFrame = floor(timeSec * 8f).toInt()
                    val bucket = ((rawFrame % slots) + slots) % slots
                    val quantizedSec = (bucket + 0.5f) / 8f
                    bucket to quantizedSec
                }
            }
            LayerAnimationKind.FULL_LOOP -> quantizeLoop(timeSec, loopDurationSec)
        }
    }

    fun canIncrementallyAppend(prev: LayerBakeKey, next: LayerBakeKey): Boolean {
        return prev.projectId == next.projectId &&
            prev.canvasWidth == next.canvasWidth &&
            prev.canvasHeight == next.canvasHeight &&
            prev.layerId == next.layerId &&
            prev.timeBucket == next.timeBucket &&
            prev.strokeCount + 1 == next.strokeCount &&
            prev.firstStrokeId == next.firstStrokeId &&
            prev.image == next.image &&
            prev.boilEnabled == next.boilEnabled &&
            prev.boilAmplitude == next.boilAmplitude &&
            prev.boilFps == next.boilFps &&
            prev.boilLoopFrames == next.boilLoopFrames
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
            boilEnabled = layer.motion.boilEnabled,
            boilAmplitude = layer.motion.boilAmplitude,
            boilFps = layer.motion.boilFps,
            boilLoopFrames = layer.motion.boilLoopFrames,
            image = layer.image,
            timeBucket = timeBucket
        )
    }
}
