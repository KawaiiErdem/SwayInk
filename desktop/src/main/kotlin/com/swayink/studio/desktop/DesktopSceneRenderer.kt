package com.swayink.studio.desktop

import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerAnimationKind
import com.swayink.studio.core.engine.LayerBakeKey
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerRenderCacheSupport
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import com.swayink.studio.export.GifEncoder
import com.swayink.studio.export.resolveExportDimensions
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class DesktopImageCache(private val storage: DesktopStorage) {
    private val cache = ConcurrentHashMap<String, Image>()

    fun getOrLoad(projectId: String, assetFileName: String): Image? {
        val key = "$projectId/$assetFileName"
        cache[key]?.let { return it }
        val file = storage.imageAssetFile(projectId, assetFileName)
        if (!file.exists()) return null
        val img = runCatching { Image.makeFromEncoded(file.readBytes()) }.getOrNull() ?: return null
        cache[key] = img
        return img
    }

    fun clear() {
        cache.clear()
    }

    fun evict(projectId: String, assetFileName: String) {
        cache.remove("$projectId/$assetFileName")?.close()
    }
}

data class DesktopSceneRenderOptions(
    val showDraftingCheckerboard: Boolean = true,
    val showDraftingGrid: Boolean = false,
    val showOnionSkin: Boolean = true,
    val frameIndexOverride: Int? = null,
    val liveStroke: Stroke? = null,
    val liveStrokeLayerId: String? = null,
    val remoteLiveStrokes: List<Pair<String, Stroke>> = emptyList(),
    val bypassLayerCache: Boolean = false
)

