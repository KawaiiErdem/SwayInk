package com.swayink.studio.ui.editor

import android.os.Build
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.swayink.studio.core.engine.StudioLayoutMode
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.gallery.RenameProjectDialog
import com.swayink.studio.ui.community.PublishCommunityDialog
import com.swayink.studio.ui.state.AutosaveState
import com.swayink.studio.ui.state.EditorUiState
import com.swayink.studio.ui.state.EditorViewModel
import com.swayink.studio.ui.state.InspectorPanel
import com.swayink.studio.ui.state.RadialMenuState
import com.swayink.studio.ui.theme.LanguagePickerDialog
import com.swayink.studio.ui.theme.LocalStudioLayout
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
    val layout = LocalStudioLayout.current

    var showRenameDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var lastFitTrigger by remember { mutableIntStateOf(-1) }
    var lastPhotoPickerTrigger by remember { mutableIntStateOf(0) }
    var canvasViewRef by remember { mutableStateOf<DrawingCanvasView?>(null) }
    var showPublishCommunityDialog by remember { mutableStateOf(false) }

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

    LaunchedEffect(viewModel, canvasViewRef) {
        val view = canvasViewRef ?: return@LaunchedEffect
        viewModel.collabLiveState.collect { live ->
            view.remoteLiveStrokes = live.remoteLiveStrokes
            view.remoteCursors = live.remoteCursors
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
    val radialMarginPx = remember(density, layout.radialOuterRadiusDp) {
        with(density) { (layout.radialOuterRadiusDp.dp + 16.dp).toPx() }
    }
    var rootWidthPx by remember { mutableFloatStateOf(0f) }
    var rootHeightPx by remember { mutableFloatStateOf(0f) }
    val deskBgArgb = cs.background.toArgb()
    val inputChipText = when (state.spenSettings.inputDrawMode) {
        InputDrawMode.AUTO_SMART -> if (state.sessionStylusDetected) s.inputChipPenOnly else s.inputChipAuto
        InputDrawMode.FINGER_AND_STYLUS -> s.inputChipFingerPen
        InputDrawMode.STYLUS_ONLY -> s.inputChipPenOnly
    }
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
                    onLiveStrokeUpdated = { stroke, cx, cy, isDrawing ->
                        viewModel.onLocalLiveStrokeUpdate(stroke, cx, cy, isDrawing)
                    }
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
                view.assetRevision = state.assetRevision
            }
        )

        // 2. Borderless Auto-Fading Floating Top Controls with Feathered Blurred Mist
        val topBarPadH = if (layout.isPhone) 10.dp else 14.dp
        val topBarPadV = when (layout.mode) {
            StudioLayoutMode.PHONE_PORTRAIT -> 6.dp
            StudioLayoutMode.PHONE_LANDSCAPE -> 4.dp
            StudioLayoutMode.TABLET -> 10.dp
        }
        val topBarHeight = when (layout.mode) {
            StudioLayoutMode.PHONE_PORTRAIT -> 48.dp
            StudioLayoutMode.PHONE_LANDSCAPE -> 46.dp
            StudioLayoutMode.TABLET -> 54.dp
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = topBarPadH, vertical = topBarPadV)
                .fillMaxWidth()
                .height(topBarHeight)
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
                    .padding(horizontal = if (layout.isPhone) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (layout.isPhone) 6.dp else 8.dp)
            ) {
                when (layout.mode) {
                    StudioLayoutMode.PHONE_PORTRAIT -> {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = s.backToGallery,
                                tint = cs.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showRenameDialog = true }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = state.document.name,
                                color = cs.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(saveColor)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable { viewModel.triggerFitCanvas() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "%${state.zoomPercent}",
                                style = TabularLabelStyle.copy(fontSize = 10.5.sp, color = cs.onSurfaceVariant)
                            )
                        }

                        StudioSurfaceButton(
                            onClick = { viewModel.togglePlayback() },
                            selected = state.isPlaying,
                            accent = semantic.success,
                            icon = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            height = 34.dp,
                            contentPaddingHorizontal = 9.dp
                        )

                        StudioSurfaceButton(
                            onClick = { viewModel.openExportDialog() },
                            selected = true,
                            icon = Icons.Outlined.FileUpload,
                            height = 34.dp,
                            contentPaddingHorizontal = 9.dp
                        )

                        Box {
                            StudioSurfaceButton(
                                onClick = { showOverflowMenu = true },
                                icon = Icons.Outlined.MoreVert,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = cs.surfaceContainerHighest
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        val collabLabel = if (state.collabState.isActive) {
                                            "${s.collabButton} (${state.collabState.peers.size}/${state.collabState.maxParticipants})"
                                        } else {
                                            s.collabButton
                                        }
                                        Text(
                                            collabLabel,
                                            color = if (state.collabState.isActive) semantic.success else cs.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = if (state.collabState.isActive) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Groups,
                                            null,
                                            tint = if (state.collabState.isActive) semantic.success else cs.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.setShowCollabDialog(true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Toplulukta Paylaş", color = cs.onSurface, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.CloudUpload, null, tint = cs.primary)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showPublishCommunityDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.addPhotoBtn, color = cs.onSurface, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.AddPhotoAlternate, null, tint = cs.onSurfaceVariant)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.triggerPhotoPicker()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(inputChipText, color = cs.onSurface, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.TouchApp, null, tint = cs.onSurfaceVariant)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.cycleInputDrawMode()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            s.timelineMenuLabel,
                                            color = if (state.isFrameStripVisible) cs.primary else cs.onSurface,
                                            fontSize = 13.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.MovieCreation,
                                            null,
                                            tint = if (state.isFrameStripVisible) cs.primary else cs.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.toggleFrameStrip()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            s.gridMenuLabel,
                                            color = if (state.showGrid) cs.primary else cs.onSurface,
                                            fontSize = 13.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.GridOn,
                                            null,
                                            tint = if (state.showGrid) cs.primary else cs.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.toggleGrid()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.studioThemeTitle, color = cs.onSurface, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Palette, null, tint = cs.onSurfaceVariant)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.setShowThemeDialog(true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(s.spenSettingsTitle, color = cs.onSurface, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Tune, null, tint = cs.onSurfaceVariant)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.setShowSPenSettings(true)
                                    }
                                )
                            }
                        }
                    }

                    StudioLayoutMode.PHONE_LANDSCAPE -> {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = s.backToGallery,
                                tint = cs.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showRenameDialog = true }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = state.document.name,
                                color = cs.onSurface,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 104.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(saveColor)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable { viewModel.triggerFitCanvas() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "%${state.zoomPercent}",
                                style = TabularLabelStyle.copy(fontSize = 10.5.sp, color = cs.onSurfaceVariant)
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            StudioSurfaceButton(
                                onClick = { viewModel.togglePlayback() },
                                selected = state.isPlaying,
                                accent = semantic.success,
                                icon = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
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
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.selectTool(ActiveTool.ERASER) },
                                selected = state.activeTool == ActiveTool.ERASER,
                                icon = Icons.Outlined.AutoFixHigh,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.selectTool(ActiveTool.EYEDROPPER) },
                                selected = state.activeTool == ActiveTool.EYEDROPPER,
                                icon = Icons.Outlined.Colorize,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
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
                            StudioSurfaceButton(
                                onClick = { viewModel.triggerPhotoPicker() },
                                icon = Icons.Outlined.AddPhotoAlternate,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.togglePanel(InspectorPanel.LAYERS) },
                                selected = state.openPanel == InspectorPanel.LAYERS,
                                icon = Icons.Outlined.Layers,
                                label = "${state.document.currentFrame().layers.size}",
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.togglePanel(InspectorPanel.MOTION) },
                                selected = state.openPanel == InspectorPanel.MOTION,
                                accent = if (activeLayer?.motion?.hasAnyMotion == true) cs.tertiary else null,
                                icon = Icons.Outlined.Animation,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.cycleInputDrawMode() },
                                icon = Icons.Outlined.TouchApp,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.setShowCollabDialog(true) },
                                selected = state.collabState.isActive,
                                accent = if (state.collabState.isActive) semantic.success else null,
                                icon = Icons.Outlined.Groups,
                                label = if (state.collabState.isActive) "${state.collabState.peers.size}/${state.collabState.maxParticipants}" else null,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showPublishCommunityDialog = true },
                                icon = Icons.Outlined.CloudUpload,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.toggleFrameStrip() },
                                selected = state.isFrameStripVisible,
                                icon = Icons.Outlined.MovieCreation,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.toggleGrid() },
                                selected = state.showGrid,
                                icon = Icons.Outlined.GridOn,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.setShowThemeDialog(true) },
                                icon = Icons.Outlined.Palette,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.setShowSPenSettings(true) },
                                icon = Icons.Outlined.Tune,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { viewModel.openExportDialog() },
                                selected = true,
                                icon = Icons.Outlined.FileUpload,
                                height = 34.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                        }
                    }

                    StudioLayoutMode.TABLET -> {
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

                            StudioSurfaceButton(
                                onClick = { viewModel.cycleInputDrawMode() },
                                icon = Icons.Outlined.TouchApp,
                                label = inputChipText
                            )

                            StudioSurfaceButton(
                                onClick = { viewModel.setShowCollabDialog(true) },
                                selected = state.collabState.isActive,
                                accent = if (state.collabState.isActive) semantic.success else null,
                                icon = Icons.Outlined.Groups,
                                label = if (state.collabState.isActive) {
                                    s.collabParticipantsFmt(state.collabState.peers.size, state.collabState.maxParticipants)
                                } else {
                                    s.collabButton
                                }
                            )

                            StudioSurfaceButton(
                                onClick = { showPublishCommunityDialog = true },
                                icon = Icons.Outlined.CloudUpload,
                                label = "Paylaş"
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
            }
        }

        // One-time Samsung Air Command Guidance Pill
        val isSamsungDevice = remember { Build.MANUFACTURER.equals("samsung", ignoreCase = true) }
        AnimatedVisibility(
            visible = isSamsungDevice && state.sessionStylusDetected && !state.spenSettings.hasSeenBrandStylusGuide,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = topBarHeight + topBarPadV * 2 + 6.dp, start = 14.dp, end = 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.secondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = s.stylusGuideSamsungBanner,
                        color = cs.onSecondaryContainer,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    StudioSurfaceButton(
                        onClick = {
                            viewModel.markBrandStylusGuideSeen()
                            viewModel.setShowStylusGuideDialog(true)
                        },
                        selected = true,
                        label = s.stylusGuideOpenBtn,
                        height = 28.dp
                    )
                    IconButton(
                        onClick = { viewModel.markBrandStylusGuideSeen() },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = s.close,
                            tint = cs.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 3. Adaptive Borderless Vertical Edge Rail (Size, Opacity, Undo, Redo, Radial Quick Wheel)
        StudioVerticalRail(
            layoutMode = layout.mode,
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
                .padding(horizontal = if (layout.isPhone) 6.dp else 12.dp)
                .graphicsLayer { alpha = chromeAlpha }
        )

        // 4. Collapsible Bottom Frame Strip
        AnimatedVisibility(
            visible = state.isFrameStripVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    start = if (layout.isPhone) 10.dp else 16.dp,
                    end = if (layout.isPhone) 10.dp else 16.dp,
                    bottom = if (layout.isCompactWidth) 70.dp else 12.dp
                )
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

        // 5. Pivot / Image Drag Mode Floating Hint Pill
        val hintBottomPad = when {
            layout.isCompactWidth && state.isFrameStripVisible -> 176.dp
            layout.isCompactWidth -> 72.dp
            state.isFrameStripVisible -> 80.dp
            else -> 18.dp
        }
        AnimatedVisibility(
            visible = state.isPivotEditMode || state.isImageEditMode,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = hintBottomPad)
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
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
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

        // 6. Phone Portrait Floating Bottom Tool Dock
        if (layout.isCompactWidth) {
            PhoneBottomToolDock(
                activeTool = state.activeTool,
                openPanel = state.openPanel,
                activeColorArgb = state.activeColorArgb,
                layerCount = state.document.currentFrame().layers.size,
                hasActiveLayerMotion = activeLayer?.motion?.hasAnyMotion == true,
                canUndo = state.canUndo,
                canRedo = state.canRedo,
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onBrushClick = {
                    if (state.activeTool != ActiveTool.BRUSH) {
                        viewModel.selectTool(ActiveTool.BRUSH)
                    } else {
                        viewModel.togglePanel(InspectorPanel.BRUSHES)
                    }
                },
                onEraserClick = { viewModel.selectTool(ActiveTool.ERASER) },
                onEyedropperClick = { viewModel.selectTool(ActiveTool.EYEDROPPER) },
                onColorClick = { viewModel.togglePanel(InspectorPanel.COLOR) },
                onLayersClick = { viewModel.togglePanel(InspectorPanel.LAYERS) },
                onMotionClick = { viewModel.togglePanel(InspectorPanel.MOTION) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .graphicsLayer { alpha = chromeAlpha }
            )
        }

        // 7. Adaptive Material You Inspector Panels
        val panelAlign = if (leftHanded) Alignment.CenterStart else Alignment.CenterEnd
        val panelEnter = if (layout.useBottomSheetInspector) {
            fadeIn() + slideInVertically { it / 2 }
        } else {
            fadeIn() + slideInHorizontally { fullW -> if (leftHanded) -fullW / 2 else fullW / 2 }
        }
        val panelExit = if (layout.useBottomSheetInspector) {
            fadeOut() + slideOutVertically { it / 2 }
        } else {
            fadeOut() + slideOutHorizontally { fullW -> if (leftHanded) -fullW / 2 else fullW / 2 }
        }
        val panelContainerModifier = when {
            layout.useBottomSheetInspector -> Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 10.dp, end = 10.dp, bottom = 70.dp)
                .fillMaxWidth()
                .heightIn(max = (layout.heightDp * 0.56f).coerceIn(280f, 460f).dp)

            layout.isPhoneLandscape -> Modifier
                .align(panelAlign)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    start = 10.dp,
                    end = 10.dp,
                    top = 56.dp,
                    bottom = if (state.isFrameStripVisible) 66.dp else 8.dp
                )
                .width((layout.widthDp * 0.42f).coerceIn(264f, 320f).dp)

            else -> Modifier
                .align(panelAlign)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = 76.dp,
                    bottom = if (state.isFrameStripVisible) 84.dp else 16.dp
                )
        }
        val panelCloseCallback: (() -> Unit)? = if (layout.isPhone) {
            { viewModel.closePanels() }
        } else {
            null
        }

        AnimatedVisibility(
            visible = state.openPanel != InspectorPanel.NONE,
            enter = panelEnter,
            exit = panelExit,
            modifier = panelContainerModifier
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
                    onStabilizationChange = { viewModel.updateStabilization(it) },
                    onClose = panelCloseCallback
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
                    onRemoveLayerImage = { viewModel.removeActiveLayerImage() },
                    onClose = panelCloseCallback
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
                    onLoopDurationChange = { viewModel.setLoopDuration(it) },
                    onClose = panelCloseCallback
                )

                InspectorPanel.COLOR -> ColorPanel(
                    activeColorArgb = state.activeColorArgb,
                    canvasBackgroundColor = state.document.backgroundColor,
                    transparentBackground = state.document.transparentBackground,
                    recentColors = state.recentColors,
                    onSelectColor = { argb, rec -> viewModel.selectColor(argb, rec) },
                    onSelectCanvasBackground = { colorArgb, transparent, recUndo ->
                        viewModel.setCanvasBackground(colorArgb, transparent, recUndo)
                    },
                    onClose = panelCloseCallback
                )

                InspectorPanel.NONE -> Unit
            }
        }

        // 8. Animated Radial Quick Menu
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
            onOpenStylusGuide = {
                viewModel.setShowSPenSettings(false)
                viewModel.setShowStylusGuideDialog(true)
            },
            onDismiss = { viewModel.setShowSPenSettings(false) }
        )
    }

    if (state.showStylusGuideDialog) {
        StylusBrandGuideDialog(
            onDismiss = { viewModel.setShowStylusGuideDialog(false) }
        )
    }

    if (state.showCollabDialog) {
        CollabDialog(
            collabState = state.collabState,
            defaultDisplayName = state.spenSettings.collabDisplayName,
            defaultRoomName = state.document.name,
            onStartInternetHost = { name, room, maxP, pin ->
                viewModel.startInternetCollabHost(name, room, maxP, pin)
            },
            onJoinInternetRoom = { name, code, pin ->
                viewModel.joinInternetCollabRoom(name, code, pin)
            },
            onStartLanHost = { name, room, maxP, port, pin ->
                viewModel.startCollabHost(name, room, maxP, port, pin)
            },
            onJoinLanRoom = { name, host, port, pin ->
                viewModel.joinCollabRoom(name, host, port, pin)
            },
            onUpdateMaxParticipants = { viewModel.updateCollabMaxParticipants(it) },
            onLeaveOrStop = { viewModel.leaveOrStopCollab() },
            onDismiss = { viewModel.setShowCollabDialog(false) }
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

    if (showPublishCommunityDialog) {
        PublishCommunityDialog(
            document = state.document,
            settings = state.spenSettings,
            onUpdateSettings = { viewModel.updateSPenSettings(it) },
            onExportMedia = { asGif, includeProj ->
                viewModel.exportBytesForCommunity(asGif, includeProj)
            },
            onDismiss = { showPublishCommunityDialog = false }
        )
    }
}

@Composable
private fun PhoneBottomToolDock(
    activeTool: ActiveTool,
    openPanel: InspectorPanel,
    activeColorArgb: Int,
    layerCount: Int,
    hasActiveLayerMotion: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onBrushClick: () -> Unit,
    onEraserClick: () -> Unit,
    onEyedropperClick: () -> Unit,
    onColorClick: () -> Unit,
    onLayersClick: () -> Unit,
    onMotionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioSurfaceButton(
                onClick = onUndo,
                enabled = canUndo,
                icon = Icons.AutoMirrored.Outlined.Undo,
                height = 38.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.width(36.dp)
            )
            StudioSurfaceButton(
                onClick = onRedo,
                enabled = canRedo,
                icon = Icons.AutoMirrored.Outlined.Redo,
                height = 38.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.width(36.dp)
            )
            StudioSurfaceButton(
                onClick = onBrushClick,
                selected = activeTool == ActiveTool.BRUSH || openPanel == InspectorPanel.BRUSHES,
                icon = Icons.Outlined.Brush,
                height = 38.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.width(36.dp)
            )
            StudioSurfaceButton(
                onClick = onEraserClick,
                selected = activeTool == ActiveTool.ERASER,
                icon = Icons.Outlined.AutoFixHigh,
                height = 38.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.width(36.dp)
            )
            StudioSurfaceButton(
                onClick = onEyedropperClick,
                selected = activeTool == ActiveTool.EYEDROPPER,
                icon = Icons.Outlined.Colorize,
                height = 38.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.width(36.dp)
            )
            Box(
                modifier = Modifier
                    .size(38.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(activeColorArgb))
                        .then(
                            if (openPanel == InspectorPanel.COLOR) {
                                Modifier.border(2.5.dp, cs.primary, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable(onClick = onColorClick)
                )
            }
            Box(modifier = Modifier.size(width = 38.dp, height = 38.dp)) {
                StudioSurfaceButton(
                    onClick = onLayersClick,
                    selected = openPanel == InspectorPanel.LAYERS,
                    icon = Icons.Outlined.Layers,
                    height = 38.dp,
                    contentPaddingHorizontal = 0.dp,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .background(cs.primary)
                        .padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = "$layerCount",
                        color = cs.onPrimary,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            StudioSurfaceButton(
                onClick = onMotionClick,
                selected = openPanel == InspectorPanel.MOTION,
                accent = if (hasActiveLayerMotion) cs.tertiary else null,
                icon = Icons.Outlined.Animation,
                height = 38.dp,
                contentPaddingHorizontal = 0.dp,
                modifier = Modifier.width(36.dp)
            )
        }
    }
}

@Composable
private fun StudioVerticalRail(
    layoutMode: StudioLayoutMode,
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
    val railWidth = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 40.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 42.dp
        StudioLayoutMode.TABLET -> 54.dp
    }
    val padV = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 8.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 6.dp
        StudioLayoutMode.TABLET -> 12.dp
    }
    val padH = if (layoutMode == StudioLayoutMode.TABLET) 7.dp else 6.dp
    val spacing = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 6.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 4.dp
        StudioLayoutMode.TABLET -> 10.dp
    }
    val sliderWidth = if (layoutMode == StudioLayoutMode.TABLET) 28.dp else 24.dp
    val sizeSliderHeight = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 92.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 66.dp
        StudioLayoutMode.TABLET -> 124.dp
    }
    val opacitySliderHeight = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 72.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 54.dp
        StudioLayoutMode.TABLET -> 98.dp
    }
    val btnHeight = when (layoutMode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 30.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 28.dp
        StudioLayoutMode.TABLET -> 36.dp
    }
    val showUndoRedo = layoutMode != StudioLayoutMode.PHONE_PORTRAIT

    Surface(
        modifier = modifier.width(railWidth),
        shape = RoundedCornerShape(if (layoutMode == StudioLayoutMode.TABLET) 24.dp else 20.dp),
        color = cs.surfaceContainerLow.copy(alpha = 0.88f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = padV, horizontal = padH),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            Text(
                text = "${size.roundToInt()}",
                style = TabularLabelStyle.copy(
                    fontSize = if (layoutMode == StudioLayoutMode.TABLET) 11.sp else 10.sp,
                    color = cs.onSurface
                )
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
                    .width(sliderWidth)
                    .height(sizeSliderHeight)
            )

            if (layoutMode == StudioLayoutMode.TABLET) {
                Spacer(modifier = Modifier.height(2.dp))
            }

            Text(
                text = "${(opacity * 100).roundToInt()}%",
                style = TabularLabelStyle.copy(
                    fontSize = if (layoutMode == StudioLayoutMode.TABLET) 10.sp else 9.sp,
                    color = cs.onSurfaceVariant
                )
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
                    .width(sliderWidth)
                    .height(opacitySliderHeight)
            )

            if (layoutMode == StudioLayoutMode.TABLET) {
                Spacer(modifier = Modifier.height(2.dp))
            }

            if (showUndoRedo) {
                StudioSurfaceButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    height = btnHeight,
                    contentPaddingHorizontal = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                StudioSurfaceButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    icon = Icons.AutoMirrored.Outlined.Redo,
                    height = btnHeight,
                    contentPaddingHorizontal = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            StudioSurfaceButton(
                onClick = onOpenRadialMenu,
                icon = Icons.Outlined.RadioButtonChecked,
                height = btnHeight,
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
