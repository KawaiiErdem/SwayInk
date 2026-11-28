package com.swayink.studio.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.swayink.studio.canvas.ActiveTool
import com.swayink.studio.canvas.DrawingCanvasView
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.InputDrawMode
import com.swayink.studio.core.engine.RadialMenuTriggerMode
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.gallery.RenameProjectDialog
import com.swayink.studio.ui.state.AutosaveState
import com.swayink.studio.ui.state.EditorUiState
import com.swayink.studio.ui.state.EditorViewModel
import com.swayink.studio.ui.state.InspectorPanel
import com.swayink.studio.ui.state.RadialMenuState
import com.swayink.studio.ui.theme.LanguagePickerDialog
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.ui.theme.TabularLabelStyle
import com.swayink.studio.ui.theme.ThemePickerDialog
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current

    var showRenameDialog by remember { mutableStateOf(false) }
    var lastFitTrigger by remember { mutableIntStateOf(-1) }
    var lastPhotoPickerTrigger by remember { mutableIntStateOf(0) }
    var canvasViewRef by remember { mutableStateOf<DrawingCanvasView?>(null) }

    var isDrawingRaw by remember { mutableStateOf(false) }
    var isHoveringRaw by remember { mutableStateOf(false) }
    var isDrawingDebounced by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importPhotoToNewLayer(uri, s.photoDefaultName)
        }
    }

    LaunchedEffect(state.requestPhotoPickerTrigger) {
        if (state.requestPhotoPickerTrigger > lastPhotoPickerTrigger) {
            lastPhotoPickerTrigger = state.requestPhotoPickerTrigger
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    LaunchedEffect(isDrawingRaw) {
        if (isDrawingRaw) {
            isDrawingDebounced = true
        } else {
            delay(320L)
            isDrawingDebounced = false
        }
    }

    val canAutoFade = state.spenSettings.autoFadeUiOnPen &&
        state.openPanel == InspectorPanel.NONE &&
        !state.isPivotEditMode &&
        !state.isImageEditMode &&
        !state.radialMenu.visible

    val targetChromeAlpha = when {
        canAutoFade && isDrawingDebounced -> 0f
        canAutoFade && isHoveringRaw -> 0.56f
        else -> 1f
    }
    val targetTopBlurAlpha = when {
        canAutoFade && (isDrawingDebounced || isHoveringRaw) -> 0f
        else -> 1f
    }

    val chromeAlpha by animateFloatAsState(
        targetValue = targetChromeAlpha,
        animationSpec = tween(durationMillis = if (targetChromeAlpha < 0.9f) 200 else 300),
        label = "chromeFade"
    )
    val topBlurAlpha by animateFloatAsState(
        targetValue = targetTopBlurAlpha,
        animationSpec = tween(durationMillis = if (targetTopBlurAlpha < 0.9f) 220 else 300),
        label = "topBlurFade"
    )

    BackHandler {
        if (state.radialMenu.visible) {
            viewModel.dismissRadialMenu()
        } else if (state.openPanel != InspectorPanel.NONE) {
            viewModel.closePanels()
        } else {
            onNavigateBack()
        }
    }

    LaunchedEffect(state.fitCanvasTrigger) {
        if (state.fitCanvasTrigger != lastFitTrigger) {
            lastFitTrigger = state.fitCanvasTrigger
            canvasViewRef?.fitCanvasToView(animateReset = true)
        }
    }

    if (!state.isLoaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = cs.primary)
        }
        return
    }

    val activeSpec = remember(state.activeBrushType) { BrushCatalog.spec(state.activeBrushType) }
    val activeLayer = state.document.activeLayer()
    val leftHanded = state.spenSettings.leftHandedMode
    val density = LocalDensity.current
    val radialMarginPx = remember(density) { with(density) { (142.dp + 16.dp).toPx() } }
    var rootWidthPx by remember { mutableFloatStateOf(0f) }
    var rootHeightPx by remember { mutableFloatStateOf(0f) }
    val deskBgArgb = cs.background.toArgb()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .onSizeChanged { sz ->
                rootWidthPx = sz.width.toFloat()
                rootHeightPx = sz.height.toFloat()
            }
            .pointerInput(state.radialMenu.visible, state.spenSettings.radialMenuMode, radialMarginPx) {
                if (state.radialMenu.visible) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: continue
                            viewModel.onHoverPositionMoved(
                                screenX = change.position.x,
                                screenY = change.position.y,
                                viewportW = rootWidthPx,
                                viewportH = rootHeightPx,
                                marginPx = radialMarginPx
                            )
                            if (state.spenSettings.radialMenuMode == RadialMenuTriggerMode.HOLD_AND_RELEASE) {
                                if (!event.buttons.areAnyPressed) {
                                    viewModel.onStylusHoverButton(change.position.x, change.position.y, false)
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // 1. 100% Fullscreen Native Canvas
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                DrawingCanvasView(ctx, viewModel.imageCache).apply {
                    canvasViewRef = this
                    onStrokeCommitted = { stroke -> viewModel.commitStroke(stroke) }
                    onColorSampled = { argb, isFinal -> viewModel.onColorSampled(argb, isFinal) }
                    onPivotDragged = { x, y, finished -> viewModel.onPivotDragged(x, y, finished) }
                    onImageDragged = { dx, dy, finished -> viewModel.onImageDragged(dx, dy, finished) }
                    onImageTransformed = { x, y, sc, rot, finished ->
                        viewModel.onImageTransformed(x, y, sc, rot, finished)
                    }
                    onHoverButtonChanged = { sx, sy, down -> viewModel.onStylusHoverButton(sx, sy, down) }
                    onHoverButtonDoubleClick = { sx, sy -> viewModel.onStylusHoverDoubleClick(sx, sy) }
                    onOpenRadialMenuAt = { sx, sy -> viewModel.openRadialMenuAt(sx, sy) }
                    onHoverPositionMoved = { sx, sy ->
                        viewModel.onHoverPositionMoved(
                            screenX = sx,
                            screenY = sy,
                            viewportW = rootWidthPx,
                            viewportH = rootHeightPx,
                            marginPx = radialMarginPx
                        )
                    }
                    onPenActivityChanged = { drawing, hovering ->
                        isDrawingRaw = drawing
                        isHoveringRaw = hovering
                    }
                    onStylusPresenceChanged = { det -> viewModel.setSessionStylusDetected(det) }
                    onTwoFingerUndo = { viewModel.undo() }
                    onThreeFingerRedo = { viewModel.redo() }
                    onPlaybackTimeTick = { t -> viewModel.setPlaybackTime(t) }
                    onViewportChanged = { scale -> viewModel.updateZoomPercent(scale) }
                    onCanvasInteractionStarted = { viewModel.dismissRadialMenu() }
                }
            },
            update = { view ->
                canvasViewRef = view
                view.deskBackgroundColor = deskBgArgb
                view.document = state.document
                view.spenSettings = state.spenSettings
                view.activeTool = state.activeTool
                view.activeBrushType = state.activeBrushType
                view.activeColorArgb = state.activeColorArgb
                view.activeBrushSize = state.brushSize
                view.activeBrushOpacity = state.brushOpacity
                view.activeWiggleIntensity = state.wiggleIntensity
                view.activeAnimSpeed = state.animSpeed
                view.activeStabilization = state.stabilization
                view.isPlaying = state.isPlaying
                if (!state.isPlaying) {
                    view.currentTimeSec = state.currentTimeSec
                }
                view.showGrid = state.showGrid
                view.isPivotOverlayVisible = state.openPanel == InspectorPanel.MOTION
                view.isPivotEditMode = state.isPivotEditMode
                view.isImageEditMode = state.isImageEditMode
            }
        )

        // 2. Borderless Auto-Fading Floating Top Controls with Feathered Blurred Mist
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = topBlurAlpha }
                    .blur(radius = 26.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    .background(
                        color = cs.surfaceContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(32.dp)
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = chromeAlpha }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onNavigateBack, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = s.backToGallery,
                        tint = cs.onSurface
                    )
                }

                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showRenameDialog = true }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = state.document.name,
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val saveColor = when (state.autosaveState) {
                            AutosaveState.SAVED -> semantic.success
                            AutosaveState.SAVING -> semantic.warning
                            AutosaveState.DIRTY -> cs.onSurfaceVariant
                        }
                        val saveText = when (state.autosaveState) {
                            AutosaveState.SAVED -> s.autosaveSaved
                            AutosaveState.SAVING -> s.autosaveSaving
                            AutosaveState.DIRTY -> s.autosaveDirty
                        }
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(saveColor)
                        )
                        Text(
                            text = saveText,
                            color = saveColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surfaceContainerHigh)
                        .clickable { viewModel.triggerFitCanvas() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "%${state.zoomPercent}",
                        style = TabularLabelStyle.copy(fontSize = 11.sp, color = cs.onSurfaceVariant)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioSurfaceButton(
                        onClick = { viewModel.togglePlayback() },
                        selected = state.isPlaying,
                        accent = semantic.success,
                        icon = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        label = if (state.isPlaying) s.liveLabel else s.pausedLabel
                    )

                    StudioSurfaceButton(
                        onClick = {
                            if (state.activeTool != ActiveTool.BRUSH) {
                                viewModel.selectTool(ActiveTool.BRUSH)
                            } else {
                                viewModel.togglePanel(InspectorPanel.BRUSHES)
                            }
                        },
                        selected = state.activeTool == ActiveTool.BRUSH || state.openPanel == InspectorPanel.BRUSHES,
                        icon = Icons.Outlined.Brush,
                        label = s.brushName(activeSpec.type)
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.selectTool(ActiveTool.ERASER) },
                        selected = state.activeTool == ActiveTool.ERASER,
                        icon = Icons.Outlined.AutoFixHigh
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.selectTool(ActiveTool.EYEDROPPER) },
                        selected = state.activeTool == ActiveTool.EYEDROPPER,
                        icon = Icons.Outlined.Colorize
                    )

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(state.activeColorArgb))
                            .then(
                                if (state.openPanel == InspectorPanel.COLOR) {
                                    Modifier.border(2.5.dp, cs.primary, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { viewModel.togglePanel(InspectorPanel.COLOR) }
                    )

                    // Direct Photo Layer Import
                    StudioSurfaceButton(
                        onClick = { viewModel.triggerPhotoPicker() },
                        icon = Icons.Outlined.AddPhotoAlternate,
                        label = s.addPhotoBtn
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.togglePanel(InspectorPanel.LAYERS) },
                        selected = state.openPanel == InspectorPanel.LAYERS,
                        icon = Icons.Outlined.Layers,
                        label = "${state.document.currentFrame().layers.size}"
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.togglePanel(InspectorPanel.MOTION) },
                        selected = state.openPanel == InspectorPanel.MOTION,
                        accent = if (activeLayer?.motion?.hasAnyMotion == true) cs.tertiary else null,
                        icon = Icons.Outlined.Animation,
                        label = s.motionButton
                    )

                    // 1-tap Input Mode pill (Smart / Finger+Pen / Pen Only)
                    val inputChipText = when (state.spenSettings.inputDrawMode) {
                        InputDrawMode.AUTO_SMART -> if (state.sessionStylusDetected) s.inputChipPenOnly else s.inputChipAuto
                        InputDrawMode.FINGER_AND_STYLUS -> s.inputChipFingerPen
                        InputDrawMode.STYLUS_ONLY -> s.inputChipPenOnly
                    }
                    StudioSurfaceButton(
                        onClick = { viewModel.cycleInputDrawMode() },
                        icon = Icons.Outlined.TouchApp,
                        label = inputChipText
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.toggleFrameStrip() },
                        selected = state.isFrameStripVisible,
                        icon = Icons.Outlined.MovieCreation
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.toggleGrid() },
                        selected = state.showGrid,
                        icon = Icons.Outlined.GridOn
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.setShowThemeDialog(true) },
                        icon = Icons.Outlined.Palette
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.setShowSPenSettings(true) },
                        icon = Icons.Outlined.Tune
                    )

                    StudioSurfaceButton(
                        onClick = { viewModel.openExportDialog() },
                        selected = true,
                        icon = Icons.Outlined.FileUpload,
                        label = s.exportButton
                    )
                }
            }
        }

        // 3. Adaptive Borderless Vertical Edge Rail (Size, Opacity, Undo, Redo, Radial Quick Wheel)
        StudioVerticalRail(
            size = state.brushSize,
            minSize = activeSpec.minSize,
            maxSize = activeSpec.maxSize,
            opacity = state.brushOpacity,
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            onSizeChange = { viewModel.updateBrushSize(it) },
            onOpacityChange = { viewModel.updateBrushOpacity(it) },
            onUndo = { viewModel.undo() },
            onRedo = { viewModel.redo() },
            onOpenRadialMenu = {
                viewModel.onStylusHoverButton(rootWidthPx * 0.5f, rootHeightPx * 0.5f, true)
            },
            modifier = Modifier
                .align(if (leftHanded) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 12.dp)
                .graphicsLayer { alpha = chromeAlpha }
        )

        // 4. Slide-Over Material You Inspector Panels
        val panelAlign = if (leftHanded) Alignment.CenterStart else Alignment.CenterEnd
        val panelPaddingTop = 76.dp
        val panelPaddingBottom = if (state.isFrameStripVisible) 84.dp else 16.dp

        AnimatedVisibility(
            visible = state.openPanel != InspectorPanel.NONE,
            enter = fadeIn() + slideInHorizontally { fullW -> if (leftHanded) -fullW / 2 else fullW / 2 },
            exit = fadeOut() + slideOutHorizontally { fullW -> if (leftHanded) -fullW / 2 else fullW / 2 },
            modifier = Modifier
                .align(panelAlign)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = panelPaddingTop, bottom = panelPaddingBottom)
        ) {
            when (state.openPanel) {
                InspectorPanel.BRUSHES -> BrushPanel(
                    activeBrushType = state.activeBrushType,
                    activeColorArgb = state.activeColorArgb,
                    brushSize = state.brushSize,
                    brushOpacity = state.brushOpacity,
                    wiggleIntensity = state.wiggleIntensity,
                    animSpeed = state.animSpeed,
                    stabilization = state.stabilization,
                    onSelectBrush = { viewModel.selectBrush(it) },
                    onSizeChange = { viewModel.updateBrushSize(it) },
                    onOpacityChange = { viewModel.updateBrushOpacity(it) },
                    onWiggleChange = { viewModel.updateBrushWiggle(it) },
                    onAnimSpeedChange = { viewModel.updateBrushAnimSpeed(it) },
                    onStabilizationChange = { viewModel.updateStabilization(it) }
                )

                InspectorPanel.LAYERS -> LayersPanel(
                    layers = state.document.currentFrame().layers,
                    activeLayerId = state.document.activeLayerId,
                    isImageEditMode = state.isImageEditMode,
                    onSelectLayer = { viewModel.selectLayer(it) },
                    onAddLayer = { viewModel.addLayer() },
                    onAddPhotoLayer = { viewModel.triggerPhotoPicker() },
                    onDuplicateLayer = { viewModel.duplicateLayer(it) },
                    onDeleteLayer = { viewModel.deleteLayer(it) },
                    onClearActiveLayer = { viewModel.clearActiveLayer() },
                    onToggleVisibility = { viewModel.toggleLayerVisibility(it) },
                    onToggleLock = { viewModel.toggleLayerLock(it) },
                    onRenameLayer = { id, newName -> viewModel.renameLayer(id, newName) },
                    onSetOpacity = { id, op -> viewModel.setLayerOpacity(id, op) },
                    onSetBlendMode = { id, bm -> viewModel.setLayerBlendMode(id, bm) },
                    onMoveLayer = { id, delta -> viewModel.moveLayer(id, delta) },
                    onOpenLayerMotion = {
                        viewModel.selectLayer(it)
                        viewModel.togglePanel(InspectorPanel.MOTION)
                    },
                    onToggleImageEditMode = { viewModel.toggleImageEditMode() },
                    onUpdateLayerImage = { rec, fn -> viewModel.updateActiveLayerImage(rec, fn) },
                    onFitLayerImage = { viewModel.fitActiveLayerImageToCanvas() },
                    onRemoveLayerImage = { viewModel.removeActiveLayerImage() }
                )

                InspectorPanel.MOTION -> LayerMotionPanel(
                    layer = activeLayer,
                    canvasWidth = state.document.canvasWidth,
                    canvasHeight = state.document.canvasHeight,
                    loopDurationSec = state.document.loopDurationSec,
                    isPlaying = state.isPlaying,
                    isPivotEditMode = state.isPivotEditMode,
                    onTogglePlayback = { viewModel.togglePlayback() },
                    onTogglePivotEditMode = { viewModel.togglePivotEditMode() },
                    onSetPivotMode = { viewModel.setPivotMode(it) },
                    onUpdateMotion = { rec, fn -> viewModel.updateActiveLayerMotion(rec, fn) },
                    onToggleEffect = { viewModel.toggleMotionEffect(it) },
                    onUpdateEffect = { id, rec, fn -> viewModel.updateMotionEffect(id, rec, fn) },
                    onLoopDurationChange = { viewModel.setLoopDuration(it) }
                )

                InspectorPanel.COLOR -> ColorPanel(
                    activeColorArgb = state.activeColorArgb,
                    canvasBackgroundColor = state.document.backgroundColor,
                    transparentBackground = state.document.transparentBackground,
                    recentColors = state.recentColors,
                    onSelectColor = { argb, rec -> viewModel.selectColor(argb, rec) },
                    onSelectCanvasBackground = { colorArgb, transparent, recUndo ->
                        viewModel.setCanvasBackground(colorArgb, transparent, recUndo)
                    }
                )

                InspectorPanel.NONE -> Unit
            }
        }

        // 5. Pivot / Image Drag Mode Floating Hint Pill
        AnimatedVisibility(
            visible = state.isPivotEditMode || state.isImageEditMode,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (state.isFrameStripVisible) 80.dp else 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cs.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (state.isImageEditMode) s.imageDragHint else s.pivotDragHint,
                        color = cs.onPrimaryContainer,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    StudioSurfaceButton(
                        onClick = {
                            if (state.isImageEditMode) viewModel.toggleImageEditMode()
                            else viewModel.togglePivotEditMode()
                        },
                        selected = true,
                        icon = Icons.Outlined.Check,
                        label = s.done,
                        height = 28.dp
                    )
                }
            }
        }

        // 6. Collapsible Bottom Frame Strip
        AnimatedVisibility(
            visible = state.isFrameStripVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .graphicsLayer { alpha = chromeAlpha }
        ) {
            FrameStripBar(
                frames = state.document.frames,
                activeFrameIndex = state.document.activeFrameIndex,
                onionSkinEnabled = state.document.onionSkinEnabled,
                playbackFps = state.document.playbackFps,
                isPlaying = state.isPlaying,
                onSelectFrame = { viewModel.selectFrame(it) },
                onAddFrame = { viewModel.addFrame() },
                onDuplicateFrame = { viewModel.duplicateActiveFrame() },
                onDeleteFrame = { viewModel.deleteActiveFrame() },
                onToggleOnionSkin = { viewModel.toggleOnionSkin() },
                onTogglePlayback = { viewModel.togglePlayback() },
                onChangeFps = { viewModel.setPlaybackFps(it) }
            )
        }

        // 7. Animated Radial Quick Menu
        RadialQuickMenu(
            visible = state.radialMenu.visible,
            anchorX = state.radialMenu.anchorX,
            anchorY = state.radialMenu.anchorY,
            hoveredSlotIndex = state.radialMenu.hoveredSlotIndex,
            slots = state.spenSettings.radialMenuSlots,
            activeColorArgb = state.activeColorArgb,
            isPlaying = state.isPlaying,
            hapticsEnabled = state.spenSettings.hapticFeedbackEnabled,
            onSelectSlot = { slot -> viewModel.executeRadialSlot(slot) },
            onDismiss = { viewModel.dismissRadialMenu() }
        )
    }

    if (showRenameDialog) {
        RenameProjectDialog(
            initialName = state.document.name,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                showRenameDialog = false
                viewModel.renameDocument(newName)
            }
        )
    }

    if (state.showSPenSettings) {
        SPenSettingsDialog(
            settings = state.spenSettings,
            onUpdate = { viewModel.updateSPenSettings(it) },
            onOpenLanguagePicker = { viewModel.setShowLanguageDialog(true) },
            onDismiss = { viewModel.setShowSPenSettings(false) }
        )
    }

    if (state.showThemeDialog) {
        ThemePickerDialog(
            currentPreset = state.spenSettings.themePreset,
            darkTheme = state.spenSettings.darkTheme,
            onSelectTheme = { preset, dark -> viewModel.updateTheme(preset, dark) },
            onDismiss = { viewModel.setShowThemeDialog(false) }
        )
    }

    if (state.showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguage = state.spenSettings.language,
            onSelectLanguage = { lang -> viewModel.updateLanguage(lang) },
            onDismiss = { viewModel.setShowLanguageDialog(false) }
        )
    }

    if (state.showExportDialog) {
        ExportDialog(
            projectName = state.document.name,
            canvasWidth = state.document.canvasWidth,
            canvasHeight = state.document.canvasHeight,
            transparentCanvas = state.document.transparentBackground,
            config = state.exportConfig,
            exportState = state.exportState,
            onUpdateConfig = { viewModel.updateExportConfig(it) },
            onStartExport = { viewModel.startExport() },
            onDismiss = { viewModel.closeExportDialog() }
        )
    }
}

