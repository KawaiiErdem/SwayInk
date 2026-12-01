package com.swayink.studio.core.engine

import kotlinx.serialization.Serializable
import java.util.UUID

fun newStudioId(): String = UUID.randomUUID().toString()

@Serializable
enum class LayerBlendMode(val displayName: String) {
    NORMAL("Normal"),
    MULTIPLY("Çarpma"),
    SCREEN("Ekran"),
    ADD("Ekleme")
}

@Serializable
enum class PivotMode(val displayName: String) {
    AUTO_CENTER("Otomatik"),
    CANVAS_CENTER("Tuval Merkezi"),
    CUSTOM("Özel Nokta")
}

@Serializable
enum class MotionEffectType(
    val displayName: String,
    val description: String,
    val defaultIntensity: Float,
    val minIntensity: Float,
    val maxIntensity: Float,
    val unitSuffix: String
) {
    SWING(
        displayName = "Sallama",
        description = "Pivot etrafında sağa sola salınım",
        defaultIntensity = 18f,
        minIntensity = 2f,
        maxIntensity = 90f,
        unitSuffix = "°"
    ),
    BOUNCE(
        displayName = "Zıplama",
        description = "Sıçrama ve esneme hareketi",
        defaultIntensity = 48f,
        minIntensity = 6f,
        maxIntensity = 260f,
        unitSuffix = "px"
    ),
    ZOOM_PULSE(
        displayName = "Yakınlaş / Uzaklaş",
        description = "Pivottan nefes alan ölçek değişimi",
        defaultIntensity = 0.18f,
        minIntensity = 0.02f,
        maxIntensity = 0.80f,
        unitSuffix = "x"
    ),
    FLOAT(
        displayName = "Süzülme",
        description = "Yumuşak havada süzülme dalgası",
        defaultIntensity = 24f,
        minIntensity = 4f,
        maxIntensity = 180f,
        unitSuffix = "px"
    ),
    SHAKE(
        displayName = "Sarsıntı",
        description = "Enerjik titreşim ve kamera sarsıntısı",
        defaultIntensity = 10f,
        minIntensity = 1f,
        maxIntensity = 60f,
        unitSuffix = "px"
    ),
    SPIN(
        displayName = "Dönme",
        description = "Pivot etrafında tam tur dönüş",
        defaultIntensity = 1f,
        minIntensity = 1f,
        maxIntensity = 1f,
        unitSuffix = "tur"
    ),
    ORBIT(
        displayName = "Yörünge",
        description = "Pivot çevresinde dairesel gezinme",
        defaultIntensity = 40f,
        minIntensity = 4f,
        maxIntensity = 220f,
        unitSuffix = "px"
    )
}

@Serializable
enum class MotionEasing(val displayName: String) {
    SINE("Yumuşak"),
    SPRING("Esnek"),
    LINEAR("Doğrusal"),
    SNAP("Keskin")
}

@Serializable
data class LayerTransformEffect(
    val id: String = newStudioId(),
    val type: MotionEffectType,
    val enabled: Boolean = true,
    val intensity: Float = type.defaultIntensity,
    val cyclesPerLoop: Int = 1,
    val phaseDeg: Float = 0f,
    val easing: MotionEasing = MotionEasing.SINE,
    val squashStretch: Float = 0.35f,
    val reverseDirection: Boolean = false
)

@Serializable
data class LayerMotion(
    val boilEnabled: Boolean = false,
    val boilAmplitude: Float = 2.4f,
    val boilFps: Int = 8,
    val boilLoopFrames: Int = 4,
    val pivotMode: PivotMode = PivotMode.AUTO_CENTER,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f,
    val effects: List<LayerTransformEffect> = emptyList()
) {
    val hasAnyMotion: Boolean
        get() = (boilEnabled && boilAmplitude > 0.01f) || effects.any { it.enabled }
}

@Serializable
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val tilt: Float = 0f,
    val orientation: Float = 0f,
    val dtMs: Int = 0
)

@Serializable
data class Stroke(
    val id: String = newStudioId(),
    val seed: Int = (Math.random() * Int.MAX_VALUE).toInt(),
    val brushType: BrushType = BrushType.WIGGLE_INK,
    val colorArgb: Int = 0xFF1A1A1D.toInt(),
    val baseSize: Float = 14f,
    val opacity: Float = 1f,
    val isEraser: Boolean = false,
    val pressureToSize: Boolean = true,
    val pressureToOpacity: Boolean = false,
    val wiggleIntensity: Float = 1f,
    val animSpeed: Float = 1f,
    val points: List<StrokePoint> = emptyList(),
    val createdOrder: Long = 0L
)

@Serializable
data class LayerImage(
    val assetFileName: String,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 800f,
    val height: Float = 600f,
    val rotationDeg: Float = 0f,
    val scale: Float = 1f,
    val opacity: Float = 1f
)

@Serializable
data class DrawingLayer(
    val id: String = newStudioId(),
    val name: String = "Katman 1",
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val strokes: List<Stroke> = emptyList(),
    val motion: LayerMotion = LayerMotion(),
    val image: LayerImage? = null
)

@Serializable
data class AnimationFrame(
    val id: String = newStudioId(),
    val layers: List<DrawingLayer> = listOf(DrawingLayer(name = "Katman 1"))
)

@Serializable
data class ProjectDocument(
    val schemaVersion: Int = 1,
    val id: String = newStudioId(),
    val name: String = "İsimsiz Çizim",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val canvasWidth: Int = 1920,
    val canvasHeight: Int = 1200,
    val backgroundColor: Int = 0xFFF7F4EE.toInt(),
    val transparentBackground: Boolean = false,
    val loopDurationSec: Float = 2.0f,
    val playbackFps: Int = 24,
    val frames: List<AnimationFrame> = listOf(AnimationFrame()),
    val activeFrameIndex: Int = 0,
    val activeLayerId: String = frames.firstOrNull()?.layers?.firstOrNull()?.id ?: "",
    val onionSkinEnabled: Boolean = false,
    val onionSkinPrevCount: Int = 1,
    val onionSkinNextCount: Int = 1
) {
    fun currentFrame(): AnimationFrame {
        val safeIdx = activeFrameIndex.coerceIn(0, (frames.size - 1).coerceAtLeast(0))
        return frames.getOrElse(safeIdx) { AnimationFrame() }
    }

    fun activeLayer(): DrawingLayer? {
        val frame = currentFrame()
        return frame.layers.firstOrNull { it.id == activeLayerId } ?: frame.layers.lastOrNull()
    }

    fun maxStrokeOrder(): Long {
        var maxOrder = 0L
        for (frame in frames) {
            for (layer in frame.layers) {
                for (stroke in layer.strokes) {
                    if (stroke.createdOrder > maxOrder) maxOrder = stroke.createdOrder
                }
            }
        }
        return maxOrder
    }

    val hasAnyMotion: Boolean
        get() = frames.size > 1 || frames.any { frame ->
            frame.layers.any { layer ->
                layer.motion.hasAnyMotion || layer.strokes.any { stroke ->
                    !stroke.isEraser && (BrushCatalog.spec(stroke.brushType).isAnimated || stroke.wiggleIntensity > 0.05f && BrushCatalog.spec(stroke.brushType).baseBoilPx > 0f)
                }
            }
        }
}

data class ProjectSummary(
    val id: String,
    val name: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val updatedAt: Long,
    val createdAt: Long,
    val layerCount: Int,
    val frameCount: Int,
    val hasMotion: Boolean,
    val transparentBackground: Boolean,
    val thumbnailPath: String?
)
