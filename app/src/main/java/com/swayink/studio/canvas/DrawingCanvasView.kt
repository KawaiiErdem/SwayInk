package com.swayink.studio.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor
import com.swayink.studio.core.collab.RemoteCursorState
import com.swayink.studio.core.engine.AdaptiveLayoutClassifier
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.InputDrawMode
import com.swayink.studio.core.engine.LayerImage
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.StrokeSmoother
import com.swayink.studio.core.engine.StylusButtonAction
import com.swayink.studio.core.engine.newStudioId
import com.swayink.studio.renderer.CanvasSceneRenderer
import com.swayink.studio.renderer.ProjectImageCache
import com.swayink.studio.renderer.SceneRenderOptions
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ActiveTool {
    BRUSH,
    ERASER,
    EYEDROPPER
}

class DrawingCanvasView(
    context: Context,
    private val imageCache: ProjectImageCache = ProjectImageCache(context)
) : View(context) {

    var document: ProjectDocument = ProjectDocument()
        set(value) {
            if (field === value) return
            val sizeChanged = field.canvasWidth != value.canvasWidth || field.canvasHeight != value.canvasHeight
            field = value
            if (sizeChanged && width > 0 && height > 0) {
                hasInitializedViewport = false
            }
            samplingCacheDirty = true
            invalidate()
        }

    var spenSettings: SPenSettings = SPenSettings()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var activeTool: ActiveTool = ActiveTool.BRUSH
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var activeBrushType: BrushType = BrushType.WIGGLE_INK
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var activeColorArgb: Int = 0xFF1A1A1D.toInt()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var activeBrushSize: Float = 14f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var activeBrushOpacity: Float = 1f
    var activeWiggleIntensity: Float = 1f
    var activeAnimSpeed: Float = 1f
    var activeStabilization: Float = 0.35f

    var isPlaying: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value) {
                    playbackAnchorMs = SystemClock.uptimeMillis() - (currentTimeSec * 1000f).toLong()
                    postInvalidateOnAnimation()
                } else {
                    onPlaybackTimeTick?.invoke(currentTimeSec)
                    invalidate()
                }
            }
        }

    var currentTimeSec: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var showGrid: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isPivotOverlayVisible: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isPivotEditMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isImageEditMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var deskBackgroundColor: Int = 0xFF171215.toInt()
        set(value) {
            if (field != value) {
                field = value
                setBackgroundColor(value)
                invalidate()
            }
        }

    // Callbacks to ViewModel / UI
    var onStrokeCommitted: ((Stroke) -> Unit)? = null
    var onColorSampled: ((Int, Boolean) -> Unit)? = null
    var onPivotDragged: ((Float, Float, Boolean) -> Unit)? = null
    var onImageDragged: ((Float, Float, Boolean) -> Unit)? = null
    var onImageTransformed: ((Float, Float, Float, Float, Boolean) -> Unit)? = null
    var onHoverButtonChanged: ((Float, Float, Boolean) -> Unit)? = null
    var onHoverButtonDoubleClick: ((Float, Float) -> Unit)? = null
    var onOpenRadialMenuAt: ((Float, Float) -> Unit)? = null
    var onHoverPositionMoved: ((Float, Float) -> Unit)? = null
    var onPenActivityChanged: ((Boolean, Boolean) -> Unit)? = null
    var onStylusPresenceChanged: ((Boolean) -> Unit)? = null
    var onTwoFingerUndo: (() -> Unit)? = null
    var onThreeFingerRedo: (() -> Unit)? = null
    var onPlaybackTimeTick: ((Float) -> Unit)? = null
    var onViewportChanged: ((Float) -> Unit)? = null
    var onCanvasInteractionStarted: (() -> Unit)? = null
    var onLiveStrokeUpdated: ((Stroke?, Float, Float, Boolean) -> Unit)? = null

    var remoteLiveStrokes: List<Pair<String, Stroke>> = emptyList()
        set(value) {
            if (field !== value) {
                field = value
                invalidate()
            }
        }

    var remoteCursors: List<RemoteCursorState> = emptyList()
        set(value) {
            if (field !== value) {
                field = value
                invalidate()
            }
        }

    var assetRevision: Int = 0
        set(value) {
            if (field != value) {
                field = value
                imageCache.evictAll()
                sceneRenderer.clearLayerCache()
                invalidate()
            }
        }

    private val sceneRenderer = CanvasSceneRenderer(imageCache)
    private val motionPredictor: MotionEventPredictor? = runCatching {
        MotionEventPredictor.newInstance(this)
    }.getOrNull()

    // Viewport state (Canvas -> Screen)
    private var zoomScale = 1f
    private var panX = 0f
    private var panY = 0f
    private var rotationDeg = 0f
    private var hasInitializedViewport = false

    private val viewportMatrix = Matrix()
    private val inverseMatrix = Matrix()
    private val scratchPointArr = FloatArray(2)
    private val scratchRectF = RectF()

    // Playback timing
    private var playbackAnchorMs = 0L

    // Active stroke state
    private var activeStroke: Stroke? = null
    private val activeStrokePoints = ArrayList<StrokePoint>(256)
    private var activeStrokeStartMs = 0L
    private var lastRawPoint: StrokePoint? = null
    private var predictedPoints: List<StrokePoint> = emptyList()
    private var strokePointerId = MotionEvent.INVALID_POINTER_ID
    private var activeStrokeIsStylus = false
    private var strokePendingCancelIfMultiTouch = false

    // Hover state
    private var isHovering = false
    private var hoverScreenX = 0f
    private var hoverScreenY = 0f
    private var hoverTilt = 0f
    private var hoverOrientation = 0f
    private var wasHoverButtonDown = false
    private var lastHoverPressMs = 0L
    private var lastReportedDrawing = false
    private var lastReportedHovering = false

    // Interactive modes during touch
    private var sessionStylusDetected = false
    private var isDraggingPivot = false
    private var isDraggingImage = false
    private var isScalingImageByCorner = false
    private var isTransformingImageMultiTouch = false
    private var lastImageDragCanvasX = 0f
    private var lastImageDragCanvasY = 0f
    private var editImgX = 0f
    private var editImgY = 0f
    private var editImgW = 0f
    private var editImgH = 0f
    private var editImgScale = 1f
    private var editImgRotDeg = 0f
    private var editImgRawRotDeg = 0f
    private var cornerStartDistCanvas = 1f
    private var cornerStartScale = 1f
    private var prevImagePinchCanvasX = 0f
    private var prevImagePinchCanvasY = 0f
    private val cornerPointsCanvas = FloatArray(8)
    private val cornerPointsScreen = FloatArray(8)
    private var isTouchPanningWithStylus = false
    private var lastStylusPanX = 0f
    private var lastStylusPanY = 0f
    private var isSamplingColor = false
    private var sampledColorPreview = Color.BLACK
    private var sampleScreenX = 0f
    private var sampleScreenY = 0f
    private var samplingBitmap: Bitmap? = null
    private var samplingCacheDirty = true
    private var isPendingButtonTapOrDrag = false
    private var buttonTapDownScreenX = 0f
    private var buttonTapDownScreenY = 0f
    private var buttonTapDownMs = 0L
    private var pendingButtonStartPoint: StrokePoint? = null
    private var isTrackingFingerLongPress = false
    private var fingerLongPressStartX = 0f
    private var fingerLongPressStartY = 0f
    private val fingerLongPressRunnable = Runnable {
        if (isTrackingFingerLongPress &&
            !isHovering &&
            !isMultiTouchGesture &&
            activeStroke == null &&
            !isImageEditMode &&
            !isPivotEditMode
        ) {
            isTrackingFingerLongPress = false
            if (spenSettings.hapticFeedbackEnabled) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
            onOpenRadialMenuAt?.invoke(fingerLongPressStartX, fingerLongPressStartY)
        }
    }

    // Multi-touch gesture tracking
    private var isMultiTouchGesture = false
    private var maxPointerCountInGesture = 0
    private var multiTouchStartMs = 0L
    private var multiTouchMovedDist = 0f
    private var prevCenterX = 0f
    private var prevCenterY = 0f
    private var prevSpan = 0f
    private var prevAngleDeg = 0f

    // Reusable drawing paints
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.argb(120, 75, 75, 86)
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(95, 0, 0, 0)
    }
    private val hoverOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        color = Color.argb(180, 17, 17, 19)
    }
    private val hoverInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = Color.argb(235, 243, 241, 236)
    }
    private val hoverDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pivotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        color = 0xFFE85A34.toInt()
    }
    private val pivotGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        color = Color.argb(165, 232, 90, 52)
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    private val pivotCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFF3F1EC.toInt()
    }
    private val loupeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val loupeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = 0xFFF3F1EC.toInt()
    }
    private val predictedPath = Path()
    private val predictedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val remoteCursorRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val remoteCursorFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val remoteCursorBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val remoteCursorTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * resources.displayMetrics.density
    }
    private val remoteBadgeRect = RectF()
    private val smoothedRemoteCursors = HashMap<String, FloatArray>()
    private var lastLiveBroadcastMs = 0L

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(0xFF111113.toInt())
    }

    fun fitCanvasToView(animateReset: Boolean = false) {
        if (width <= 0 || height <= 0) return
        val cw = document.canvasWidth.toFloat().coerceAtLeast(1f)
        val ch = document.canvasHeight.toFloat().coerceAtLeast(1f)
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val insets = AdaptiveLayoutClassifier.computeCanvasFitPaddingDp(width / density, height / density)
        val leftPx = insets.leftDp * density
        val topPx = insets.topDp * density
        val rightPx = insets.rightDp * density
        val bottomPx = insets.bottomDp * density
        val availW = (width - leftPx - rightPx).coerceAtLeast(120f)
        val availH = (height - topPx - bottomPx).coerceAtLeast(120f)

        zoomScale = minOf(availW / cw, availH / ch).coerceIn(0.15f, 10f)
        rotationDeg = 0f
        panX = leftPx + (availW - cw * zoomScale) * 0.5f
        panY = topPx + (availH - ch * zoomScale) * 0.5f
        hasInitializedViewport = true
        updateMatrices()
        onViewportChanged?.invoke(zoomScale)
        if (animateReset) invalidate() else invalidate()
    }

    fun resetRotation() {
        val cx = width * 0.5f
        val cy = height * 0.5f
        screenToCanvas(cx, cy, scratchPointArr)
        val canvasCenterX = scratchPointArr[0]
        val canvasCenterY = scratchPointArr[1]
        rotationDeg = 0f
        updateMatrices()
        canvasToScreen(canvasCenterX, canvasCenterY, scratchPointArr)
        panX += cx - scratchPointArr[0]
        panY += cy - scratchPointArr[1]
        updateMatrices()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            if (!hasInitializedViewport) {
                fitCanvasToView()
            } else if (oldw > 0 && oldh > 0 && (((oldw < oldh) != (w < h)) || abs(w - oldw) > oldw * 0.25f)) {
                fitCanvasToView()
            }
        }
    }

    private fun updateMatrices() {
        val cw = document.canvasWidth * 0.5f
        val ch = document.canvasHeight * 0.5f
        viewportMatrix.reset()
        viewportMatrix.postTranslate(-cw, -ch)
        viewportMatrix.postScale(zoomScale, zoomScale)
        viewportMatrix.postRotate(rotationDeg)
        viewportMatrix.postTranslate(panX + cw * zoomScale, panY + ch * zoomScale)
        viewportMatrix.invert(inverseMatrix)
    }

    private fun screenToCanvas(sx: Float, sy: Float, out: FloatArray) {
        out[0] = sx
        out[1] = sy
        inverseMatrix.mapPoints(out)
    }

    private fun canvasToScreen(cx: Float, cy: Float, out: FloatArray) {
        out[0] = cx
        out[1] = cy
        viewportMatrix.mapPoints(out)
    }

    private fun isStylusEvent(event: MotionEvent, pointerIndex: Int = 0): Boolean {
        val tool = event.getToolType(pointerIndex)
        if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
            return true
        }
        return (event.source and InputDevice.SOURCE_STYLUS) == InputDevice.SOURCE_STYLUS &&
            tool != MotionEvent.TOOL_TYPE_FINGER
    }

    private fun isStylusSideButtonPressed(event: MotionEvent): Boolean {
        val mask = MotionEvent.BUTTON_STYLUS_PRIMARY or
            MotionEvent.BUTTON_STYLUS_SECONDARY or
            MotionEvent.BUTTON_SECONDARY
        return (event.buttonState and mask) != 0
    }

    private fun markStylusDetected() {
        if (!sessionStylusDetected) {
            sessionStylusDetected = true
            onStylusPresenceChanged?.invoke(true)
        }
    }

    private fun notifyPenActivity() {
        val drawingNow = activeStroke != null || isDraggingPivot || isDraggingImage ||
            isScalingImageByCorner || isTransformingImageMultiTouch || isSamplingColor
        val hoveringNow = isHovering
        if (drawingNow != lastReportedDrawing || hoveringNow != lastReportedHovering) {
            lastReportedDrawing = drawingNow
            lastReportedHovering = hoveringNow
            onPenActivityChanged?.invoke(drawingNow, hoveringNow)
        }
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (!isStylusEvent(event)) {
            return super.onHoverEvent(event)
        }
        markStylusDetected()
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                cancelFingerLongPress()
                isHovering = true
                hoverScreenX = event.x
                hoverScreenY = event.y
                hoverTilt = if (spenSettings.tiltEnabled) {
                    event.getAxisValue(MotionEvent.AXIS_TILT) * spenSettings.tiltSensitivity
                } else 0f
                hoverOrientation = event.getAxisValue(MotionEvent.AXIS_ORIENTATION)

                notifyPenActivity()
                onHoverPositionMoved?.invoke(event.x, event.y)
                val buttonDown = isStylusSideButtonPressed(event)
                handleHoverButtonTransition(buttonDown, event.x, event.y)
                invalidate()
                return true
            }

            MotionEvent.ACTION_HOVER_EXIT -> {
                isHovering = false
                notifyPenActivity()
                if (wasHoverButtonDown) {
                    handleHoverButtonTransition(false, event.x, event.y)
                }
                invalidate()
                return true
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (isStylusEvent(event)) {
            when (event.actionMasked) {
                MotionEvent.ACTION_BUTTON_PRESS -> {
                    hoverScreenX = event.x
                    hoverScreenY = event.y
                    handleHoverButtonTransition(true, event.x, event.y)
                    return true
                }

                MotionEvent.ACTION_BUTTON_RELEASE -> {
                    hoverScreenX = event.x
                    hoverScreenY = event.y
                    handleHoverButtonTransition(false, event.x, event.y)
                    return true
                }
            }
        }
        return super.onGenericMotionEvent(event)
    }

    private fun handleHoverButtonTransition(buttonDown: Boolean, sx: Float, sy: Float) {
        if (buttonDown == wasHoverButtonDown) return
        wasHoverButtonDown = buttonDown
        if (buttonDown) {
            val now = SystemClock.uptimeMillis()
            if (spenSettings.hoverDoubleClickAction != com.swayink.studio.core.engine.StylusButtonAction.NONE &&
                now - lastHoverPressMs <= 280L
            ) {
                lastHoverPressMs = 0L
                onHoverButtonDoubleClick?.invoke(sx, sy)
                return
            }
            lastHoverPressMs = now
            onHoverButtonChanged?.invoke(sx, sy, true)
        } else {
            onHoverButtonChanged?.invoke(sx, sy, false)
        }
    }

    private fun beginImageEditTracking(img: LayerImage) {
        editImgX = img.x
        editImgY = img.y
        editImgW = img.width
        editImgH = img.height
        editImgScale = img.scale
        editImgRotDeg = img.rotationDeg
        editImgRawRotDeg = img.rotationDeg
    }

    private fun computeImageCornersCanvas(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        scale: Float,
        rotDeg: Float,
        out8: FloatArray
    ) {
        val cx = x + w * 0.5f
        val cy = y + h * 0.5f
        val hw = w * scale * 0.5f
        val hh = h * scale * 0.5f
        val rad = Math.toRadians(rotDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val sx = floatArrayOf(-1f, 1f, 1f, -1f)
        val sy = floatArrayOf(-1f, -1f, 1f, 1f)
        for (i in 0 until 4) {
            val lx = sx[i] * hw
            val ly = sy[i] * hh
            out8[i * 2] = cx + lx * cosR - ly * sinR
            out8[i * 2 + 1] = cy + lx * sinR + ly * cosR
        }
    }

    private fun hitTestImageCorner(screenX: Float, screenY: Float, img: LayerImage): Boolean {
        computeImageCornersCanvas(
            x = img.x,
            y = img.y,
            w = img.width,
            h = img.height,
            scale = img.scale,
            rotDeg = img.rotationDeg,
            out8 = cornerPointsCanvas
        )
        viewportMatrix.mapPoints(cornerPointsScreen, cornerPointsCanvas)
        val hitRadiusPx = 32f * resources.displayMetrics.density
        for (i in 0 until 4) {
            val dx = screenX - cornerPointsScreen[i * 2]
            val dy = screenY - cornerPointsScreen[i * 2 + 1]
            if (hypot(dx.toDouble(), dy.toDouble()).toFloat() <= hitRadiusPx) {
                return true
            }
        }
        return false
    }

    private fun cancelFingerLongPress() {
        isTrackingFingerLongPress = false
        removeCallbacks(fingerLongPressRunnable)
    }

    private fun isLikelyPalm(event: MotionEvent): Boolean {
        if (event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return true
        val density = resources.displayMetrics.density
        return event.touchMajor > 48f * density ||
            event.touchMinor > 48f * density ||
            event.size > 0.35f
    }

    private fun findStylusPointerIndex(event: MotionEvent): Int {
        for (i in 0 until event.pointerCount) {
            if (isStylusEvent(event, i)) return i
        }
        return -1
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val pointerCount = event.pointerCount
        val stylusIdx = findStylusPointerIndex(event)

        if (stylusIdx >= 0) {
            markStylusDetected()
            cancelFingerLongPress()
            motionPredictor?.record(event)
        }

        // Stylus strokes stay 100% immune to secondary palm/finger contacts
        if (activeStroke != null && activeStrokeIsStylus) {
            val idx = event.findPointerIndex(strokePointerId)
            if (idx >= 0) {
                when {
                    action == MotionEvent.ACTION_CANCEL -> {
                        cancelLiveStroke()
                        strokePointerId = MotionEvent.INVALID_POINTER_ID
                        return true
                    }
                    action == MotionEvent.ACTION_UP ||
                        (action == MotionEvent.ACTION_POINTER_UP && event.actionIndex == idx) -> {
                        appendStrokeSamples(event, idx)
                        commitLiveStroke()
                        strokePointerId = MotionEvent.INVALID_POINTER_ID
                        return true
                    }
                    else -> {
                        appendStrokeSamples(event, idx)
                        invalidate()
                        return true
                    }
                }
            } else {
                commitLiveStroke()
                strokePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }

        // Multi-touch gestures run ONLY when no stylus pointer is involved
        if (pointerCount >= 2 && stylusIdx < 0) {
            cancelFingerLongPress()
            if (isPendingButtonTapOrDrag) {
                isPendingButtonTapOrDrag = false
                pendingButtonStartPoint = null
            }
            if (activeStroke != null) {
                if (strokePendingCancelIfMultiTouch) {
                    cancelLiveStroke()
                } else {
                    commitLiveStroke()
                }
                strokePointerId = MotionEvent.INVALID_POINTER_ID
            }
            val transitioningFromSingleFingerImage = isDraggingImage || isScalingImageByCorner
            if (transitioningFromSingleFingerImage) {
                isDraggingImage = false
                isScalingImageByCorner = false
            }
            handleMultiTouch(event, continueExistingImageTracking = transitioningFromSingleFingerImage)
            return true
        }

        if (stylusIdx >= 0) {
            if (isMultiTouchGesture) {
                if (isTransformingImageMultiTouch) {
                    isTransformingImageMultiTouch = false
                    onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, true)
                    notifyPenActivity()
                }
                isMultiTouchGesture = false
                maxPointerCountInGesture = 0
            }
        } else if (isMultiTouchGesture) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                finishMultiTouchGesture(event)
            }
            return true
        }

        val ptrIdx = if (stylusIdx >= 0) stylusIdx else 0
        val effAction = if (pointerCount > 1 && stylusIdx >= 0) {
            when (action) {
                MotionEvent.ACTION_POINTER_DOWN -> if (event.actionIndex == ptrIdx) MotionEvent.ACTION_DOWN else return true
                MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == ptrIdx) MotionEvent.ACTION_UP else return true
                MotionEvent.ACTION_CANCEL -> MotionEvent.ACTION_CANCEL
                else -> MotionEvent.ACTION_MOVE
            }
        } else {
            action
        }
        val px = event.getX(ptrIdx)
        val py = event.getY(ptrIdx)
        val isStylus = isStylusEvent(event, ptrIdx)

        val rejectFingerDraw = when (spenSettings.inputDrawMode) {
            InputDrawMode.STYLUS_ONLY -> true
            InputDrawMode.FINGER_AND_STYLUS -> false
            InputDrawMode.AUTO_SMART -> sessionStylusDetected
        }
        val isEditingOverlay = isPivotEditMode || (isImageEditMode && document.activeLayer()?.image != null)
        if (!isStylus && rejectFingerDraw && !isEditingOverlay) {
            when (effAction) {
                MotionEvent.ACTION_DOWN -> {
                    if (spenSettings.fingerLongPressRadialMenu &&
                        !isHovering &&
                        activeStroke == null &&
                        !isMultiTouchGesture &&
                        !isLikelyPalm(event)
                    ) {
                        onCanvasInteractionStarted?.invoke()
                        isTrackingFingerLongPress = true
                        fingerLongPressStartX = px
                        fingerLongPressStartY = py
                        removeCallbacks(fingerLongPressRunnable)
                        postDelayed(fingerLongPressRunnable, 360L)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isTrackingFingerLongPress) {
                        val drift = hypot(
                            (px - fingerLongPressStartX).toDouble(),
                            (py - fingerLongPressStartY).toDouble()
                        ).toFloat()
                        if (isLikelyPalm(event) || drift > 12f * resources.displayMetrics.density) {
                            cancelFingerLongPress()
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cancelFingerLongPress()
                }
            }
            return true
        }

        when (effAction) {
            MotionEvent.ACTION_DOWN -> {
                onCanvasInteractionStarted?.invoke()
                cancelFingerLongPress()
                isHovering = false
                strokePointerId = event.getPointerId(ptrIdx)

                if (isPivotEditMode) {
                    isDraggingPivot = true
                    screenToCanvas(px, py, scratchPointArr)
                    onPivotDragged?.invoke(scratchPointArr[0], scratchPointArr[1], false)
                    notifyPenActivity()
                    invalidate()
                    return true
                }

                val activeImg = if (isImageEditMode) document.activeLayer()?.image else null
                if (isImageEditMode && activeImg != null) {
                    beginImageEditTracking(activeImg)
                    screenToCanvas(px, py, scratchPointArr)
                    if (hitTestImageCorner(px, py, activeImg)) {
                        isScalingImageByCorner = true
                        val imgCx = activeImg.x + activeImg.width * 0.5f
                        val imgCy = activeImg.y + activeImg.height * 0.5f
                        cornerStartDistCanvas = hypot(
                            (scratchPointArr[0] - imgCx).toDouble(),
                            (scratchPointArr[1] - imgCy).toDouble()
                        ).toFloat().coerceAtLeast(12f)
                        cornerStartScale = activeImg.scale
                    } else {
                        isDraggingImage = true
                        lastImageDragCanvasX = scratchPointArr[0]
                        lastImageDragCanvasY = scratchPointArr[1]
                    }
                    notifyPenActivity()
                    invalidate()
                    return true
                }

                val buttonHeld = isStylus && isStylusSideButtonPressed(event)
                if (buttonHeld) {
                    when (spenSettings.touchHoldButtonAction) {
                        StylusButtonAction.RADIAL_MENU -> {
                            onOpenRadialMenuAt?.invoke(px, py)
                            return true
                        }
                        StylusButtonAction.EYEDROPPER -> {
                            isSamplingColor = true
                            sampleScreenX = px
                            sampleScreenY = py
                            updateColorSample(px, py, isFinal = false)
                            invalidate()
                            return true
                        }
                        StylusButtonAction.TEMP_ERASER,
                        StylusButtonAction.TOGGLE_BRUSH_ERASER,
                        StylusButtonAction.PAN_CANVAS,
                        StylusButtonAction.NONE -> {
                            if (spenSettings.smartButtonTapRadialMenu) {
                                isPendingButtonTapOrDrag = true
                                buttonTapDownScreenX = px
                                buttonTapDownScreenY = py
                                buttonTapDownMs = SystemClock.uptimeMillis()
                                pendingButtonStartPoint = extractStrokePoint(event, -1, ptrIdx)
                                return true
                            }
                        }
                        else -> Unit
                    }
                }

                if (buttonHeld && spenSettings.touchHoldButtonAction == StylusButtonAction.PAN_CANVAS) {
                    isTouchPanningWithStylus = true
                    lastStylusPanX = px
                    lastStylusPanY = py
                    return true
                }

                val isEyedropperNow = activeTool == ActiveTool.EYEDROPPER ||
                    (buttonHeld && spenSettings.touchHoldButtonAction == StylusButtonAction.EYEDROPPER)

                if (isEyedropperNow) {
                    isSamplingColor = true
                    sampleScreenX = px
                    sampleScreenY = py
                    updateColorSample(px, py, isFinal = false)
                    invalidate()
                    return true
                }

                startStroke(event, buttonHeld, pointerIndex = ptrIdx)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isPendingButtonTapOrDrag) {
                    val moveDist = hypot(
                        (px - buttonTapDownScreenX).toDouble(),
                        (py - buttonTapDownScreenY).toDouble()
                    ).toFloat()
                    if (moveDist >= 10f * resources.displayMetrics.density) {
                        isPendingButtonTapOrDrag = false
                        val startPt = pendingButtonStartPoint
                        pendingButtonStartPoint = null
                        when (spenSettings.touchHoldButtonAction) {
                            StylusButtonAction.PAN_CANVAS -> {
                                isTouchPanningWithStylus = true
                                lastStylusPanX = px
                                lastStylusPanY = py
                            }
                            StylusButtonAction.TEMP_ERASER,
                            StylusButtonAction.TOGGLE_BRUSH_ERASER -> {
                                startStroke(event, buttonHeld = true, initialPointOverride = startPt, pointerIndex = ptrIdx)
                                appendStrokeSamples(event, ptrIdx)
                            }
                            else -> {
                                startStroke(event, buttonHeld = false, initialPointOverride = startPt, pointerIndex = ptrIdx)
                                appendStrokeSamples(event, ptrIdx)
                            }
                        }
                        invalidate()
                    }
                    return true
                }

                if (isDraggingPivot) {
                    screenToCanvas(px, py, scratchPointArr)
                    onPivotDragged?.invoke(scratchPointArr[0], scratchPointArr[1], false)
                    invalidate()
                    return true
                }

                if (isScalingImageByCorner) {
                    screenToCanvas(px, py, scratchPointArr)
                    val imgCx = editImgX + editImgW * 0.5f
                    val imgCy = editImgY + editImgH * 0.5f
                    val currDist = hypot(
                        (scratchPointArr[0] - imgCx).toDouble(),
                        (scratchPointArr[1] - imgCy).toDouble()
                    ).toFloat().coerceAtLeast(4f)
                    editImgScale = (cornerStartScale * (currDist / cornerStartDistCanvas)).coerceIn(0.1f, 4.0f)
                    onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, false)
                    invalidate()
                    return true
                }

                if (isDraggingImage) {
                    screenToCanvas(px, py, scratchPointArr)
                    val dx = scratchPointArr[0] - lastImageDragCanvasX
                    val dy = scratchPointArr[1] - lastImageDragCanvasY
                    lastImageDragCanvasX = scratchPointArr[0]
                    lastImageDragCanvasY = scratchPointArr[1]
                    editImgX += dx
                    editImgY += dy
                    onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, false)
                    invalidate()
                    return true
                }

                if (isTouchPanningWithStylus) {
                    panX += px - lastStylusPanX
                    panY += py - lastStylusPanY
                    lastStylusPanX = px
                    lastStylusPanY = py
                    updateMatrices()
                    invalidate()
                    return true
                }

                if (isSamplingColor) {
                    sampleScreenX = px
                    sampleScreenY = py
                    updateColorSample(px, py, isFinal = false)
                    invalidate()
                    return true
                }

                val activeIdx = event.findPointerIndex(strokePointerId)
                if (activeStroke != null && activeIdx >= 0) {
                    appendStrokeSamples(event, activeIdx)
                    if (SystemClock.uptimeMillis() - activeStrokeStartMs > 70L || activeStrokePoints.size > 5) {
                        strokePendingCancelIfMultiTouch = false
                    }
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isPendingButtonTapOrDrag) {
                    isPendingButtonTapOrDrag = false
                    pendingButtonStartPoint = null
                    if (effAction == MotionEvent.ACTION_UP &&
                        SystemClock.uptimeMillis() - buttonTapDownMs <= 450L
                    ) {
                        if (spenSettings.hapticFeedbackEnabled) {
                            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        }
                        onOpenRadialMenuAt?.invoke(buttonTapDownScreenX, buttonTapDownScreenY)
                    }
                    strokePointerId = MotionEvent.INVALID_POINTER_ID
                    return true
                }

                if (isDraggingPivot) {
                    isDraggingPivot = false
                    screenToCanvas(px, py, scratchPointArr)
                    onPivotDragged?.invoke(scratchPointArr[0], scratchPointArr[1], true)
                    notifyPenActivity()
                    invalidate()
                    return true
                }

                if (isScalingImageByCorner) {
                    isScalingImageByCorner = false
                    onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, true)
                    notifyPenActivity()
                    invalidate()
                    return true
                }

                if (isDraggingImage) {
                    isDraggingImage = false
                    onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, true)
                    notifyPenActivity()
                    invalidate()
                    return true
                }

                if (isTouchPanningWithStylus) {
                    isTouchPanningWithStylus = false
                    return true
                }

                if (isSamplingColor) {
                    isSamplingColor = false
                    updateColorSample(px, py, isFinal = effAction == MotionEvent.ACTION_UP)
                    invalidate()
                    return true
                }

                if (activeStroke != null) {
                    val activeIdx = event.findPointerIndex(strokePointerId).let { if (it >= 0) it else ptrIdx }
                    if (effAction == MotionEvent.ACTION_UP) {
                        appendStrokeSamples(event, activeIdx)
                        commitLiveStroke()
                    } else {
                        cancelLiveStroke()
                    }
                }
                strokePointerId = MotionEvent.INVALID_POINTER_ID
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startStroke(
        event: MotionEvent,
        buttonHeld: Boolean,
        initialPointOverride: StrokePoint? = null,
        pointerIndex: Int = 0
    ) {
        val activeLayer = document.activeLayer()
        if (activeLayer != null && activeLayer.locked) return

        strokePointerId = event.getPointerId(pointerIndex)
        activeStrokeIsStylus = isStylusEvent(event, pointerIndex)

        val isTailEraser = event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_ERASER
        val tempEraser = buttonHeld && (
            spenSettings.touchHoldButtonAction == StylusButtonAction.TEMP_ERASER ||
                spenSettings.touchHoldButtonAction == StylusButtonAction.TOGGLE_BRUSH_ERASER
            )
        val brushType = when {
            isTailEraser || tempEraser -> BrushType.HARD_ERASER
            activeTool == ActiveTool.ERASER && !BrushCatalog.spec(activeBrushType).isEraser -> BrushType.HARD_ERASER
            else -> activeBrushType
        }
        val spec = BrushCatalog.spec(brushType)

        activeStrokePoints.clear()
        lastRawPoint = null
        predictedPoints = emptyList()
        activeStrokeStartMs = SystemClock.uptimeMillis()
        strokePendingCancelIfMultiTouch = true

        val pt = initialPointOverride?.copy(dtMs = 0) ?: extractStrokePoint(event, -1, pointerIndex)
        activeStrokePoints.add(pt)
        lastRawPoint = pt

        activeStroke = Stroke(
            id = newStudioId(),
            seed = (SystemClock.uptimeMillis() xor pt.x.toBits().toLong()).toInt(),
            brushType = brushType,
            colorArgb = activeColorArgb,
            baseSize = activeBrushSize,
            opacity = activeBrushOpacity,
            isEraser = spec.isEraser,
            pressureToSize = spenSettings.pressureToSize,
            pressureToOpacity = spenSettings.pressureToOpacity,
            wiggleIntensity = activeWiggleIntensity,
            animSpeed = activeAnimSpeed,
            points = activeStrokePoints,
            createdOrder = document.maxStrokeOrder() + 1L
        )
        emitLiveStrokeUpdate(force = true, x = pt.x, y = pt.y)
        notifyPenActivity()
        invalidate()
    }

    private fun appendStrokeSamples(event: MotionEvent, pointerIndex: Int = 0) {
        val history = event.historySize
        for (h in 0 until history) {
            val pt = extractStrokePoint(event, h, pointerIndex)
            addSmoothedPoint(pt)
        }
        val current = extractStrokePoint(event, -1, pointerIndex)
        addSmoothedPoint(current)

        if (spenSettings.motionPredictionEnabled && motionPredictor != null && activeStrokeIsStylus) {
            val pred = motionPredictor.predict()
            if (pred != null) {
                val predIdx = pred.findPointerIndex(strokePointerId).let { if (it >= 0) it else 0 }
                if (pred.pointerCount > 0 && predIdx < pred.pointerCount) {
                    val lastCommitted = activeStrokePoints.lastOrNull()
                    val maxJumpCanvas = 180f / zoomScale.coerceAtLeast(0.5f)
                    val list = ArrayList<StrokePoint>(pred.historySize + 1)
                    for (h in 0 until pred.historySize) {
                        val pt = extractStrokePoint(pred, h, predIdx)
                        if (lastCommitted == null ||
                            hypot((pt.x - lastCommitted.x).toDouble(), (pt.y - lastCommitted.y).toDouble()) <= maxJumpCanvas
                        ) {
                            list.add(pt)
                        }
                    }
                    val tip = extractStrokePoint(pred, -1, predIdx)
                    if (lastCommitted == null ||
                        hypot((tip.x - lastCommitted.x).toDouble(), (tip.y - lastCommitted.y).toDouble()) <= maxJumpCanvas
                    ) {
                        list.add(tip)
                    }
                    predictedPoints = list
                } else {
                    predictedPoints = emptyList()
                }
                pred.recycle()
            } else {
                predictedPoints = emptyList()
            }
        } else {
            predictedPoints = emptyList()
        }

        activeStroke = activeStroke?.copy(points = activeStrokePoints)
        emitLiveStrokeUpdate(force = false, x = current.x, y = current.y)
    }

    private fun emitLiveStrokeUpdate(force: Boolean, x: Float, y: Float) {
        val cb = onLiveStrokeUpdated ?: return
        val stroke = activeStroke ?: return
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastLiveBroadcastMs < 16L) return
        lastLiveBroadcastMs = now
        cb.invoke(stroke.copy(points = activeStrokePoints.toList()), x, y, true)
    }

    private fun addSmoothedPoint(raw: StrokePoint) {
        val smoothed = StrokeSmoother.stabilizePoint(lastRawPoint, raw, activeStabilization)
        val minAppendDist = minOf(activeBrushSize * 0.25f, 1.5f / zoomScale.coerceAtLeast(0.5f))
            .coerceIn(0.28f, 1.5f)
        if (StrokeSmoother.shouldAppendPoint(activeStrokePoints.lastOrNull(), smoothed, minAppendDist)) {
            activeStrokePoints.add(smoothed)
            lastRawPoint = smoothed
        }
    }

    private fun extractStrokePoint(event: MotionEvent, historyIndex: Int, pointerIndex: Int = 0): StrokePoint {
        val sx = if (historyIndex >= 0) event.getHistoricalX(pointerIndex, historyIndex) else event.getX(pointerIndex)
        val sy = if (historyIndex >= 0) event.getHistoricalY(pointerIndex, historyIndex) else event.getY(pointerIndex)
        val rawPressure = if (historyIndex >= 0) {
            event.getHistoricalPressure(pointerIndex, historyIndex)
        } else {
            event.getPressure(pointerIndex)
        }
        val rawTilt = if (historyIndex >= 0) {
            event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, historyIndex)
        } else {
            event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex)
        }
        val rawOrient = if (historyIndex >= 0) {
            event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex, historyIndex)
        } else {
            event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex)
        }
        val eventTime = if (historyIndex >= 0) event.getHistoricalEventTime(historyIndex) else event.eventTime

        screenToCanvas(sx, sy, scratchPointArr)
        val isStylus = isStylusEvent(event, pointerIndex)
        val shapedPressure = when {
            !isStylus -> 0.72f
            spenSettings.pressureToSize || spenSettings.pressureToOpacity -> {
                rawPressure.coerceIn(0.03f, 1f).pow(spenSettings.pressureGamma.coerceIn(0.35f, 2.5f))
            }
            else -> 0.72f
        }
        val shapedTilt = if (spenSettings.tiltEnabled) {
            (rawTilt * spenSettings.tiltSensitivity).coerceIn(0f, 1.4f)
        } else {
            0f
        }
        return StrokePoint(
            x = scratchPointArr[0],
            y = scratchPointArr[1],
            pressure = shapedPressure,
            tilt = shapedTilt,
            orientation = rawOrient,
            dtMs = (eventTime - activeStrokeStartMs).toInt().coerceAtLeast(0)
        )
    }

    private fun commitLiveStroke() {
        val stroke = activeStroke
        val lastPt = activeStrokePoints.lastOrNull()
        activeStroke = null
        activeStrokeIsStylus = false
        predictedPoints = emptyList()
        if (lastPt != null) {
            onLiveStrokeUpdated?.invoke(null, lastPt.x, lastPt.y, false)
        }
        if (stroke != null && activeStrokePoints.isNotEmpty()) {
            val commitSpacing = minOf(stroke.baseSize * 0.42f, 2.8f / zoomScale.coerceAtLeast(0.5f))
                .coerceIn(0.5f, 2.8f)
            val finalPoints = StrokeSmoother.simplifyStroke(activeStrokePoints, minSpacingPx = commitSpacing)
            val committed = stroke.copy(points = finalPoints)
            activeStrokePoints.clear()
            samplingCacheDirty = true
            onStrokeCommitted?.invoke(committed)
        } else {
            activeStrokePoints.clear()
        }
        notifyPenActivity()
        invalidate()
    }

    private fun cancelLiveStroke() {
        val lastPt = activeStrokePoints.lastOrNull()
        activeStroke = null
        activeStrokeIsStylus = false
        activeStrokePoints.clear()
        predictedPoints = emptyList()
        if (lastPt != null) {
            onLiveStrokeUpdated?.invoke(null, lastPt.x, lastPt.y, false)
        }
        notifyPenActivity()
        invalidate()
    }

    private fun handleMultiTouch(event: MotionEvent, continueExistingImageTracking: Boolean = false) {
        val pointerCount = event.pointerCount
        var sumX = 0f
        var sumY = 0f
        for (i in 0 until pointerCount) {
            sumX += event.getX(i)
            sumY += event.getY(i)
        }
        val cx = sumX / pointerCount
        val cy = sumY / pointerCount

        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        val span = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

        if (!isMultiTouchGesture) {
            isMultiTouchGesture = true
            maxPointerCountInGesture = pointerCount
            multiTouchStartMs = SystemClock.uptimeMillis()
            multiTouchMovedDist = 0f
            prevCenterX = cx
            prevCenterY = cy
            prevSpan = span
            prevAngleDeg = angleDeg

            val activeImg = if (isImageEditMode) document.activeLayer()?.image else null
            if (isImageEditMode && activeImg != null) {
                if (!continueExistingImageTracking && !isTransformingImageMultiTouch) {
                    beginImageEditTracking(activeImg)
                }
                isTransformingImageMultiTouch = true
                screenToCanvas(cx, cy, scratchPointArr)
                prevImagePinchCanvasX = scratchPointArr[0]
                prevImagePinchCanvasY = scratchPointArr[1]
                notifyPenActivity()
            } else {
                isTransformingImageMultiTouch = false
            }
            return
        }

        if (pointerCount > maxPointerCountInGesture) {
            maxPointerCountInGesture = pointerCount
        }

        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            val deltaCx = cx - prevCenterX
            val deltaCy = cy - prevCenterY
            multiTouchMovedDist += hypot(deltaCx.toDouble(), deltaCy.toDouble()).toFloat() + abs(span - prevSpan)

            if (isTransformingImageMultiTouch) {
                screenToCanvas(cx, cy, scratchPointArr)
                val currPinchCanvasX = scratchPointArr[0]
                val currPinchCanvasY = scratchPointArr[1]
                val dxCanvas = currPinchCanvasX - prevImagePinchCanvasX
                val dyCanvas = currPinchCanvasY - prevImagePinchCanvasY

                val scaleFactor = (span / prevSpan).coerceIn(0.75f, 1.35f)
                val newScale = (editImgScale * scaleFactor).coerceIn(0.1f, 4.0f)
                val actualScaleRatio = newScale / editImgScale.coerceAtLeast(0.01f)

                var deltaAngle = angleDeg - prevAngleDeg
                while (deltaAngle > 180f) deltaAngle -= 360f
                while (deltaAngle < -180f) deltaAngle += 360f

                editImgRawRotDeg += deltaAngle
                val snappedRot = snapAngleNearRightAngles(editImgRawRotDeg)
                val appliedDeltaRot = snappedRot - editImgRotDeg

                val imgCx = editImgX + editImgW * 0.5f
                val imgCy = editImgY + editImgH * 0.5f
                val vx = imgCx - prevImagePinchCanvasX
                val vy = imgCy - prevImagePinchCanvasY

                val rad = Math.toRadians(appliedDeltaRot.toDouble())
                val cosR = cos(rad).toFloat()
                val sinR = sin(rad).toFloat()
                val svx = vx * actualScaleRatio
                val svy = vy * actualScaleRatio
                val rvx = svx * cosR - svy * sinR
                val rvy = svx * sinR + svy * cosR

                val newCx = prevImagePinchCanvasX + rvx + dxCanvas
                val newCy = prevImagePinchCanvasY + rvy + dyCanvas

                editImgX = newCx - editImgW * 0.5f
                editImgY = newCy - editImgH * 0.5f
                editImgScale = newScale
                editImgRotDeg = snappedRot

                prevImagePinchCanvasX = currPinchCanvasX
                prevImagePinchCanvasY = currPinchCanvasY
                prevCenterX = cx
                prevCenterY = cy
                prevSpan = span
                prevAngleDeg = angleDeg

                onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, false)
                invalidate()
                return
            }

            // Anchor canvas point under current center before applying scale/rotate
            screenToCanvas(prevCenterX, prevCenterY, scratchPointArr)
            val anchorCanvasX = scratchPointArr[0]
            val anchorCanvasY = scratchPointArr[1]

            val scaleFactor = (span / prevSpan).coerceIn(0.75f, 1.35f)
            zoomScale = (zoomScale * scaleFactor).coerceIn(0.15f, 14f)

            var deltaAngle = angleDeg - prevAngleDeg
            while (deltaAngle > 180f) deltaAngle -= 360f
            while (deltaAngle < -180f) deltaAngle += 360f
            rotationDeg = snapAngleNearRightAngles(rotationDeg + deltaAngle)

            updateMatrices()
            canvasToScreen(anchorCanvasX, anchorCanvasY, scratchPointArr)
            panX += cx - scratchPointArr[0]
            panY += cy - scratchPointArr[1]
            updateMatrices()

            prevCenterX = cx
            prevCenterY = cy
            prevSpan = span
            prevAngleDeg = angleDeg
            onViewportChanged?.invoke(zoomScale)
            invalidate()
        } else if (event.actionMasked == MotionEvent.ACTION_POINTER_UP ||
            event.actionMasked == MotionEvent.ACTION_POINTER_DOWN
        ) {
            prevCenterX = cx
            prevCenterY = cy
            prevSpan = span
            prevAngleDeg = angleDeg
            if (isTransformingImageMultiTouch) {
                screenToCanvas(cx, cy, scratchPointArr)
                prevImagePinchCanvasX = scratchPointArr[0]
                prevImagePinchCanvasY = scratchPointArr[1]
            }
        }
    }

    private fun finishMultiTouchGesture(event: MotionEvent) {
        if (isTransformingImageMultiTouch) {
            isTransformingImageMultiTouch = false
            onImageTransformed?.invoke(editImgX, editImgY, editImgScale, editImgRotDeg, true)
            notifyPenActivity()
            invalidate()
        }
        val duration = SystemClock.uptimeMillis() - multiTouchStartMs
        if (duration < 280L && multiTouchMovedDist < 24f * resources.displayMetrics.density) {
            if (maxPointerCountInGesture == 2 && spenSettings.twoFingerTapUndo) {
                onTwoFingerUndo?.invoke()
            } else if (maxPointerCountInGesture >= 3 && spenSettings.threeFingerTapRedo) {
                onThreeFingerRedo?.invoke()
            }
        }
        isMultiTouchGesture = false
        maxPointerCountInGesture = 0
    }

    private fun snapAngleNearRightAngles(rawAngle: Float): Float {
        var norm = ((rawAngle % 360f) + 360f) % 360f
        if (norm > 180f) norm -= 360f
        val snapTargets = floatArrayOf(-180f, -90f, 0f, 90f, 180f)
        for (target in snapTargets) {
            if (abs(norm - target) <= 2.6f) return target
        }
        return norm
    }

    private fun updateColorSample(sx: Float, sy: Float, isFinal: Boolean) {
        if (samplingCacheDirty || samplingBitmap == null ||
            samplingBitmap?.width != document.canvasWidth ||
            samplingBitmap?.height != document.canvasHeight
        ) {
            samplingBitmap?.recycle()
            samplingBitmap = sceneRenderer.renderFrameToBitmap(
                document = document,
                frameIndex = document.activeFrameIndex,
                timeSec = currentTimeSec,
                showCheckerboard = false
            )
            samplingCacheDirty = false
        }
        val bmp = samplingBitmap ?: return
        screenToCanvas(sx, sy, scratchPointArr)
        val cx = scratchPointArr[0].roundToInt().coerceIn(0, bmp.width - 1)
        val cy = scratchPointArr[1].roundToInt().coerceIn(0, bmp.height - 1)
        val sampled = bmp.getPixel(cx, cy)
        val opaqueColor = if (Color.alpha(sampled) < 12) {
            if (document.transparentBackground) 0xFF1A1A1D.toInt() else document.backgroundColor
        } else {
            Color.rgb(Color.red(sampled), Color.green(sampled), Color.blue(sampled))
        }
        sampledColorPreview = opaqueColor
        onColorSampled?.invoke(opaqueColor, isFinal)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (isPlaying) {
            val duration = document.loopDurationSec.coerceAtLeast(0.25f)
            val elapsedSec = (SystemClock.uptimeMillis() - playbackAnchorMs) / 1000f
            val wrapped = ((elapsedSec % duration) + duration) % duration
            currentTimeSec = wrapped
        }

        updateMatrices()

        canvas.save()
        canvas.concat(viewportMatrix)

        // Subtle desk drop shadow behind paper
        scratchRectF.set(6f / zoomScale, 10f / zoomScale, document.canvasWidth + 6f / zoomScale, document.canvasHeight + 10f / zoomScale)
        canvas.drawRect(scratchRectF, shadowPaint)

        // Clip to canvas bounds and render full scene
        canvas.save()
        canvas.clipRect(0f, 0f, document.canvasWidth.toFloat(), document.canvasHeight.toFloat())
        val activeLayerId = document.activeLayer()?.id
        val liveFrameIndex = if (isPlaying && document.frames.size > 1) {
            val duration = document.loopDurationSec.coerceAtLeast(0.25f)
            ((currentTimeSec / duration) * document.frames.size).toInt() % document.frames.size
        } else {
            null
        }
        sceneRenderer.renderScene(
            canvas = canvas,
            document = document,
            timeSec = currentTimeSec,
            options = SceneRenderOptions(
                showDraftingCheckerboard = true,
                showDraftingGrid = showGrid,
                showOnionSkin = !isPlaying,
                frameIndexOverride = liveFrameIndex,
                liveStroke = activeStroke,
                liveStrokeLayerId = activeLayerId,
                remoteLiveStrokes = remoteLiveStrokes
            )
        )

        // Draw predicted low-latency stylus trail in live stroke color
        if (predictedPoints.isNotEmpty() && activeStroke != null && !activeStroke!!.isEraser && activeStrokePoints.isNotEmpty()) {
            val lastCommitted = activeStrokePoints.last()
            predictedPath.reset()
            predictedPath.moveTo(lastCommitted.x, lastCommitted.y)
            for (pt in predictedPoints) {
                predictedPath.lineTo(pt.x, pt.y)
            }
            predictedPaint.color = activeStroke!!.colorArgb
            predictedPaint.strokeWidth = activeStroke!!.baseSize * (0.4f + 0.6f * lastCommitted.pressure)
            predictedPaint.alpha = (activeStroke!!.opacity * 190f).roundToInt()
            canvas.drawPath(predictedPath, predictedPaint)
        }
        canvas.restore()

        // Crisp 1px canvas frame border
        borderPaint.strokeWidth = 1.5f / zoomScale
        canvas.drawRect(0f, 0f, document.canvasWidth.toFloat(), document.canvasHeight.toFloat(), borderPaint)

        // Photo layer bounds guide & corner resize handles when repositioning/resizing image
        val activeImgForOverlay = if (isImageEditMode) document.activeLayer()?.image else null
        if (activeImgForOverlay != null) {
            val cx = activeImgForOverlay.x + activeImgForOverlay.width * 0.5f
            val cy = activeImgForOverlay.y + activeImgForOverlay.height * 0.5f
            val halfW = activeImgForOverlay.width * activeImgForOverlay.scale * 0.5f
            val halfH = activeImgForOverlay.height * activeImgForOverlay.scale * 0.5f
            canvas.save()
            canvas.rotate(activeImgForOverlay.rotationDeg, cx, cy)
            scratchRectF.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            pivotGuidePaint.strokeWidth = 2.2f / zoomScale
            canvas.drawRect(scratchRectF, pivotGuidePaint)
            canvas.restore()
        }
        canvas.restore()

        // Crisp screen-space circular corner handles for finger/stylus photo resizing
        if (activeImgForOverlay != null) {
            computeImageCornersCanvas(
                x = activeImgForOverlay.x,
                y = activeImgForOverlay.y,
                w = activeImgForOverlay.width,
                h = activeImgForOverlay.height,
                scale = activeImgForOverlay.scale,
                rotDeg = activeImgForOverlay.rotationDeg,
                out8 = cornerPointsCanvas
            )
            viewportMatrix.mapPoints(cornerPointsScreen, cornerPointsCanvas)
            val handleRadius = 8.5f * resources.displayMetrics.density
            val prevStrokeWidth = pivotPaint.strokeWidth
            pivotPaint.strokeWidth = 2.5f * resources.displayMetrics.density
            for (i in 0 until 4) {
                val hx = cornerPointsScreen[i * 2]
                val hy = cornerPointsScreen[i * 2 + 1]
                canvas.drawCircle(hx, hy, handleRadius, pivotCenterPaint)
                canvas.drawCircle(hx, hy, handleRadius, pivotPaint)
            }
            pivotPaint.strokeWidth = prevStrokeWidth
        }

        // Draw Pivot reticle overlay in screen space
        if (isPivotOverlayVisible || isPivotEditMode) {
            drawPivotOverlay(canvas)
        }

        // Draw Hover cursor (S Pen Air Preview)
        if (isHovering && spenSettings.hoverPreviewEnabled && !isSamplingColor) {
            drawHoverCursor(canvas)
        }

        // Draw remote collaborators' cursors & name tags in screen space
        var anyCursorMoving = false
        if (remoteCursors.isNotEmpty()) {
            anyCursorMoving = drawRemoteCursors(canvas)
        } else if (smoothedRemoteCursors.isNotEmpty()) {
            smoothedRemoteCursors.clear()
        }

        // Draw Eyedropper color loupe
        if (isSamplingColor) {
            drawEyedropperLoupe(canvas)
        }

        val shouldAnimate = (isPlaying && sceneRenderer.isSceneAnimated(document)) ||
            activeStroke != null ||
            isDraggingPivot ||
            remoteLiveStrokes.isNotEmpty() ||
            anyCursorMoving
        if (shouldAnimate) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawRemoteCursors(canvas: Canvas): Boolean {
        val density = resources.displayMetrics.density
        val padH = 7f * density
        val padV = 3f * density
        var moving = false
        val activeIds = remoteCursors.mapTo(HashSet()) { it.peerId }
        smoothedRemoteCursors.keys.retainAll(activeIds)
        for (cursor in remoteCursors) {
            val cur = smoothedRemoteCursors.getOrPut(cursor.peerId) {
                floatArrayOf(cursor.canvasX, cursor.canvasY)
            }
            val dx = cursor.canvasX - cur[0]
            val dy = cursor.canvasY - cur[1]
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist > 240f || dist < 0.25f) {
                cur[0] = cursor.canvasX
                cur[1] = cursor.canvasY
            } else {
                cur[0] += dx * 0.45f
                cur[1] += dy * 0.45f
                moving = true
            }
            canvasToScreen(cur[0], cur[1], scratchPointArr)
            val sx = scratchPointArr[0]
            val sy = scratchPointArr[1]
            val ringR = ((cursor.brushSize * zoomScale) * 0.5f).coerceIn(5f * density, 48f * density)

            remoteCursorRingPaint.strokeWidth = (if (cursor.isDrawing) 2.5f else 1.8f) * density
            remoteCursorRingPaint.color = cursor.colorArgb
            canvas.drawCircle(sx, sy, ringR, remoteCursorRingPaint)

            remoteCursorFillPaint.color = cursor.colorArgb
            canvas.drawCircle(sx, sy, 3.2f * density, remoteCursorFillPaint)

            val label = cursor.displayName
            val textW = remoteCursorTextPaint.measureText(label)
            val bx = sx + ringR + 6f * density
            val by = sy - 10f * density
            remoteBadgeRect.set(bx, by - 12f * density, bx + textW + padH * 2f, by + padV * 2f)
            remoteCursorBadgePaint.color = cursor.colorArgb
            canvas.drawRoundRect(remoteBadgeRect, 8f * density, 8f * density, remoteCursorBadgePaint)
            canvas.drawText(label, bx + padH, by + 1f * density, remoteCursorTextPaint)
        }
        return moving
    }

    private fun drawPivotOverlay(canvas: Canvas) {
        val layer = document.activeLayer() ?: return
        val (px, py) = MotionMath.resolvePivot(layer, document.canvasWidth, document.canvasHeight)
        canvasToScreen(px, py, scratchPointArr)
        val sx = scratchPointArr[0]
        val sy = scratchPointArr[1]

        // Draw guide arc or orbit circle if layer has SWING or ORBIT
        val orbitEffect = layer.motion.effects.firstOrNull { it.enabled && it.type == MotionEffectType.ORBIT }
        if (orbitEffect != null) {
            canvas.drawCircle(sx, sy, orbitEffect.intensity * zoomScale, pivotGuidePaint)
        }
        val swingEffect = layer.motion.effects.firstOrNull { it.enabled && it.type == MotionEffectType.SWING }
        if (swingEffect != null) {
            val r = 74f
            scratchRectF.set(sx - r, sy - r, sx + r, sy + r)
            canvas.drawArc(scratchRectF, -90f - swingEffect.intensity, swingEffect.intensity * 2f, false, pivotGuidePaint)
        }

        val radius = if (isPivotEditMode) 22f else 15f
        val arm = radius + 9f
        hoverOuterPaint.strokeWidth = 4f
        canvas.drawCircle(sx, sy, radius, hoverOuterPaint)
        canvas.drawCircle(sx, sy, radius, pivotPaint)
        canvas.drawLine(sx - arm, sy, sx - 6f, sy, pivotPaint)
        canvas.drawLine(sx + 6f, sy, sx + arm, sy, pivotPaint)
        canvas.drawLine(sx, sy - arm, sx, sy - 6f, pivotPaint)
        canvas.drawLine(sx, sy + 6f, sx, sy + arm, pivotPaint)
        canvas.drawCircle(sx, sy, 4f, pivotCenterPaint)
    }

    private fun drawHoverCursor(canvas: Canvas) {
        val radius = ((activeBrushSize * zoomScale) * 0.5f).coerceIn(5f, 180f)
        hoverOuterPaint.strokeWidth = 2.4f
        canvas.drawCircle(hoverScreenX, hoverScreenY, radius, hoverOuterPaint)
        canvas.drawCircle(hoverScreenX, hoverScreenY, radius, hoverInnerPaint)

        if (activeTool == ActiveTool.ERASER || BrushCatalog.spec(activeBrushType).isEraser) {
            canvas.drawLine(hoverScreenX - 5f, hoverScreenY - 5f, hoverScreenX + 5f, hoverScreenY + 5f, hoverInnerPaint)
            canvas.drawLine(hoverScreenX + 5f, hoverScreenY - 5f, hoverScreenX - 5f, hoverScreenY + 5f, hoverInnerPaint)
        } else {
            hoverDotPaint.color = activeColorArgb
            canvas.drawCircle(hoverScreenX, hoverScreenY, 3f, hoverDotPaint)
        }

        if (spenSettings.hoverShowTiltIndicator && hoverTilt > 0.06f) {
            val angleRad = hoverOrientation - (PI / 2.0).toFloat()
            val len = (radius + 10f + hoverTilt * 24f).coerceAtMost(radius + 36f)
            val tx = hoverScreenX + cos(angleRad) * len
            val ty = hoverScreenY + sin(angleRad) * len
            val rx = hoverScreenX + cos(angleRad) * radius
            val ry = hoverScreenY + sin(angleRad) * radius
            canvas.drawLine(rx, ry, tx, ty, pivotPaint)
        }
    }

    private fun drawEyedropperLoupe(canvas: Canvas) {
        val r = 44f
        val cy = (sampleScreenY - 76f).coerceAtLeast(r + 12f)
        val cx = sampleScreenX
        loupeFillPaint.color = sampledColorPreview
        canvas.drawCircle(cx, cy, r, loupeFillPaint)
        canvas.drawCircle(cx, cy, r, loupeBorderPaint)
        hoverOuterPaint.strokeWidth = 2f
        canvas.drawCircle(cx, cy, r + 2f, hoverOuterPaint)
        canvas.drawCircle(sampleScreenX, sampleScreenY, 8f, hoverOuterPaint)
        canvas.drawCircle(sampleScreenX, sampleScreenY, 6f, hoverInnerPaint)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelFingerLongPress()
        samplingBitmap?.recycle()
        samplingBitmap = null
        sceneRenderer.clearLayerCache()
    }
}
