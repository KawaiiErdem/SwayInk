package com.swayink.studio.renderer

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerAnimationKind
import com.swayink.studio.core.engine.LayerBakeKey
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerRenderCacheSupport
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.Stroke
import kotlin.math.roundToInt

data class SceneRenderOptions(
    val showDraftingCheckerboard: Boolean = true,
    val showDraftingGrid: Boolean = false,
    val showOnionSkin: Boolean = true,
    val frameIndexOverride: Int? = null,
    val liveStroke: Stroke? = null,
    val liveStrokeLayerId: String? = null,
    val remoteLiveStrokes: List<Pair<String, Stroke>> = emptyList(),
    val maxStrokeOrder: Long? = null,
    val partialStrokeReveal: Float = 1f,
    val bypassLayerCache: Boolean = false
)

class CanvasSceneRenderer(
    private val imageCache: ProjectImageCache? = null
) {

    private val renderLock = Any()
    private val strokeRenderer = BrushStrokeRenderer()
    private val bgPaint = Paint()
    private val checkerPaint = Paint()
    private var checkerShader: BitmapShader? = null
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f
    }
    private val layerComposePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val imageRect = RectF()
    private val maxBakedEntries = 20
    private val bakedLayers = object : LinkedHashMap<LayerBakeKey, Bitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LayerBakeKey, Bitmap>): Boolean {
            if (size > maxBakedEntries) {
                if (!eldest.value.isRecycled) {
                    eldest.value.recycle()
                }
                return true
            }
            return false
        }
    }

    fun clearLayerCache() = synchronized(renderLock) {
        for (bmp in bakedLayers.values) {
            if (!bmp.isRecycled) bmp.recycle()
        }
        bakedLayers.clear()
    }

    fun renderScene(
        canvas: Canvas,
        document: ProjectDocument,
        timeSec: Float,
        options: SceneRenderOptions = SceneRenderOptions()
    ) = synchronized(renderLock) {
        val width = document.canvasWidth.toFloat()
        val height = document.canvasHeight.toFloat()

        // 1. Background / Transparency checkerboard
        if (document.transparentBackground) {
            if (options.showDraftingCheckerboard) {
                drawCheckerboard(canvas, document.canvasWidth, document.canvasHeight)
            } else {
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
        } else {
            bgPaint.color = document.backgroundColor
            canvas.drawRect(0f, 0f, width, height, bgPaint)
        }

        // 2. Optional drafting grid (editor only)
        if (options.showDraftingGrid) {
            drawDraftingGrid(canvas, document.canvasWidth, document.canvasHeight, document.backgroundColor)
        }

        val frameIndex = (options.frameIndexOverride ?: document.activeFrameIndex)
            .coerceIn(0, (document.frames.size - 1).coerceAtLeast(0))

        // 3. Onion Skin (previous and next frames)
        if (options.showOnionSkin && document.onionSkinEnabled && document.frames.size > 1) {
            val prevCount = document.onionSkinPrevCount.coerceIn(0, 3)
            for (offset in prevCount downTo 1) {
                val idx = frameIndex - offset
                if (idx >= 0) {
                    val alpha = (0.28f / offset).coerceIn(0.08f, 0.3f)
                    drawOnionFrame(
                        canvas = canvas,
                        frame = document.frames[idx],
                        document = document,
                        timeSec = timeSec,
                        tintColor = Color.argb((alpha * 255).roundToInt(), 92, 148, 224)
                    )
                }
            }
            val nextCount = document.onionSkinNextCount.coerceIn(0, 3)
            for (offset in 1..nextCount) {
                val idx = frameIndex + offset
                if (idx < document.frames.size) {
                    val alpha = (0.25f / offset).coerceIn(0.08f, 0.28f)
                    drawOnionFrame(
                        canvas = canvas,
                        frame = document.frames[idx],
                        document = document,
                        timeSec = timeSec,
                        tintColor = Color.argb((alpha * 255).roundToInt(), 224, 164, 67)
                    )
                }
            }
        }

        // 4. Active frame layers bottom-to-top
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

    fun renderFrameToBitmap(
        document: ProjectDocument,
        frameIndex: Int,
        timeSec: Float,
        targetWidth: Int = document.canvasWidth,
        targetHeight: Int = document.canvasHeight,
        showCheckerboard: Boolean = false,
        maxStrokeOrder: Long? = null,
        partialStrokeReveal: Float = 1f
    ): Bitmap = synchronized(renderLock) {
        val safeW = targetWidth.coerceAtLeast(1)
        val safeH = targetHeight.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scaleX = safeW.toFloat() / document.canvasWidth.toFloat()
        val scaleY = safeH.toFloat() / document.canvasHeight.toFloat()

        canvas.save()
        canvas.scale(scaleX, scaleY)
        val frameDoc = document.copy(activeFrameIndex = frameIndex.coerceIn(0, (document.frames.size - 1).coerceAtLeast(0)))
        renderScene(
            canvas = canvas,
            document = frameDoc,
            timeSec = timeSec,
            options = SceneRenderOptions(
                showDraftingCheckerboard = showCheckerboard,
                showDraftingGrid = false,
                showOnionSkin = false,
                maxStrokeOrder = maxStrokeOrder,
                partialStrokeReveal = partialStrokeReveal,
                bypassLayerCache = true
            )
        )
        canvas.restore()
        bitmap
    }

    fun renderThumbnail(document: ProjectDocument, maxDimension: Int = 512): Bitmap = synchronized(renderLock) {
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
        renderFrameToBitmap(
            document = document,
            frameIndex = document.activeFrameIndex,
            timeSec = 0f,
            targetWidth = targetW,
            targetHeight = targetH,
            showCheckerboard = document.transparentBackground
        )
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
        options: SceneRenderOptions,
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
            options.maxStrokeOrder == null &&
            !hasLiveEraser &&
            animKind != LayerAnimationKind.FULL_LOOP &&
            document.canvasWidth in 1..4096 &&
            document.canvasHeight in 1..4096
        ) {
            val (bucket, quantizedTime) = LayerRenderCacheSupport.quantizeLayerTime(layer, timeSec, document.loopDurationSec)
            val key = LayerRenderCacheSupport.buildKey(document, layer, bucket).copy(opacity = 1f, blendMode = LayerBlendMode.NORMAL)
            val cached = bakedLayers[key]?.takeIf { !it.isRecycled } ?: run {
                val prevKey = if (layer.strokes.isNotEmpty()) {
                    bakedLayers.entries.firstOrNull { !it.value.isRecycled && LayerRenderCacheSupport.canIncrementallyAppend(it.key, key) }?.key
                } else {
                    null
                }
                val newBmp = if (prevKey != null) {
                    val prevBmp = bakedLayers[prevKey]!!
                    bakeLayerIncremental(prevBmp, layer.strokes.last(), layer, document, quantizedTime)
                } else {
                    bakeLayerBitmap(layer, document, quantizedTime)
                }
                pruneStaleLayerEntries(layer.id, bucket)
                bakedLayers[key] = newBmp
                newBmp
            }

            layerComposePaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
            layerComposePaint.xfermode = when (layer.blendMode) {
                LayerBlendMode.NORMAL -> null
                LayerBlendMode.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                LayerBlendMode.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                LayerBlendMode.ADD -> PorterDuffXfermode(PorterDuff.Mode.ADD)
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
                canvas.saveLayer(0f, 0f, document.canvasWidth.toFloat(), document.canvasHeight.toFloat(), layerComposePaint)
            } else {
                canvas.save()
            }
            try {
                canvas.save()
                canvas.translate(transform.pivotX + transform.translateX, transform.pivotY + transform.translateY)
                canvas.rotate(transform.rotationDeg)
                canvas.scale(transform.scaleX, transform.scaleY)
                canvas.translate(-transform.pivotX, -transform.pivotY)
                canvas.drawBitmap(cached, 0f, 0f, if (useSaveLayer) null else layerComposePaint)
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
                if (!entry.value.isRecycled) entry.value.recycle()
                it.remove()
            }
        }
    }

    private fun bakeLayerIncremental(
        prevBmp: Bitmap,
        newStroke: Stroke,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float
    ): Bitmap {
        val bmp = Bitmap.createBitmap(document.canvasWidth, document.canvasHeight, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawBitmap(prevBmp, 0f, 0f, null)
        strokeRenderer.drawStroke(
            canvas = c,
            stroke = newStroke,
            layerMotion = layer.motion,
            timeSec = timeSec,
            loopDurationSec = document.loopDurationSec
        )
        return bmp
    }

    private fun bakeLayerBitmap(
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float
    ): Bitmap {
        val bmp = Bitmap.createBitmap(document.canvasWidth, document.canvasHeight, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawLayerContents(
            canvas = c,
            layer = layer,
            document = document,
            timeSec = timeSec,
            options = SceneRenderOptions(bypassLayerCache = true),
            fallbackLiveLayerId = null,
            existingLayerIds = emptySet(),
            includeLiveStrokes = false,
            applyLayerTransform = false
        )
        return bmp
    }

    private fun drawLayerDirect(
        canvas: Canvas,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float,
        options: SceneRenderOptions,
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
            layerComposePaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
            layerComposePaint.xfermode = when (layer.blendMode) {
                LayerBlendMode.NORMAL -> null
                LayerBlendMode.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                LayerBlendMode.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                LayerBlendMode.ADD -> PorterDuffXfermode(PorterDuff.Mode.ADD)
            }
            canvas.saveLayer(0f, 0f, width, height, layerComposePaint)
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
        options: SceneRenderOptions,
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
            val bmp = imageCache.getOrLoad(document.id, layerImg.assetFileName)
            if (bmp != null && !bmp.isRecycled) {
                val cx = layerImg.x + layerImg.width * 0.5f
                val cy = layerImg.y + layerImg.height * 0.5f
                val halfW = layerImg.width * layerImg.scale * 0.5f
                val halfH = layerImg.height * layerImg.scale * 0.5f
                imagePaint.alpha = (layerImg.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                canvas.save()
                canvas.rotate(layerImg.rotationDeg, cx, cy)
                imageRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
                canvas.drawBitmap(bmp, null, imageRect, imagePaint)
                canvas.restore()
            }
        }

        val maxOrder = options.maxStrokeOrder
        for (stroke in layer.strokes) {
            if (maxOrder != null && stroke.createdOrder > maxOrder) continue
            val reveal = if (maxOrder != null && stroke.createdOrder == maxOrder) {
                options.partialStrokeReveal
            } else {
                1f
            }
            strokeRenderer.drawStroke(
                canvas = canvas,
                stroke = stroke,
                layerMotion = layer.motion,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec,
                revealFraction = reveal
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
        val onionAlpha = Color.alpha(tintColor) / 255f
        val solidTint = Color.rgb(Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor))

        for (layer in frame.layers) {
            if (!layer.visible || layer.opacity <= 0.01f) continue
            val transform = MotionMath.evaluateLayerTransform(
                layer = layer,
                timeSec = timeSec,
                loopDurationSec = document.loopDurationSec,
                canvasWidth = document.canvasWidth,
                canvasHeight = document.canvasHeight
            )
            layerComposePaint.alpha = (onionAlpha * layer.opacity * 255f).roundToInt().coerceIn(0, 255)
            layerComposePaint.xfermode = null
            val saveId = canvas.saveLayer(
                0f,
                0f,
                document.canvasWidth.toFloat(),
                document.canvasHeight.toFloat(),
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
            val tile = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
            val tc = Canvas(tile)
            bgPaint.color = Color.rgb(28, 28, 32)
            tc.drawRect(0f, 0f, cell * 2f, cell * 2f, bgPaint)
            bgPaint.color = Color.rgb(38, 38, 43)
            tc.drawRect(cell.toFloat(), 0f, cell * 2f, cell.toFloat(), bgPaint)
            tc.drawRect(0f, cell.toFloat(), cell.toFloat(), cell * 2f, bgPaint)
            val created = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            checkerShader = created
            created
        }
        checkerPaint.shader = shader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), checkerPaint)
    }

    private fun drawDraftingGrid(canvas: Canvas, width: Int, height: Int, bgColor: Int) {
        val luminance = (0.299f * Color.red(bgColor) + 0.587f * Color.green(bgColor) + 0.114f * Color.blue(bgColor)) / 255f
        gridPaint.color = if (luminance > 0.5f) Color.argb(26, 20, 20, 24) else Color.argb(28, 240, 236, 228)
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
