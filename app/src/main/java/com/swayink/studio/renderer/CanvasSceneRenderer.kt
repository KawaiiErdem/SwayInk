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
import kotlin.math.floor
import kotlin.math.max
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
    private class FullLoopEntry(
        val key: LayerBakeKey,
        val bitmap: Bitmap,
        val scale: Float
    )

    private class OnionCacheEntry(
        val signature: String,
        val bitmap: Bitmap,
        val scale: Float
    )

    private val renderLock = Any()
    private val strokeRenderer = BrushStrokeRenderer()
    private val bgPaint = Paint()
    private val checkerPaint = Paint()
    private var checkerShader: BitmapShader? = null
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f
    }
    private val layerComposePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val multiplyXfer = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    private val screenXfer = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    private val addXfer = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val imageRect = RectF()
    private val destRect = RectF()
    private val scratchLayerIds = HashSet<String>(16)

    // Cap interactive layer cache bitmaps so 2048+ canvases stay fast & low-RAM on mobile GPUs.
    // Exports always bypass this cache and render at full document resolution.
    private val interactiveBakeMaxDim = 1280
    private val maxBakedEntries = 18
    private val bakedLayers = object : LinkedHashMap<LayerBakeKey, Pair<Bitmap, Float>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LayerBakeKey, Pair<Bitmap, Float>>): Boolean {
            return size > maxBakedEntries
        }
    }

    // Reusable 24-FPS offscreen frame cache for FULL_LOOP brushes (neon, liquid, sparkle, etc.)
    private val fullLoopCache = HashMap<String, FullLoopEntry>(8)

    // Reusable cached bitmaps for previous/next onion skin frames
    private val onionCache = HashMap<Int, OnionCacheEntry>(4)

    fun clearLayerCache() = synchronized(renderLock) {
        bakedLayers.clear()
        fullLoopCache.clear()
        onionCache.clear()
    }

    fun isSceneAnimated(document: ProjectDocument): Boolean {
        if (document.frames.size > 1) return true
        val activeFrame = document.frames.getOrNull(document.activeFrameIndex) ?: return false
        for (layer in activeFrame.layers) {
            if (!layer.visible || layer.opacity <= 0.001f) continue
            if (layer.motion.hasAnyMotion) return true
            if (LayerRenderCacheSupport.classifyLayerAnimation(layer) != LayerAnimationKind.STATIC) return true
        }
        return false
    }

    private fun computeInteractiveBakeScale(width: Int, height: Int): Float {
        val maxSide = max(width, height)
        return if (maxSide > interactiveBakeMaxDim) {
            interactiveBakeMaxDim.toFloat() / maxSide.toFloat()
        } else {
            1f
        }
    }

    private fun blendXfer(mode: LayerBlendMode): PorterDuffXfermode? = when (mode) {
        LayerBlendMode.NORMAL -> null
        LayerBlendMode.MULTIPLY -> multiplyXfer
        LayerBlendMode.SCREEN -> screenXfer
        LayerBlendMode.ADD -> addXfer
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

        // 3. Onion Skin (previous and next frames, cached to avoid per-frame saveLayer + stroke rasterization)
        if (options.showOnionSkin && document.onionSkinEnabled && document.frames.size > 1) {
            val prevCount = document.onionSkinPrevCount.coerceIn(0, 3)
            for (offset in prevCount downTo 1) {
                val idx = frameIndex - offset
                if (idx >= 0) {
                    val alpha = (0.28f / offset).coerceIn(0.08f, 0.3f)
                    drawOnionFrameCached(
                        canvas = canvas,
                        frameIndex = idx,
                        frame = document.frames[idx],
                        document = document,
                        timeSec = timeSec,
                        tintColor = Color.argb((alpha * 255).roundToInt(), 92, 148, 224),
                        bypassCache = options.bypassLayerCache
                    )
                }
            }
            val nextCount = document.onionSkinNextCount.coerceIn(0, 3)
            for (offset in 1..nextCount) {
                val idx = frameIndex + offset
                if (idx < document.frames.size) {
                    val alpha = (0.25f / offset).coerceIn(0.08f, 0.28f)
                    drawOnionFrameCached(
                        canvas = canvas,
                        frameIndex = idx,
                        frame = document.frames[idx],
                        document = document,
                        timeSec = timeSec,
                        tintColor = Color.argb((alpha * 255).roundToInt(), 224, 164, 67),
                        bypassCache = options.bypassLayerCache
                    )
                }
            }
        }

        // 4. Active frame layers bottom-to-top
        val activeFrame = document.frames.getOrNull(frameIndex) ?: return@synchronized
        val hasRemoteStrokes = options.remoteLiveStrokes.isNotEmpty()
        var fallbackLiveLayerId: String? = null
        if (hasRemoteStrokes) {
            scratchLayerIds.clear()
            for (l in activeFrame.layers) {
                scratchLayerIds.add(l.id)
                if (l.visible && l.opacity > 0.001f) fallbackLiveLayerId = l.id
            }
        }
        destRect.set(0f, 0f, width, height)
        for (layer in activeFrame.layers) {
            if (!layer.visible || layer.opacity <= 0.001f) continue
            drawLayer(
                canvas = canvas,
                layer = layer,
                document = document,
                timeSec = timeSec,
                options = options,
                fallbackLiveLayerId = fallbackLiveLayerId,
                existingLayerIds = if (hasRemoteStrokes) scratchLayerIds else emptySet()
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
        var hasRemoteLive = false
        var hasRemoteEraser = false
        if (options.remoteLiveStrokes.isNotEmpty()) {
            for ((remoteLayerId, remoteStroke) in options.remoteLiveStrokes) {
                if (isRemoteStrokeForLayer(remoteLayerId, layer.id, fallbackLiveLayerId, existingLayerIds)) {
                    hasRemoteLive = true
                    if (remoteStroke.isEraser) hasRemoteEraser = true
                }
            }
        }
        val hasLiveEraser = (hasLocalLive && options.liveStroke!!.isEraser) || hasRemoteEraser

        if (layer.strokes.isEmpty() && layer.image == null) {
            if (hasLocalLive || hasRemoteLive) {
                drawLayerDirect(canvas, layer, document, timeSec, options, fallbackLiveLayerId, existingLayerIds)
            }
            return
        }

        val animKind = LayerRenderCacheSupport.classifyLayerAnimation(layer)
        val canUseInteractiveCache = !options.bypassLayerCache &&
            options.maxStrokeOrder == null &&
            !hasLiveEraser &&
            document.canvasWidth in 1..4096 &&
            document.canvasHeight in 1..4096

        if (canUseInteractiveCache) {
            val bakedBmp: Bitmap
            if (animKind == LayerAnimationKind.FULL_LOOP) {
                // Quantize FULL_LOOP brushes (neon, sparkle, liquid, flame...) to 24 FPS in a reusable per-layer buffer
                // so 120 Hz phones never re-rasterize complex paths 120 times per second.
                val loop = document.loopDurationSec.coerceAtLeast(0.25f)
                val bucket = floor((((timeSec % loop) + loop) % loop) * 24f).toInt()
                val qTime = bucket.toFloat() / 24f
                val key = LayerRenderCacheSupport.buildKey(document, layer, bucket).copy(opacity = 1f, blendMode = LayerBlendMode.NORMAL)
                val bakeScale = computeInteractiveBakeScale(document.canvasWidth, document.canvasHeight)
                val targetW = (document.canvasWidth * bakeScale).roundToInt().coerceAtLeast(1)
                val targetH = (document.canvasHeight * bakeScale).roundToInt().coerceAtLeast(1)
                val existing = fullLoopCache[layer.id]
                if (existing != null && existing.key == key && existing.bitmap.width == targetW && existing.bitmap.height == targetH) {
                    bakedBmp = existing.bitmap
                } else {
                    val bmp = if (existing != null && !existing.bitmap.isRecycled &&
                        existing.bitmap.isMutable && existing.bitmap.width == targetW && existing.bitmap.height == targetH
                    ) {
                        existing.bitmap.eraseColor(Color.TRANSPARENT)
                        existing.bitmap
                    } else {
                        Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    }
                    val c = Canvas(bmp)
                    c.scale(bakeScale, bakeScale)
                    drawLayerContents(
                        canvas = c,
                        layer = layer,
                        document = document,
                        timeSec = qTime,
                        options = SceneRenderOptions(bypassLayerCache = true),
                        fallbackLiveLayerId = null,
                        existingLayerIds = emptySet(),
                        includeLiveStrokes = false,
                        applyLayerTransform = false
                    )
                    fullLoopCache[layer.id] = FullLoopEntry(key, bmp, bakeScale)
                    bakedBmp = bmp
                }
            } else {
                val (bucket, quantizedTime) = LayerRenderCacheSupport.quantizeLayerTime(layer, timeSec, document.loopDurationSec)
                val key = LayerRenderCacheSupport.buildKey(document, layer, bucket).copy(opacity = 1f, blendMode = LayerBlendMode.NORMAL)
                val bakeScale = computeInteractiveBakeScale(document.canvasWidth, document.canvasHeight)
                val hit = bakedLayers[key]?.takeIf { !it.first.isRecycled }
                if (hit != null) {
                    bakedBmp = hit.first
                } else {
                    val prevEntry = if (layer.strokes.isNotEmpty()) {
                        bakedLayers.entries.firstOrNull {
                            !it.value.first.isRecycled &&
                                it.value.first.isMutable &&
                                LayerRenderCacheSupport.canIncrementallyAppend(it.key, key)
                        }
                    } else {
                        null
                    }
                    val newBmp = if (prevEntry != null) {
                        val reusedBmp = prevEntry.value.first
                        val reusedScale = prevEntry.value.second
                        bakedLayers.remove(prevEntry.key)
                        bakeLayerIncrementalInPlace(reusedBmp, reusedScale, layer.strokes.last(), layer, document, quantizedTime)
                        reusedBmp
                    } else {
                        bakeLayerBitmap(layer, document, quantizedTime, bakeScale)
                    }
                    pruneStaleLayerEntries(layer.id, bucket, layer.strokes.size)
                    bakedLayers[key] = newBmp to bakeScale
                    bakedBmp = newBmp
                }
            }

            layerComposePaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
            layerComposePaint.xfermode = blendXfer(layer.blendMode)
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
                destRect.set(0f, 0f, document.canvasWidth.toFloat(), document.canvasHeight.toFloat())
                canvas.drawBitmap(bakedBmp, null, destRect, if (useSaveLayer) null else layerComposePaint)
                if (hasLocalLive) {
                    strokeRenderer.drawStroke(
                        canvas = canvas,
                        stroke = options.liveStroke!!,
                        layerMotion = layer.motion,
                        timeSec = timeSec,
                        loopDurationSec = document.loopDurationSec
                    )
                }
                if (hasRemoteLive) {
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
            } finally {
                canvas.restoreToCount(saveId)
            }
            return
        }

        drawLayerDirect(canvas, layer, document, timeSec, options, fallbackLiveLayerId, existingLayerIds)
    }

    private fun pruneStaleLayerEntries(layerId: String, timeBucket: Int, strokeCount: Int) {
        val it = bakedLayers.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key.layerId == layerId &&
                (entry.key.timeBucket == timeBucket || entry.key.strokeCount != strokeCount && entry.key.strokeCount + 1 != strokeCount)
            ) {
                it.remove()
            }
        }
    }

    private fun bakeLayerIncrementalInPlace(
        targetBmp: Bitmap,
        bakeScale: Float,
        newStroke: Stroke,
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float
    ) {
        val c = Canvas(targetBmp)
        if (bakeScale != 1f) {
            c.scale(bakeScale, bakeScale)
        }
        strokeRenderer.drawStroke(
            canvas = c,
            stroke = newStroke,
            layerMotion = layer.motion,
            timeSec = timeSec,
            loopDurationSec = document.loopDurationSec
        )
    }

    private fun bakeLayerBitmap(
        layer: DrawingLayer,
        document: ProjectDocument,
        timeSec: Float,
        bakeScale: Float
    ): Bitmap {
        val targetW = (document.canvasWidth * bakeScale).roundToInt().coerceAtLeast(1)
        val targetH = (document.canvasHeight * bakeScale).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (bakeScale != 1f) {
            c.scale(bakeScale, bakeScale)
        }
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
            layerComposePaint.xfermode = blendXfer(layer.blendMode)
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

            if (options.remoteLiveStrokes.isNotEmpty()) {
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
        }

        canvas.restore()
    }

    private fun drawOnionFrameCached(
        canvas: Canvas,
        frameIndex: Int,
        frame: AnimationFrame,
        document: ProjectDocument,
        timeSec: Float,
        tintColor: Int,
        bypassCache: Boolean
    ) {
        if (bypassCache) {
            drawOnionFrameDirect(canvas, frame, document, timeSec, tintColor)
            return
        }
        val onionAlpha = Color.alpha(tintColor) / 255f
        val solidTint = Color.rgb(Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor))
        val bakeScale = computeInteractiveBakeScale(document.canvasWidth, document.canvasHeight) * 0.75f
        val targetW = (document.canvasWidth * bakeScale).roundToInt().coerceAtLeast(1)
        val targetH = (document.canvasHeight * bakeScale).roundToInt().coerceAtLeast(1)
        val sb = StringBuilder(64)
        sb.append(document.id).append(':').append(frame.id).append(':').append(solidTint).append(':')
        for (l in frame.layers) {
            if (!l.visible || l.opacity <= 0.01f) continue
            sb.append(l.id).append('#').append(l.strokes.size).append('#')
                .append(l.strokes.lastOrNull()?.id.orEmpty()).append(';')
        }
        val sig = sb.toString()
        val cached = onionCache[frameIndex]
        val bmp = if (cached != null && cached.signature == sig && cached.bitmap.width == targetW && cached.bitmap.height == targetH) {
            cached.bitmap
        } else {
            val reusable = if (cached != null && !cached.bitmap.isRecycled &&
                cached.bitmap.isMutable && cached.bitmap.width == targetW && cached.bitmap.height == targetH
            ) {
                cached.bitmap.eraseColor(Color.TRANSPARENT)
                cached.bitmap
            } else {
                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            }
            val off = Canvas(reusable)
            off.scale(bakeScale, bakeScale)
            drawOnionFrameDirect(off, frame, document, 0f, Color.argb(255, Color.red(solidTint), Color.green(solidTint), Color.blue(solidTint)))
            onionCache[frameIndex] = OnionCacheEntry(sig, reusable, bakeScale)
            reusable
        }
        layerComposePaint.alpha = (onionAlpha * 255f).roundToInt().coerceIn(0, 255)
        layerComposePaint.xfermode = null
        destRect.set(0f, 0f, document.canvasWidth.toFloat(), document.canvasHeight.toFloat())
        canvas.drawBitmap(bmp, null, destRect, layerComposePaint)
    }

    private fun drawOnionFrameDirect(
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
            val saveId = if (onionAlpha * layer.opacity < 0.99f || layer.strokes.any { it.isEraser }) {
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
