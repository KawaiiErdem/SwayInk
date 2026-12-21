package com.swayink.studio.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.collab.CollabSessionSnapshot
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.StrokeSmoother
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.i18n.LocalStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Rect as SkiaRect
import java.awt.FileDialog
import java.awt.Frame
import java.awt.MouseInfo
import java.awt.event.MouseEvent
import java.io.File
import javax.swing.SwingUtilities
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun DesktopEditorScreen(
    controller: DesktopStudioController,
    editorState: DesktopEditorUiState,
    settings: SPenSettings,
    collabState: CollabSessionSnapshot,
    exportState: DesktopExportState,
    isSpaceHeld: Boolean,
    onModalDialogChanged: (Boolean) -> Unit
) {
    val doc = editorState.document ?: return
    val cs = MaterialTheme.colorScheme
    val sem = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    val coroutineScope = rememberCoroutineScope()
    val uiRenderer = remember(controller.imageCache) { DesktopSceneRenderer(controller.imageCache) }
    DisposableEffect(uiRenderer, doc.id) {
        onDispose { uiRenderer.clearLayerCache() }
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showCollabDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showPublishCommunityDialog by remember { mutableStateOf(false) }

    LaunchedEffect(
        showRenameDialog,
        showExportDialog,
        showCollabDialog,
        showThemeDialog,
        showLanguageDialog,
        showPublishCommunityDialog
    ) {
        onModalDialogChanged(
            showRenameDialog || showExportDialog || showCollabDialog || showThemeDialog || showLanguageDialog || showPublishCommunityDialog
        )
    }

    var viewportSize by remember { mutableStateOf(IntSize(1024, 720)) }
    var zoom by remember { mutableStateOf(0.72f) }
    var panX by remember { mutableStateOf(80f) }
    var panY by remember { mutableStateOf(60f) }

    LaunchedEffect(doc.id, editorState.viewportFitCounter, viewportSize) {
        if (viewportSize.width > 0 && viewportSize.height > 0) {
            val margin = 72f
            val availW = (viewportSize.width - margin * 2f).coerceAtLeast(100f)
            val availH = (viewportSize.height - margin * 2f).coerceAtLeast(100f)
            val fit = minOf(availW / doc.canvasWidth.toFloat(), availH / doc.canvasHeight.toFloat(), 2.0f)
            zoom = fit.coerceIn(0.15f, 4f)
            panX = (viewportSize.width - doc.canvasWidth * zoom) * 0.5f
            panY = (viewportSize.height - doc.canvasHeight * zoom) * 0.5f
        }
    }

    val playbackClockState = remember { mutableStateOf(0f) }
    LaunchedEffect(doc.id, editorState.isPlaying, doc.loopDurationSec, doc.frames.size) {
        if (!editorState.isPlaying) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastNanos = now
            val loop = doc.loopDurationSec.coerceAtLeast(0.5f)
            playbackClockState.value = (playbackClockState.value + dt) % loop
        }
    }

    val currentRenderTimeProvider: () -> Float = {
        if (editorState.isPlaying) playbackClockState.value else 0f
    }

    val activeLayer = doc.activeLayer()
    val deskBg = if (sem.isDark) Color(0xFF0E0F12) else Color(0xFFE4E0D8)

    Column(modifier = Modifier.fillMaxSize().background(deskBg)) {
        // Top Toolbar
        Surface(
            color = cs.surfaceContainerLow,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { controller.closeProjectAndReturnToGallery() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = s.backToGallery, tint = cs.onSurface)
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showRenameDialog = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = doc.name,
                            color = cs.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when (editorState.saveStatus) {
                                        DesktopSaveStatus.SAVED -> sem.success
                                        DesktopSaveStatus.SAVING -> cs.primary
                                        DesktopSaveStatus.DIRTY -> sem.warning
                                    }
                                )
                        )
                    }
                    Text(
                        text = "${doc.canvasWidth}×${doc.canvasHeight} • ${(zoom * 100f).roundToInt()}%",
                        style = TabularLabelStyle.copy(fontSize = 11.sp)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                StudioSurfaceButton(
                    onClick = { controller.requestFitToScreen() },
                    icon = Icons.Outlined.CenterFocusStrong,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.togglePlayback() },
                    selected = editorState.isPlaying,
                    accent = sem.success,
                    icon = if (editorState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    label = if (editorState.isPlaying) s.liveLabel else s.pausedLabel,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = {
                        if (editorState.activeTool == DesktopActiveTool.BRUSH) {
                            controller.togglePanel(DesktopEditorPanel.BRUSHES)
                        } else {
                            controller.activateBrushTool()
                        }
                    },
                    selected = editorState.activeTool == DesktopActiveTool.BRUSH,
                    icon = Icons.Outlined.Brush,
                    label = s.brushName(editorState.lastDrawBrush),
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.activateEraserTool() },
                    selected = editorState.activeTool == DesktopActiveTool.ERASER,
                    icon = Icons.Outlined.AutoFixHigh,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.activateEyedropperTool() },
                    selected = editorState.activeTool == DesktopActiveTool.EYEDROPPER,
                    icon = Icons.Outlined.Colorize,
                    height = 36.dp
                )

                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { controller.togglePanel(DesktopEditorPanel.COLOR) },
                    shape = CircleShape,
                    color = cs.surfaceContainerHigh
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(editorState.activeColorArgb))
                        )
                    }
                }

                StudioSurfaceButton(
                    onClick = {
                        coroutineScope.launch {
                            val chosen = pickDesktopImageFile(s.addPhotoBtn)
                            if (chosen != null) {
                                controller.importPhotoLayer(chosen)
                            }
                        }
                    },
                    icon = Icons.Outlined.AddPhotoAlternate,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.togglePanel(DesktopEditorPanel.LAYERS) },
                    selected = editorState.openPanel == DesktopEditorPanel.LAYERS,
                    icon = Icons.Outlined.Layers,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.togglePanel(DesktopEditorPanel.MOTION) },
                    selected = editorState.openPanel == DesktopEditorPanel.MOTION,
                    accent = cs.tertiary,
                    icon = Icons.Outlined.Animation,
                    label = s.motionButton,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { showCollabDialog = true },
                    selected = collabState.isActive,
                    accent = cs.primary,
                    icon = Icons.Outlined.Groups,
                    label = if (collabState.isActive) "${collabState.peers.size}/${collabState.maxParticipants}" else s.collab.button,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.toggleFrameStrip() },
                    selected = editorState.showFrameStrip,
                    icon = Icons.Outlined.ViewWeek,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { controller.toggleGrid() },
                    selected = editorState.showGrid,
                    icon = Icons.Outlined.GridOn,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { showThemeDialog = true },
                    icon = Icons.Outlined.Palette,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { showLanguageDialog = true },
                    icon = Icons.Outlined.Language,
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { showPublishCommunityDialog = true },
                    icon = Icons.Outlined.CloudUpload,
                    label = "Paylaş",
                    height = 36.dp
                )

                StudioSurfaceButton(
                    onClick = { showExportDialog = true },
                    selected = true,
                    accent = cs.primary,
                    icon = Icons.Outlined.Download,
                    label = s.exportButton,
                    height = 36.dp
                )
            }
        }

        // Main Workspace
        val latestTimeProvider by rememberUpdatedState(currentRenderTimeProvider)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
        ) {
            DesktopCanvasLayer(
                controller = controller,
                doc = doc,
                editorState = editorState,
                uiRenderer = uiRenderer,
                playbackClockState = playbackClockState,
                isSpaceHeld = isSpaceHeld,
                zoom = zoom,
                panX = panX,
                panY = panY,
                onViewportTransform = { z, px, py ->
                    zoom = z
                    panX = px
                    panY = py
                },
                onViewportSizeChanged = { viewportSize = it },
                currentRenderTimeProvider = latestTimeProvider
            )

            // Left Compact Floating Rail
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp),
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainerLow.copy(alpha = 0.94f),
                tonalElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { controller.undo() },
                        enabled = editorState.canUndo || collabState.isActive,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = null,
                            tint = if (editorState.canUndo || collabState.isActive) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                    IconButton(
                        onClick = { controller.redo() },
                        enabled = editorState.canRedo && !collabState.isActive,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Redo,
                            contentDescription = null,
                            tint = if (editorState.canRedo && !collabState.isActive) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${editorState.brushSize.roundToInt()}px",
                        style = TabularLabelStyle.copy(fontSize = 11.sp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Surface(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { controller.nudgeBrushSize(-3f) },
                            color = cs.surfaceContainerHigh,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("-", color = cs.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { controller.nudgeBrushSize(3f) },
                            color = cs.surfaceContainerHigh,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("+", color = cs.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text(
                        text = "${(editorState.brushOpacity * 100f).roundToInt()}%",
                        style = TabularLabelStyle.copy(fontSize = 11.sp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Surface(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { controller.setBrushOpacity(editorState.brushOpacity - 0.1f) },
                            color = cs.surfaceContainerHigh,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("-", color = cs.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { controller.setBrushOpacity(editorState.brushOpacity + 0.1f) },
                            color = cs.surfaceContainerHigh,
                            shape = CircleShape
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("+", color = cs.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Right Slide-over Panel
            androidx.compose.animation.AnimatedVisibility(
                visible = editorState.openPanel != DesktopEditorPanel.NONE,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .width(330.dp)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(24.dp),
                    color = cs.surfaceContainerLow,
                    tonalElevation = 5.dp
                ) {
                    when (editorState.openPanel) {
                        DesktopEditorPanel.BRUSHES -> DesktopBrushPanel(
                            selectedBrush = editorState.selectedBrush,
                            brushSize = editorState.brushSize,
                            brushOpacity = editorState.brushOpacity,
                            wiggleIntensity = editorState.wiggleIntensity,
                            animSpeed = editorState.animSpeed,
                            stabilization = editorState.stabilization,
                            activeColorArgb = editorState.activeColorArgb,
                            onSelectBrush = { controller.selectBrush(it) },
                            onSizeChange = { controller.setBrushSize(it) },
                            onOpacityChange = { controller.setBrushOpacity(it) },
                            onWiggleChange = { controller.setWiggleIntensity(it) },
                            onSpeedChange = { controller.setAnimSpeed(it) },
                            onStabilizationChange = { controller.setStabilization(it) },
                            onClose = { controller.closePanel() }
                        )

                        DesktopEditorPanel.COLOR -> DesktopColorPanel(
                            activeColorArgb = editorState.activeColorArgb,
                            recentColors = editorState.recentColors,
                            backgroundColorArgb = doc.backgroundColor,
                            transparentBackground = doc.transparentBackground,
                            onSelectColor = { controller.setActiveColor(it) },
                            onSetBackground = { bg, trans -> controller.setCanvasBackground(bg, trans) },
                            onClose = { controller.closePanel() }
                        )

                        DesktopEditorPanel.LAYERS -> DesktopLayersPanel(
                            layers = doc.currentFrame().layers,
                            activeLayerId = doc.activeLayerId,
                            onSelectLayer = { controller.selectLayer(it) },
                            onAddLayer = { controller.addLayer() },
                            onPickPhoto = {
                                coroutineScope.launch {
                                    val chosen = pickDesktopImageFile(s.addPhotoBtn)
                                    if (chosen != null) {
                                        controller.importPhotoLayer(chosen)
                                    }
                                }
                            },
                            onDuplicateLayer = { controller.duplicateLayer(it) },
                            onDeleteLayer = { controller.deleteLayer(it) },
                            onToggleVisibility = { controller.toggleLayerVisibility(it) },
                            onToggleLock = { controller.toggleLayerLock(it) },
                            onSetOpacity = { id, op -> controller.setLayerOpacity(id, op) },
                            onSetBlendMode = { id, m -> controller.setLayerBlendMode(id, m) },
                            onRenameLayer = { id, name -> controller.renameLayer(id, name) },
                            onMoveLayer = { id, delta -> controller.moveLayer(id, delta) },
                            onUpdateLayerImage = { id, tr -> controller.updateLayerImage(id, tr) },
                            onRemoveLayerImage = { controller.removeLayerImage(it) },
                            onClose = { controller.closePanel() }
                        )

                        DesktopEditorPanel.MOTION -> DesktopMotionPanel(
                            activeLayer = activeLayer,
                            loopDurationSec = doc.loopDurationSec,
                            isPlaying = editorState.isPlaying,
                            isEditingPivot = editorState.isEditingPivot,
                            onTogglePlayback = { controller.togglePlayback() },
                            onToggleEditingPivot = { controller.toggleEditingPivot() },
                            onUpdateMotion = { controller.updateActiveLayerMotionLive(it) },
                            onAddEffect = { controller.addMotionEffect(it) },
                            onRemoveEffect = { controller.removeMotionEffect(it) },
                            onUpdateEffect = { id, tr -> controller.updateMotionEffect(id, tr) },
                            onSetLoopDuration = { controller.setLoopDuration(it) },
                            onClose = { controller.closePanel() }
                        )

                        DesktopEditorPanel.NONE -> Unit
                    }
                }
            }

            // Pivot banner
            if (editorState.isEditingPivot) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = cs.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(s.pivotDragHint, color = cs.onTertiaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        TextButton(onClick = { controller.toggleEditingPivot() }) {
                            Text(s.done)
                        }
                    }
                }
            }
        }

        if (editorState.showFrameStrip) {
            DesktopFrameStripBar(
                frames = doc.frames,
                activeFrameIndex = doc.activeFrameIndex,
                onionSkinEnabled = doc.onionSkinEnabled,
                isPlaying = editorState.isPlaying,
                onSelectFrame = { controller.selectFrame(it) },
                onAddFrame = { controller.addFrame() },
                onDuplicateFrame = { controller.duplicateFrame(it) },
                onDeleteFrame = { controller.deleteFrame(it) },
                onToggleOnionSkin = { controller.toggleOnionSkin() },
                onTogglePlayback = { controller.togglePlayback() }
            )
        }

        // Subtle shortcut status bar
        Surface(color = cs.surfaceContainerLow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.desktopShortcutsHint,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.sp
                )
                if (collabState.isActive) {
                    Text(
                        text = "${collabState.roomName} • ${s.collab.participantsFmt(collabState.peers.size, collabState.maxParticipants)}",
                        color = cs.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        var nameInput by remember(doc.id) { mutableStateOf(doc.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = cs.surfaceContainerHigh,
            title = { Text(s.editNameTitle, color = cs.onSurface) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text(s.drawingNameLabel) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    controller.renameCurrentProject(nameInput)
                    showRenameDialog = false
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (showCollabDialog) {
        DesktopCollabDialog(
            collabState = collabState,
            defaultDisplayName = settings.collabDisplayName,
            onStartLanDiscovery = { controller.startLanDiscovery() },
            onStopLanDiscovery = { controller.stopLanDiscovery() },
            onHostInternetRoom = { name, maxP, pin, isPublic -> controller.hostInternetCollabRoom(name, maxP, pin, isPublic) },
            onJoinInternetRoom = { code, name, pin -> controller.joinInternetCollabRoom(code, name, pin) },
            onHostLanRoom = { name, maxP, pin -> controller.hostCollabRoom(name, maxP, pin) },
            onJoinLanRoom = { host, port, name, pin -> controller.joinCollabRoom(host, port, name, pin) },
            onUpdateMaxParticipants = { controller.updateCollabMaxParticipants(it) },
            onLeaveRoom = { controller.stopCollabSession() },
            onClearError = { controller.clearCollabError() },
            onDismiss = { showCollabDialog = false }
        )
    }

    if (showExportDialog) {
        DesktopExportDialog(
            document = doc,
            exportState = exportState,
            onRequestExport = { cfg ->
                coroutineScope.launch {
                    val safeName = doc.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "swayink" }
                    val defaultFileName = "$safeName.${cfg.format.extension}"
                    val target = saveDesktopExportFile(s.exportTitle, defaultFileName, cfg.format.extension)
                    if (target != null) {
                        controller.startExport(cfg, target, currentRenderTimeProvider())
                    }
                }
            },
            onReset = { controller.resetExportState() },
            onDismiss = { showExportDialog = false }
        )
    }

    if (showThemeDialog) {
        DesktopThemePickerDialog(
            currentPreset = settings.themePreset,
            darkTheme = settings.darkTheme,
            onSelectTheme = { preset, dark -> controller.setTheme(preset, dark) },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showLanguageDialog) {
        DesktopLanguagePickerDialog(
            currentLanguage = settings.language,
            onSelectLanguage = { controller.setLanguage(it) },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showPublishCommunityDialog) {
        DesktopPublishCommunityDialog(
            controller = controller,
            document = doc,
            settings = settings,
            currentTimeSec = currentRenderTimeProvider(),
            onDismiss = { showPublishCommunityDialog = false }
        )
    }
}

private suspend fun pickDesktopImageFile(title: String): File? = withContext(Dispatchers.IO) {
    var result: File? = null
    runCatching {
        SwingUtilities.invokeAndWait {
            val fd = FileDialog(null as Frame?, title, FileDialog.LOAD)
            fd.setFilenameFilter { _, name ->
                val low = name.lowercase()
                low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".webp") || low.endsWith(".bmp")
            }
            fd.isVisible = true
            val dir = fd.directory
            val file = fd.file
            if (dir != null && file != null) {
                result = File(dir, file)
            }
            fd.dispose()
        }
    }
    result
}

private suspend fun saveDesktopExportFile(
    title: String,
    defaultFileName: String,
    extension: String
): File? = withContext(Dispatchers.IO) {
    var result: File? = null
    runCatching {
        SwingUtilities.invokeAndWait {
            val fd = FileDialog(null as Frame?, title, FileDialog.SAVE)
            fd.file = defaultFileName
            fd.isVisible = true
            val dir = fd.directory
            val file = fd.file
            if (dir != null && file != null) {
                val finalName = if (file.lowercase().endsWith(".$extension")) file else "$file.$extension"
                result = File(dir, finalName)
            }
            fd.dispose()
        }
    }
    result
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DesktopCanvasLayer(
    controller: DesktopStudioController,
    doc: com.swayink.studio.core.engine.ProjectDocument,
    editorState: DesktopEditorUiState,
    uiRenderer: DesktopSceneRenderer,
    playbackClockState: androidx.compose.runtime.State<Float>,
    isSpaceHeld: Boolean,
    zoom: Float,
    panX: Float,
    panY: Float,
    onViewportTransform: (zoom: Float, panX: Float, panY: Float) -> Unit,
    onViewportSizeChanged: (IntSize) -> Unit,
    currentRenderTimeProvider: () -> Float
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    val coroutineScope = rememberCoroutineScope()
    val activeLayer = doc.activeLayer()

    var liveStroke by remember { mutableStateOf<Stroke?>(null) }
    var liveStrokeLayerId by remember { mutableStateOf<String?>(null) }
    var hoverScreenPos by remember { mutableStateOf<Offset?>(null) }

    val latestEditorState by rememberUpdatedState(editorState)
    val latestSpaceHeld by rememberUpdatedState(isSpaceHeld)
    val latestTimeProvider by rememberUpdatedState(currentRenderTimeProvider)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPanX by rememberUpdatedState(panX)
    val latestPanY by rememberUpdatedState(panY)
    val latestOnTransform by rememberUpdatedState(onViewportTransform)
    val latestDensity by rememberUpdatedState(density)

    LaunchedEffect(editorState.assetRevision) {
        uiRenderer.clearLayerCache()
    }

    DisposableEffect(doc.id) {
        onDispose {
            DesktopRawPointerCapture.endCapture()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { onViewportSizeChanged(it) }
            .pointerInput(doc.id) {
                var isPanning = false
                var isDrawing = false
                var lastPanPos = Offset.Zero
                var lastPoint: StrokePoint? = null
                var prevPointTimeMs = System.currentTimeMillis()
                var activeDraftStroke: Stroke? = null
                var activeDraftLayerId: String? = null
                var pressLocalPx = Offset.Zero
                var pressScreenX = 0
                var pressScreenY = 0
                var hasScreenAnchor = false
                var lastRawEventWhenMs = 0L
                var lastMoveHandledMs = 0L
                var lastPolledScreenX = Int.MIN_VALUE
                var lastPolledScreenY = Int.MIN_VALUE
                var touchFallbackPollJob: Job? = null

                fun appendSampleAtLocalPos(localPos: Offset, pressure: Float, sampleTimeMs: Long) {
                    val curEditor = latestEditorState
                    val draft = activeDraftStroke ?: return
                    val layerId = activeDraftLayerId ?: return
                    val cx = (localPos.x - latestPanX) / latestZoom
                    val cy = (localPos.y - latestPanY) / latestZoom
                    val dt = (sampleTimeMs - prevPointTimeMs).toInt().coerceIn(1, 200)
                    val raw = StrokePoint(x = cx, y = cy, pressure = pressure, dtMs = dt)
                    val smoothed = StrokeSmoother.stabilizePoint(
                        previous = lastPoint,
                        raw = raw,
                        stabilization = curEditor.stabilization
                    )
                    if (StrokeSmoother.shouldAppendPoint(lastPoint, smoothed, minDistancePx = 1.4f)) {
                        prevPointTimeMs = sampleTimeMs
                        lastPoint = smoothed
                        val updated = draft.copy(points = draft.points + smoothed)
                        activeDraftStroke = updated
                        liveStroke = updated
                        controller.sendLiveStrokeUpdate(layerId, updated, cx, cy, isFinished = false)
                    }
                }

                fun finishActiveStroke() {
                    touchFallbackPollJob?.cancel()
                    touchFallbackPollJob = null
                    DesktopRawPointerCapture.endCapture()
                    val draft = activeDraftStroke
                    val layerId = activeDraftLayerId
                    isDrawing = false
                    hasScreenAnchor = false
                    activeDraftStroke = null
                    activeDraftLayerId = null
                    liveStroke = null
                    liveStrokeLayerId = null
                    lastPoint = null
                    if (draft != null && layerId != null) {
                        controller.commitLocalStroke(draft, layerId)
                    }
                }

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        val pos = change.position
                        val curEditor = latestEditorState
                        val awtEvent = event.awtEventOrNull

                        when (event.type) {
                            PointerEventType.Scroll -> {
                                val deltaY = change.scrollDelta.y
                                if (deltaY != 0f) {
                                    val factor = if (deltaY < 0f) 1.12f else 1f / 1.12f
                                    val oldZoom = latestZoom
                                    val newZoom = (oldZoom * factor).coerceIn(0.15f, 12f)
                                    val newPanX = pos.x - (pos.x - latestPanX) * (newZoom / oldZoom)
                                    val newPanY = pos.y - (pos.y - latestPanY) * (newZoom / oldZoom)
                                    latestOnTransform(newZoom, newPanX, newPanY)
                                    change.consume()
                                }
                            }

                            PointerEventType.Press -> {
                                hoverScreenPos = pos
                                if (isDrawing) {
                                    finishActiveStroke()
                                }
                                if (latestSpaceHeld || event.buttons.isTertiaryPressed || event.buttons.isSecondaryPressed) {
                                    isPanning = true
                                    lastPanPos = pos
                                    change.consume()
                                } else {
                                    val cx = (pos.x - latestPanX) / latestZoom
                                    val cy = (pos.y - latestPanY) / latestZoom
                                    if (curEditor.isEditingPivot) {
                                        controller.setCustomPivot(cx, cy)
                                        change.consume()
                                    } else if (curEditor.activeTool == DesktopActiveTool.EYEDROPPER) {
                                        controller.sampleColorAt(cx, cy, latestTimeProvider())
                                        change.consume()
                                    } else {
                                        val template = controller.buildStrokeTemplate()
                                        val targetLayer = curEditor.document?.activeLayer()
                                        if (template != null && targetLayer != null) {
                                            val rawPressure = if (change.type == PointerType.Stylus && change.pressure > 0f) {
                                                change.pressure.coerceIn(0.05f, 1f)
                                            } else {
                                                0.75f
                                            }
                                            val nowMs = System.currentTimeMillis()
                                            val p0 = StrokePoint(
                                                x = cx,
                                                y = cy,
                                                pressure = rawPressure,
                                                dtMs = 0
                                            )
                                            isDrawing = true
                                            lastPoint = p0
                                            prevPointTimeMs = nowMs
                                            lastMoveHandledMs = nowMs
                                            pressLocalPx = pos
                                            val screenPt = awtEvent?.let { java.awt.Point(it.xOnScreen, it.yOnScreen) }
                                                ?: runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                                            if (screenPt != null) {
                                                pressScreenX = screenPt.x
                                                pressScreenY = screenPt.y
                                                lastPolledScreenX = screenPt.x
                                                lastPolledScreenY = screenPt.y
                                                hasScreenAnchor = true
                                            } else {
                                                hasScreenAnchor = false
                                            }
                                            lastRawEventWhenMs = awtEvent?.getWhen() ?: nowMs
                                            DesktopRawPointerCapture.beginCapture()

                                            activeDraftStroke = template.copy(points = listOf(p0))
                                            activeDraftLayerId = targetLayer.id
                                            liveStroke = activeDraftStroke
                                            liveStrokeLayerId = activeDraftLayerId
                                            controller.sendLiveStrokeUpdate(
                                                targetLayer.id,
                                                activeDraftStroke,
                                                cx,
                                                cy,
                                                isFinished = false,
                                                force = true
                                            )
                                            touchFallbackPollJob?.cancel()
                                            touchFallbackPollJob = coroutineScope.launch(Dispatchers.Main.immediate) {
                                                while (isActive && isDrawing) {
                                                    delay(12L)
                                                    val pollNow = System.currentTimeMillis()
                                                    if (isDrawing && hasScreenAnchor && pollNow - lastMoveHandledMs >= 22L) {
                                                        val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                                                        if (pt != null && (pt.x != lastPolledScreenX || pt.y != lastPolledScreenY)) {
                                                            lastPolledScreenX = pt.x
                                                            lastPolledScreenY = pt.y
                                                            val d = latestDensity
                                                            val localPos = Offset(
                                                                pressLocalPx.x + (pt.x - pressScreenX) * d,
                                                                pressLocalPx.y + (pt.y - pressScreenY) * d
                                                            )
                                                            hoverScreenPos = localPos
                                                            appendSampleAtLocalPos(localPos, 0.75f, pollNow)
                                                        }
                                                    }
                                                }
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                            }

                            PointerEventType.Move -> {
                                hoverScreenPos = pos
                                val nowMs = System.currentTimeMillis()
                                lastMoveHandledMs = nowMs
                                val cx = (pos.x - latestPanX) / latestZoom
                                val cy = (pos.y - latestPanY) / latestZoom

                                if (isPanning) {
                                    latestOnTransform(
                                        latestZoom,
                                        latestPanX + (pos.x - lastPanPos.x),
                                        latestPanY + (pos.y - lastPanPos.y)
                                    )
                                    lastPanPos = pos
                                    change.consume()
                                } else if (isDrawing && activeDraftStroke != null && activeDraftLayerId != null) {
                                    if (curEditor.isEditingPivot) {
                                        controller.setCustomPivot(cx, cy)
                                    } else {
                                        val rawPressure = if (change.type == PointerType.Stylus && change.pressure > 0f) {
                                            change.pressure.coerceIn(0.05f, 1f)
                                        } else {
                                            0.75f
                                        }
                                        val rawSamples = DesktopRawPointerCapture.drainSamplesSince(lastRawEventWhenMs)
                                        if (rawSamples.isNotEmpty() && hasScreenAnchor) {
                                            val d = latestDensity
                                            for (sample in rawSamples) {
                                                if (sample.eventId == MouseEvent.MOUSE_DRAGGED || sample.eventId == MouseEvent.MOUSE_MOVED) {
                                                    val samplePos = Offset(
                                                        pressLocalPx.x + (sample.xOnScreen - pressScreenX) * d,
                                                        pressLocalPx.y + (sample.yOnScreen - pressScreenY) * d
                                                    )
                                                    appendSampleAtLocalPos(samplePos, rawPressure, sample.whenMs.coerceAtLeast(prevPointTimeMs + 1L))
                                                    if (sample.whenMs > lastRawEventWhenMs) {
                                                        lastRawEventWhenMs = sample.whenMs
                                                    }
                                                }
                                            }
                                        } else if (change.historical.isNotEmpty()) {
                                            for (hist in change.historical) {
                                                appendSampleAtLocalPos(hist.position, rawPressure, hist.uptimeMillis.coerceAtLeast(prevPointTimeMs + 1L))
                                            }
                                        }
                                        appendSampleAtLocalPos(pos, rawPressure, nowMs)
                                        if (awtEvent != null) {
                                            pressLocalPx = pos
                                            pressScreenX = awtEvent.xOnScreen
                                            pressScreenY = awtEvent.yOnScreen
                                            lastPolledScreenX = awtEvent.xOnScreen
                                            lastPolledScreenY = awtEvent.yOnScreen
                                            hasScreenAnchor = true
                                            if (awtEvent.getWhen() > lastRawEventWhenMs) {
                                                lastRawEventWhenMs = awtEvent.getWhen()
                                            }
                                        }
                                    }
                                    change.consume()
                                } else {
                                    controller.sendLocalCursor(cx, cy, isDrawing = false)
                                }
                            }

                            PointerEventType.Enter -> {
                                if (isDrawing && !event.buttons.isPrimaryPressed && !change.pressed) {
                                    finishActiveStroke()
                                }
                            }

                            PointerEventType.Release -> {
                                if (isPanning && !event.buttons.isTertiaryPressed && !event.buttons.isSecondaryPressed && !event.buttons.isPrimaryPressed) {
                                    isPanning = false
                                }
                                if (isDrawing) {
                                    val rawSamples = DesktopRawPointerCapture.drainSamplesSince(lastRawEventWhenMs)
                                    if (rawSamples.isNotEmpty() && hasScreenAnchor) {
                                        val d = latestDensity
                                        for (sample in rawSamples) {
                                            val samplePos = Offset(
                                                pressLocalPx.x + (sample.xOnScreen - pressScreenX) * d,
                                                pressLocalPx.y + (sample.yOnScreen - pressScreenY) * d
                                            )
                                            appendSampleAtLocalPos(samplePos, 0.75f, sample.whenMs.coerceAtLeast(prevPointTimeMs + 1L))
                                        }
                                    }
                                    appendSampleAtLocalPos(pos, 0.75f, System.currentTimeMillis())
                                    finishActiveStroke()
                                    change.consume()
                                }
                            }

                            PointerEventType.Exit -> {
                                hoverScreenPos = null
                            }
                        }
                    }
                }
            }
    ) {
        DesktopCanvasDrawSurface(
            controller = controller,
            doc = doc,
            editorState = editorState,
            activeLayer = activeLayer,
            uiRenderer = uiRenderer,
            playbackClockState = playbackClockState,
            zoom = zoom,
            panX = panX,
            panY = panY,
            liveStroke = liveStroke,
            liveStrokeLayerId = liveStrokeLayerId,
            hoverScreenPos = hoverScreenPos
        )
    }
}

@Composable
private fun DesktopCanvasDrawSurface(
    controller: DesktopStudioController,
    doc: com.swayink.studio.core.engine.ProjectDocument,
    editorState: DesktopEditorUiState,
    activeLayer: com.swayink.studio.core.engine.DrawingLayer?,
    uiRenderer: DesktopSceneRenderer,
    playbackClockState: androidx.compose.runtime.State<Float>,
    zoom: Float,
    panX: Float,
    panY: Float,
    liveStroke: Stroke?,
    liveStrokeLayerId: String?,
    hoverScreenPos: Offset?
) {
    val cs = MaterialTheme.colorScheme
    val collabLive by controller.collabLiveState.collectAsState()
    val smoothedCursors = remember { HashMap<String, FloatArray>() }
    val remoteAnimTickState = remember { mutableStateOf(0) }

    LaunchedEffect(collabLive.remoteCursors.isNotEmpty() || collabLive.remoteLiveStrokes.isNotEmpty(), editorState.isPlaying) {
        if (!editorState.isPlaying && (collabLive.remoteCursors.isNotEmpty() || collabLive.remoteLiveStrokes.isNotEmpty())) {
            while (isActive) {
                withFrameNanos {
                    remoteAnimTickState.value = remoteAnimTickState.value + 1
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val _assetRev = editorState.assetRevision
            val _remoteTick = remoteAnimTickState.value
            val activeRenderTimeSec = if (editorState.isPlaying) playbackClockState.value else 0f
            val activeFrameIndex = if (editorState.isPlaying && doc.frames.size > 1) {
                val loop = doc.loopDurationSec.coerceAtLeast(0.5f)
                ((activeRenderTimeSec / loop) * doc.frames.size).toInt().coerceIn(0, doc.frames.lastIndex)
            } else {
                doc.activeFrameIndex.coerceIn(0, doc.frames.lastIndex)
            }
            drawIntoCanvas { canvas ->
                val skia = canvas.nativeCanvas
                skia.save()
                skia.translate(panX, panY)
                skia.scale(zoom, zoom)
                skia.clipRect(
                    SkiaRect.makeWH(doc.canvasWidth.toFloat(), doc.canvasHeight.toFloat())
                )
                uiRenderer.renderScene(
                    canvas = skia,
                    document = doc,
                    timeSec = activeRenderTimeSec,
                    options = DesktopSceneRenderOptions(
                        showDraftingCheckerboard = true,
                        showDraftingGrid = editorState.showGrid,
                        showOnionSkin = doc.onionSkinEnabled,
                        frameIndexOverride = activeFrameIndex,
                        liveStroke = liveStroke,
                        liveStrokeLayerId = liveStrokeLayerId,
                        remoteLiveStrokes = collabLive.remoteLiveStrokes
                    )
                )
                skia.restore()
            }

            if (editorState.isEditingPivot && activeLayer != null) {
                val (px, py) = MotionMath.resolvePivot(activeLayer, doc.canvasWidth, doc.canvasHeight)
                val sx = panX + px * zoom
                val sy = panY + py * zoom
                drawCircle(cs.tertiary, radius = 12.dp.toPx(), center = Offset(sx, sy), style = ComposeStroke(width = 2.5.dp.toPx()))
                drawLine(cs.tertiary, Offset(sx - 18.dp.toPx(), sy), Offset(sx + 18.dp.toPx(), sy), strokeWidth = 2.dp.toPx())
                drawLine(cs.tertiary, Offset(sx, sy - 18.dp.toPx()), Offset(sx, sy + 18.dp.toPx()), strokeWidth = 2.dp.toPx())
            }

            val hover = hoverScreenPos
            if (hover != null && editorState.activeTool != DesktopActiveTool.EYEDROPPER && !editorState.isEditingPivot) {
                val radius = (editorState.brushSize * 0.5f * zoom).coerceIn(2f, 200f)
                drawCircle(
                    color = cs.primary.copy(alpha = 0.65f),
                    radius = radius,
                    center = hover,
                    style = ComposeStroke(width = 1.4.dp.toPx())
                )
            }

            val activeIds = collabLive.remoteCursors.mapTo(HashSet()) { it.peerId }
            smoothedCursors.keys.removeIf { it !in activeIds }
            for (cursor in collabLive.remoteCursors) {
                val cur = smoothedCursors.getOrPut(cursor.peerId) {
                    floatArrayOf(cursor.canvasX, cursor.canvasY)
                }
                val dx = cursor.canvasX - cur[0]
                val dy = cursor.canvasY - cur[1]
                val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist > 240f || dist < 0.25f) {
                    cur[0] = cursor.canvasX
                    cur[1] = cursor.canvasY
                } else {
                    cur[0] = cur[0] + dx * 0.45f
                    cur[1] = cur[1] + dy * 0.45f
                }
                val sx = panX + cur[0] * zoom
                val sy = panY + cur[1] * zoom
                val r = ((cursor.brushSize * 0.5f * zoom)).coerceIn(5f, 48f)
                drawCircle(
                    color = Color(cursor.colorArgb),
                    radius = r,
                    center = Offset(sx, sy),
                    style = ComposeStroke(width = if (cursor.isDrawing) 2.5.dp.toPx() else 1.8.dp.toPx())
                )
            }
        }

        // Remote cursor name labels
        for (cursor in collabLive.remoteCursors) {
            val smoothed = smoothedCursors[cursor.peerId]
            val cx = smoothed?.get(0) ?: cursor.canvasX
            val cy = smoothed?.get(1) ?: cursor.canvasY
            val sx = (panX + cx * zoom).roundToInt()
            val sy = (panY + cy * zoom).roundToInt() - 28
            Box(
                modifier = Modifier
                    .offset { IntOffset(sx, sy) }
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(cursor.colorArgb).copy(alpha = 0.92f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = cursor.displayName,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}