class DesktopSceneRenderer(
    private val imageCache: DesktopImageCache? = null
) {
    private val renderLock = Any()
    private val strokeRenderer = DesktopBrushStrokeRenderer()
    private val bgPaint = Paint().apply { mode = PaintMode.FILL }
    private val checkerPaint = Paint().apply { mode = PaintMode.FILL }
    private var checkerShader: Shader? = null
    private val gridPaint = Paint().apply {
        isAntiAlias = true
        mode = PaintMode.STROKE
        strokeWidth = 1f
    }
    private val layerComposePaint = Paint().apply { isAntiAlias = true }
    private val imagePaint = Paint().apply { isAntiAlias = true }
    private val maxBakedEntries = 32
    private val bakedLayers = object : LinkedHashMap<LayerBakeKey, Image>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LayerBakeKey, Image>): Boolean {
            if (size > maxBakedEntries) {
                eldest.value.close()
                return true
            }
            return false
        }
    }

    fun clearLayerCache() = synchronized(renderLock) {
        for (img in bakedLayers.values) {
            img.close()
        }
        bakedLayers.clear()
    }

    fun renderScene(
        canvas: Canvas,
        document: ProjectDocument,
        timeSec: Float,
        options: DesktopSceneRenderOptions = DesktopSceneRenderOptions()
    ) = synchronized(renderLock) {
        val width = document.canvasWidth.toFloat()
        val height = document.canvasHeight.toFloat()

        if (document.transparentBackground) {
            if (options.showDraftingCheckerboard) {
                drawCheckerboard(canvas, document.canvasWidth, document.canvasHeight)
            } else {
                canvas.clear(0x00000000)
            }
        } else {
            bgPaint.color = document.backgroundColor or 0xFF000000.toInt()
            canvas.drawRect(Rect.makeWH(width, height), bgPaint)
        }

        if (options.showDraftingGrid) {
            drawDraftingGrid(canvas, document.canvasWidth, document.canvasHeight, document.backgroundColor)
        }

        val frameIndex = (options.frameIndexOverride ?: document.activeFrameIndex)
            .coerceIn(0, (document.frames.size - 1).coerceAtLeast(0))

        if (options.showOnionSkin && document.onionSkinEnabled && document.frames.size > 1) {
            val prevCount = document.onionSkinPrevCount.coerceIn(0, 3)
            for (offset in prevCount downTo 1) {
                val idx = frameIndex - offset
                if (idx >= 0) {
                    val alpha = (0.28f / offset).coerceIn(0.08f, 0.3f)
                    val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
                    drawOnionFrame(
                        canvas = canvas,
                        frame = document.frames[idx],
                        document = document,
                        timeSec = timeSec,
                        tintColor = (a shl 24) or (92 shl 16) or (148 shl 8) or 224
                    )
                }
            }
            val nextCount = document.onionSkinNextCount.coerceIn(0, 3)
            for (offset in 1..nextCount) {
                val idx = frameIndex + offset
                if (idx < document.frames.size) {
                    val alpha = (0.25f / offset).coerceIn(0.08f, 0.28f)
                    val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
                    drawOnionFrame(
                        canvas = canvas,
                        frame = document.frames[idx],
                        document = document,
                        timeSec = timeSec,
                        tintColor = (a shl 24) or (224 shl 16) or (164 shl 8) or 67
                    )
                }
            }
        }

        val activeFrame = document.frames.getOrNull(frameIndex) ?: return@synchronized
        val fallbackLiveLayerId = activeFrame.layers
            .lastOrNull { it.visible && it.opacity > 0.001f }
            ?.id
        val existingLayerIds = activeFrame.layers.mapTo(HashSet(activeFrame.layers.size)) { it.id }
        for (layer in activeFrame.layers) {
            if (!layer.visible || layer.opacity <= 0.001f) continue
            drawLayer(
                canvas = canvas,
                layer = layer,
                document = document,
                timeSec = timeSec,
                options = options,
                fallbackLiveLayerId = fallbackLiveLayerId,
                existingLayerIds = existingLayerIds
            )
        }
    }

    fun renderFrameToSurface(
        document: ProjectDocument,
        frameIndex: Int,
        timeSec: Float,
        targetWidth: Int = document.canvasWidth,
        targetHeight: Int = document.canvasHeight,
        showCheckerboard: Boolean = false
    ): Surface = synchronized(renderLock) {
        val safeW = targetWidth.coerceAtLeast(1)
        val safeH = targetHeight.coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(safeW, safeH)
        val canvas = surface.canvas
        val scaleX = safeW.toFloat() / document.canvasWidth.toFloat().coerceAtLeast(1f)
        val scaleY = safeH.toFloat() / document.canvasHeight.toFloat().coerceAtLeast(1f)
        canvas.save()
        canvas.scale(scaleX, scaleY)
        renderScene(
            canvas = canvas,
            document = document,
            timeSec = timeSec,
            options = DesktopSceneRenderOptions(
                showDraftingCheckerboard = showCheckerboard,
                showDraftingGrid = false,
                showOnionSkin = false,
                frameIndexOverride = frameIndex,
                bypassLayerCache = true
            )
        )
        canvas.restore()
        surface
    }

    fun renderThumbnailPngBytes(document: ProjectDocument, maxDimension: Int = 480): ByteArray = synchronized(renderLock) {
        val aspect = document.canvasWidth.toFloat() / document.canvasHeight.toFloat().coerceAtLeast(1f)
        val targetW: Int
        val targetH: Int
        if (aspect >= 1f) {
            targetW = maxDimension
            targetH = (maxDimension / aspect).roundToInt().coerceAtLeast(1)
        } else {
            targetH = maxDimension
            targetW = (maxDimension * aspect).roundToInt().coerceAtLeast(1)
        }
        val surface = renderFrameToSurface(
            document = document,
            frameIndex = document.activeFrameIndex,
            timeSec = 0f,
            targetWidth = targetW,
            targetHeight = targetH,
            showCheckerboard = document.transparentBackground
        )
        try {
            val snapshot = surface.makeImageSnapshot()
            try {
                val data = snapshot.encodeToData(EncodedImageFormat.PNG)
                data?.bytes ?: ByteArray(0)
            } finally {
                snapshot.close()
            }
        } finally {
            surface.close()
        }
    }

    fun readSurfaceArgbPixels(surface: Surface): IntArray {
        val w = surface.width
        val h = surface.height
        val info = ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
        val bmp = Bitmap()
        bmp.allocPixels(info)
        try {
            surface.readPixels(bmp, 0, 0)
            val bytes = bmp.readPixels(info, w * 4, 0, 0) ?: return IntArray(w * h)
            val pixels = IntArray(w * h)
            var bi = 0
            for (i in pixels.indices) {
                val r = bytes[bi].toInt() and 0xFF
                val g = bytes[bi + 1].toInt() and 0xFF
                val b = bytes[bi + 2].toInt() and 0xFF
                val a = bytes[bi + 3].toInt() and 0xFF
                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                bi += 4
            }
            return pixels
        } finally {
            bmp.close()
        }
    }

    fun sampleCanvasPixel(document: ProjectDocument, canvasX: Float, canvasY: Float, timeSec: Float): Int = synchronized(renderLock) {
        val surface = renderFrameToSurface(
            document = document,
            frameIndex = document.activeFrameIndex,
            timeSec = timeSec,
            targetWidth = document.canvasWidth,
            targetHeight = document.canvasHeight,
            showCheckerboard = false
        )
        try {
            val px = canvasX.roundToInt().coerceIn(0, surface.width - 1)
            val py = canvasY.roundToInt().coerceIn(0, surface.height - 1)
            val info = ImageInfo(1, 1, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
            val bmp = Bitmap()
            bmp.allocPixels(info)
            try {
                surface.readPixels(bmp, px, py)
                val bytes = bmp.readPixels(info, 4, 0, 0)
                if (bytes == null) {
                    0xFF1A1A1D.toInt()
                } else {
                    val r = bytes[0].toInt() and 0xFF
                    val g = bytes[1].toInt() and 0xFF
                    val b = bytes[2].toInt() and 0xFF
                    val a = bytes[3].toInt() and 0xFF
                    if (a < 12) {
                        if (document.transparentBackground) 0xFF1A1A1D.toInt() else (document.backgroundColor or 0xFF000000.toInt())
                    } else {
                        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            } finally {
                bmp.close()
            }
        } finally {
            surface.close()
        }
    }

    fun exportToBytes(
        document: ProjectDocument,
        config: ExportConfig,
        currentTimeSec: Float,
        onProgress: (Float) -> Unit = {}
    ): ByteArray = synchronized(renderLock) {
        val (outW, outH) = resolveExportDimensions(document.canvasWidth, document.canvasHeight, config)
        val exportDoc = if (config.format == ExportFormat.JPG || !config.includeTransparency) {
            document.copy(
                transparentBackground = false,
                backgroundColor = if (document.transparentBackground) 0xFFFFFFFF.toInt() else document.backgroundColor
            )
        } else {
            document
        }

        when (config.format) {
            ExportFormat.PNG, ExportFormat.JPG -> {
                onProgress(0.3f)
                val surface = renderFrameToSurface(
                    document = exportDoc,
                    frameIndex = exportDoc.activeFrameIndex,
                    timeSec = currentTimeSec,
                    targetWidth = outW,
                    targetHeight = outH,
                    showCheckerboard = false
                )
                try {
                    val fmt = if (config.format == ExportFormat.JPG) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
                    val snapshot = surface.makeImageSnapshot()
                    val bytes = try {
                        snapshot.encodeToData(fmt, 95)?.bytes ?: ByteArray(0)
                    } finally {
                        snapshot.close()
                    }
                    onProgress(1f)
                    bytes
                } finally {
                    surface.close()
                }
            }

            ExportFormat.GIF, ExportFormat.MP4, ExportFormat.TIMELAPSE_MP4 -> {
                val fps = config.fps.coerceIn(6, 30)
                val duration = exportDoc.loopDurationSec.coerceAtLeast(0.5f)
                val totalFrames = maxOf(1, (duration * fps).roundToInt())
                val delayMs = (1000f / fps).roundToInt().coerceAtLeast(20)
                val encoder = GifEncoder(
                    width = outW,
                    height = outH,
                    transparentEnabled = exportDoc.transparentBackground && config.includeTransparency
                )
                encoder.writeHeader()
                for (f in 0 until totalFrames) {
                    val t = (f.toFloat() / totalFrames.toFloat()) * duration
                    val frameIdx = if (exportDoc.frames.size > 1) {
                        ((t / duration) * exportDoc.frames.size).toInt() % exportDoc.frames.size
                    } else {
                        0
                    }
                    val surface = renderFrameToSurface(
                        document = exportDoc,
                        frameIndex = frameIdx,
                        timeSec = t,
                        targetWidth = outW,
                        targetHeight = outH,
                        showCheckerboard = false
                    )
                    try {
                        encoder.addFrame(readSurfaceArgbPixels(surface), delayMs)
                    } finally {
                        surface.close()
                    }
                    onProgress((f + 1).toFloat() / totalFrames.toFloat())
                }
                val bos = ByteArrayOutputStream()
                encoder.finish(bos)
                bos.toByteArray()
            }
        }
    }

    private fun isRemoteStrokeForLayer(
        remoteLayerId: String,
        currentLayerId: String,
        fallbackLiveLayerId: String?,
        existingLayerIds: Set<String>
    ): Boolean = remoteLayerId == currentLayerId ||
        (remoteLayerId !in existingLayerIds && currentLayerId == fallbackLiveLayerId)

    private fun drawLayer(
        canvas: Canvas,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float,
        options: DesktopSceneRenderOptions,
        fallbackLiveLayerId: String?,
        existingLayerIds: Set<String>
    ) {
        val hasLocalLive = options.liveStroke != null && options.liveStrokeLayerId == layer.id
        val hasRemoteLive = options.remoteLiveStrokes.any {
            isRemoteStrokeForLayer(it.first, layer.id, fallbackLiveLayerId, existingLayerIds)
        }
        val hasLiveEraser = (hasLocalLive && options.liveStroke!!.isEraser) ||
            options.remoteLiveStrokes.any {
                it.second.isEraser && isRemoteStrokeForLayer(it.first, layer.id, fallbackLiveLayerId, existingLayerIds)
            }

        if (layer.strokes.isEmpty() && layer.image == null) {
            if (hasLocalLive || hasRemoteLive) {
                drawLayerDirect(canvas, layer, document, timeSec, options, fallbackLiveLayerId, existingLayerIds)
            }
            return
        }

        val animKind = LayerRenderCacheSupport.classifyLayerAnimation(layer)
        if (!options.bypassLayerCache &&
            !hasLiveEraser &&
            animKind != LayerAnimationKind.FULL_LOOP &&
            document.canvasWidth in 1..4096 &&
            document.canvasHeight in 1..4096
        ) {
            val (bucket, quantizedTime) = LayerRenderCacheSupport.quantizeLayerTime(layer, timeSec, document.loopDurationSec)
            val key = LayerRenderCacheSupport.buildKey(document, layer, bucket).copy(opacity = 1f, blendMode = LayerBlendMode.NORMAL)
            val cached = bakedLayers[key] ?: run {
                val prevKey = if (layer.strokes.isNotEmpty()) {
                    bakedLayers.keys.firstOrNull { LayerRenderCacheSupport.canIncrementallyAppend(it, key) }
                } else {
                    null
                }
                val newImg = if (prevKey != null) {
                    val prevImg = bakedLayers[prevKey]!!
                    bakeLayerIncremental(prevImg, layer.strokes.last(), layer, document, quantizedTime)
                } else {
                    bakeLayerImage(layer, document, quantizedTime)
                }
                pruneStaleLayerEntries(layer.id, bucket)
                bakedLayers[key] = newImg
                newImg
            }

            val a = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            layerComposePaint.color = (a shl 24) or 0xFFFFFF
            layerComposePaint.blendMode = when (layer.blendMode) {
                LayerBlendMode.NORMAL -> BlendMode.SRC_OVER
                LayerBlendMode.MULTIPLY -> BlendMode.MULTIPLY
                LayerBlendMode.SCREEN -> BlendMode.SCREEN
                LayerBlendMode.ADD -> BlendMode.PLUS
            }
            val transform = MotionMath.evaluateLayerTransform(
                layer = layer,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec,
                canvasWidth = document.canvasWidth,
                canvasHeight = document.canvasHeight
            )
            val useSaveLayer = (hasLocalLive || hasRemoteLive) && (layer.opacity < 0.99f || layer.blendMode != LayerBlendMode.NORMAL)
            val saveId = if (useSaveLayer) {
                canvas.saveLayer(Rect.makeWH(document.canvasWidth.toFloat(), document.canvasHeight.toFloat()), layerComposePaint)
            } else {
                canvas.save()
            }
            try {
                canvas.save()
                canvas.translate(transform.pivotX + transform.translateX, transform.pivotY + transform.translateY)
                canvas.rotate(transform.rotationDeg)
                canvas.scale(transform.scaleX, transform.scaleY)
                canvas.translate(-transform.pivotX, -transform.pivotY)
                canvas.drawImage(cached, 0f, 0f, if (useSaveLayer) imagePaint.apply { color = 0xFFFFFFFF.toInt() } else layerComposePaint)
                if (hasLocalLive) {
                    strokeRenderer.drawStroke(
                        canvas = canvas,
                        stroke = options.liveStroke!!,
                        layerMotion = layer.motion,
                        timeSec = timeSec,
                        loopDurationSec = document.loopDurationSec
                    )
                }
                for ((remoteLayerId, remoteStroke) in options.remoteLiveStrokes) {
                    if (isRemoteStrokeForLayer(remoteLayerId, layer.id, fallbackLiveLayerId, existingLayerIds)) {
                        strokeRenderer.drawStroke(
                            canvas = canvas,
                            stroke = remoteStroke,
                            layerMotion = layer.motion,
                            timeSec = timeSec,
                            loopDurationSec = document.loopDurationSec
                        )
                    }
                }
                canvas.restore()
            } finally {
                canvas.restoreToCount(saveId)
            }
            return
        }

        drawLayerDirect(canvas, layer, document, timeSec, options, fallbackLiveLayerId, existingLayerIds)
    }

    private fun pruneStaleLayerEntries(layerId: String, timeBucket: Int) {
        val it = bakedLayers.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key.layerId == layerId && entry.key.timeBucket == timeBucket) {
                entry.value.close()
                it.remove()
            }
        }
    }

    private fun bakeLayerIncremental(
        prevImage: Image,
        newStroke: Stroke,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float
    ): Image {
        val surface = Surface.makeRasterN32Premul(document.canvasWidth, document.canvasHeight)
        try {
            val c = surface.canvas
            c.clear(0x00000000)
            c.drawImage(prevImage, 0f, 0f)
            strokeRenderer.drawStroke(
                canvas = c,
                stroke = newStroke,
                layerMotion = layer.motion,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec
            )
            return surface.makeImageSnapshot()
        } finally {
            surface.close()
        }
    }

    private fun bakeLayerImage(
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float
    ): Image {
        val surface = Surface.makeRasterN32Premul(document.canvasWidth, document.canvasHeight)
        try {
            val c = surface.canvas
            c.clear(0x00000000)
            drawLayerContents(
                canvas = c,
                layer = layer,
                document = document,
                timeSec = timeSec,
                options = DesktopSceneRenderOptions(bypassLayerCache = true),
                fallbackLiveLayerId = null,
                existingLayerIds = emptySet(),
                includeLiveStrokes = false,
                applyLayerTransform = false
            )
            return surface.makeImageSnapshot()
        } finally {
            surface.close()
        }
    }

    private fun drawLayerDirect(
        canvas: Canvas,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float,
        options: DesktopSceneRenderOptions,
        fallbackLiveLayerId: String?,
        existingLayerIds: Set<String>
    ) {
        val width = document.canvasWidth.toFloat()
        val height = document.canvasHeight.toFloat()

        val needsOffscreenLayer = layer.opacity < 0.99f ||
            layer.blendMode != LayerBlendMode.NORMAL ||
            layer.strokes.any { it.isEraser } ||
            (options.liveStroke != null && options.liveStrokeLayerId == layer.id && options.liveStroke.isEraser) ||
            options.remoteLiveStrokes.any {
                it.second.isEraser && isRemoteStrokeForLayer(it.first, layer.id, fallbackLiveLayerId, existingLayerIds)
            }

        val saveId = if (needsOffscreenLayer) {
            val a = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            layerComposePaint.color = (a shl 24) or 0xFFFFFF
            layerComposePaint.blendMode = when (layer.blendMode) {
                LayerBlendMode.NORMAL -> BlendMode.SRC_OVER
                LayerBlendMode.MULTIPLY -> BlendMode.MULTIPLY
                LayerBlendMode.SCREEN -> BlendMode.SCREEN
                LayerBlendMode.ADD -> BlendMode.PLUS
            }
            canvas.saveLayer(Rect.makeWH(width, height), layerComposePaint)
        } else {
            canvas.save()
        }

        try {
            drawLayerContents(
                canvas = canvas,
                layer = layer,
                document = document,
                timeSec = timeSec,
                options = options,
                fallbackLiveLayerId = fallbackLiveLayerId,
                existingLayerIds = existingLayerIds,
                includeLiveStrokes = true
            )
        } finally {
            canvas.restoreToCount(saveId)
        }
    }

    private fun drawLayerContents(
        canvas: Canvas,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float,
        options: DesktopSceneRenderOptions,
        fallbackLiveLayerId: String?,
        existingLayerIds: Set<String>,
        includeLiveStrokes: Boolean,
        applyLayerTransform: Boolean = true
    ) {
        canvas.save()
        if (applyLayerTransform) {
            val transform = MotionMath.evaluateLayerTransform(
                layer = layer,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec,
                canvasWidth = document.canvasWidth,
                canvasHeight = document.canvasHeight
            )
            canvas.translate(transform.pivotX + transform.translateX, transform.pivotY + transform.translateY)
            canvas.rotate(transform.rotationDeg)
            canvas.scale(transform.scaleX, transform.scaleY)
            canvas.translate(-transform.pivotX, -transform.pivotY)
        }

        val layerImg = layer.image
        if (layerImg != null && imageCache != null) {
            val img = imageCache.getOrLoad(document.id, layerImg.assetFileName)
            if (img != null) {
                val cx = layerImg.x + layerImg.width * 0.5f
                val cy = layerImg.y + layerImg.height * 0.5f
                val halfW = layerImg.width * layerImg.scale * 0.5f
                val halfH = layerImg.height * layerImg.scale * 0.5f
                val imgAlpha = (layerImg.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                imagePaint.color = (imgAlpha shl 24) or 0xFFFFFF
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(layerImg.rotationDeg)
                canvas.translate(-cx, -cy)
                canvas.drawImageRect(
                    img,
                    Rect.makeLTRB(cx - halfW, cy - halfH, cx + halfW, cy + halfH),
                    imagePaint
                )
                canvas.restore()
            }
        }

        for (stroke in layer.strokes) {
            strokeRenderer.drawStroke(
                canvas = canvas,
                stroke = stroke,
                layerMotion = layer.motion,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec
            )
        }

        if (includeLiveStrokes) {
            if (options.liveStroke != null && options.liveStrokeLayerId == layer.id) {
                strokeRenderer.drawStroke(
                    canvas = canvas,
                    stroke = options.liveStroke,
                    layerMotion = layer.motion,
                    timeSec = timeSec,
                    loopDurationSec = document.loopDurationSec
                )
            }

            for ((remoteLayerId, remoteStroke) in options.remoteLiveStrokes) {
                if (isRemoteStrokeForLayer(remoteLayerId, layer.id, fallbackLiveLayerId, existingLayerIds)) {
                    strokeRenderer.drawStroke(
                        canvas = canvas,
                        stroke = remoteStroke,
                        layerMotion = layer.motion,
                        timeSec = timeSec,
                        loopDurationSec = document.loopDurationSec
                    )
                }
            }
        }

        canvas.restore()
    }

    private fun drawOnionFrame(
        canvas: Canvas,
        frame: AnimationFrame,
        document: ProjectDocument,
        timeSec: Float,
        tintColor: Int
    ) {
        val onionAlpha = ((tintColor ushr 24) and 0xFF) / 255f
        val solidTint = 0xFF000000.toInt() or (tintColor and 0x00FFFFFF)

        for (layer in frame.layers) {
            if (!layer.visible || layer.opacity <= 0.01f) continue
            val transform = MotionMath.evaluateLayerTransform(
                layer = layer,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec,
                canvasWidth = document.canvasWidth,
                canvasHeight = document.canvasHeight
            )
            val a = (onionAlpha * layer.opacity * 255f).roundToInt().coerceIn(0, 255)
            layerComposePaint.color = (a shl 24) or 0xFFFFFF
            layerComposePaint.blendMode = BlendMode.SRC_OVER
            val saveId = canvas.saveLayer(
                Rect.makeWH(document.canvasWidth.toFloat(), document.canvasHeight.toFloat()),
                layerComposePaint
            )
            try {
                canvas.save()
                canvas.translate(transform.pivotX + transform.translateX, transform.pivotY + transform.translateY)
                canvas.rotate(transform.rotationDeg)
                canvas.scale(transform.scaleX, transform.scaleY)
                canvas.translate(-transform.pivotX, -transform.pivotY)

                for (stroke in layer.strokes) {
                    strokeRenderer.drawStroke(
                        canvas = canvas,
                        stroke = stroke,
                        layerMotion = layer.motion,
                        timeSec = timeSec,
                        loopDurationSec = document.loopDurationSec,
                        tintColorOverride = if (stroke.isEraser) null else solidTint
                    )
                }
                canvas.restore()
            } finally {
                canvas.restoreToCount(saveId)
            }
        }
    }

    private fun drawCheckerboard(canvas: Canvas, width: Int, height: Int) {
        val shader = checkerShader ?: run {
            val cell = 32
            val tile = Surface.makeRasterN32Premul(cell * 2, cell * 2)
            val tc = tile.canvas
            bgPaint.color = 0xFF1C1C20.toInt()
            tc.drawRect(Rect.makeWH(cell * 2f, cell * 2f), bgPaint)
            bgPaint.color = 0xFF26262B.toInt()
            tc.drawRect(Rect.makeLTRB(cell.toFloat(), 0f, cell * 2f, cell.toFloat()), bgPaint)
            tc.drawRect(Rect.makeLTRB(0f, cell.toFloat(), cell.toFloat(), cell * 2f), bgPaint)
            val img = tile.makeImageSnapshot()
            val created = img.makeShader(FilterTileMode.REPEAT, FilterTileMode.REPEAT)
            img.close()
            tile.close()
            checkerShader = created
            created
        }
        checkerPaint.shader = shader
        canvas.drawRect(Rect.makeWH(width.toFloat(), height.toFloat()), checkerPaint)
    }

    private fun drawDraftingGrid(canvas: Canvas, width: Int, height: Int, bgColor: Int) {
        val r = (bgColor ushr 16) and 0xFF
        val g = (bgColor ushr 8) and 0xFF
        val b = bgColor and 0xFF
        val luminance = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        gridPaint.color = if (luminance > 0.5f) {
            (26 shl 24) or (20 shl 16) or (20 shl 8) or 24
        } else {
            (28 shl 24) or (240 shl 16) or (236 shl 8) or 228
        }
        val step = 80f
        var x = step
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            x += step
        }
        var y = step
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
            y += step
        }
    }
}