@Composable
private fun StudioVerticalRail(
    size: Float,
    minSize: Float,
    maxSize: Float,
    opacity: Float,
    canUndo: Boolean,
    canRedo: Boolean,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenRadialMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.width(54.dp),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow.copy(alpha = 0.88f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "${size.roundToInt()}",
                style = TabularLabelStyle.copy(fontSize = 11.sp, color = cs.onSurface)
            )
            VerticalTrackSlider(
                fraction = ((size - minSize) / (maxSize - minSize).coerceAtLeast(1f)).coerceIn(0f, 1f),
                onFractionChange = { frac ->
                    onSizeChange(minSize + frac * (maxSize - minSize))
                },
                accent = cs.primary,
                trackBg = cs.surfaceContainerHighest,
                thumbCenter = cs.onPrimary,
                modifier = Modifier
                    .width(28.dp)
                    .height(124.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "${(opacity * 100).roundToInt()}%",
                style = TabularLabelStyle.copy(fontSize = 10.sp, color = cs.onSurfaceVariant)
            )
            VerticalTrackSlider(
                fraction = opacity.coerceIn(0.05f, 1f),
                onFractionChange = { frac ->
                    onOpacityChange(0.05f + frac * 0.95f)
                },
                accent = cs.tertiary,
                trackBg = cs.surfaceContainerHighest,
                thumbCenter = cs.onTertiary,
                modifier = Modifier
                    .width(28.dp)
                    .height(98.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            StudioSurfaceButton(
                onClick = onUndo,
                enabled = canUndo,
                icon = Icons.AutoMirrored.Outlined.Undo,
                height = 36.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.fillMaxWidth()
            )
            StudioSurfaceButton(
                onClick = onRedo,
                enabled = canRedo,
                icon = Icons.AutoMirrored.Outlined.Redo,
                height = 36.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.fillMaxWidth()
            )
            StudioSurfaceButton(
                onClick = onOpenRadialMenu,
                icon = Icons.Outlined.RadioButtonChecked,
                height = 36.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun VerticalTrackSlider(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    accent: Color,
    trackBg: Color,
    thumbCenter: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    val frac = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onFractionChange(frac)
                },
                onVerticalDrag = { change, _ ->
                    change.consume()
                    val frac = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onFractionChange(frac)
                }
            )
        }
    ) {
        val trackW = 8.dp.toPx()
        val left = (size.width - trackW) * 0.5f
        val top = 8.dp.toPx()
        val usableH = (size.height - top * 2f).coerceAtLeast(10f)

        drawRoundRect(
            color = trackBg,
            topLeft = Offset(left, top),
            size = Size(trackW, usableH),
            cornerRadius = CornerRadius(trackW * 0.5f)
        )

        val fillH = usableH * fraction.coerceIn(0f, 1f)
        val thumbY = top + usableH - fillH
        drawRoundRect(
            color = accent,
            topLeft = Offset(left, thumbY),
            size = Size(trackW, fillH),
            cornerRadius = CornerRadius(trackW * 0.5f)
        )

        drawCircle(
            color = accent,
            radius = 8.dp.toPx(),
            center = Offset(size.width * 0.5f, thumbY)
        )
        drawCircle(
            color = thumbCenter,
            radius = 3.dp.toPx(),
            center = Offset(size.width * 0.5f, thumbY)
        )
    }
}
