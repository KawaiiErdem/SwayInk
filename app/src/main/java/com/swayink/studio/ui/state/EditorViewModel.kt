package com.swayink.studio.ui.state

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.swayink.studio.canvas.ActiveTool
import com.swayink.studio.community.CommunityClient
import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.core.collab.CollabAssetSanitizer
import com.swayink.studio.core.collab.CollabConnectOutcome
import com.swayink.studio.core.collab.CollabConnectionMode
import com.swayink.studio.core.collab.CollabLiveVisualState
import com.swayink.studio.core.collab.CollabPacket
import com.swayink.studio.core.collab.CollabPeer
import com.swayink.studio.core.collab.CollabRejectReason
import com.swayink.studio.core.collab.CollabRelayClient
import com.swayink.studio.core.collab.CollabRelayHost
import com.swayink.studio.core.collab.CollabRole
import com.swayink.studio.core.collab.CollabRoomClient
import com.swayink.studio.core.collab.CollabRoomHost
import com.swayink.studio.core.collab.CollabSessionSnapshot
import com.swayink.studio.core.collab.DEFAULT_COLLAB_PARTICIPANTS
import com.swayink.studio.core.collab.DEFAULT_COLLAB_PORT
import com.swayink.studio.core.collab.LanRoomDiscovery
import com.swayink.studio.core.collab.MAX_COLLAB_PARTICIPANTS
import com.swayink.studio.core.collab.MIN_COLLAB_PARTICIPANTS
import com.swayink.studio.core.collab.NetworkAddressHelper
import com.swayink.studio.core.collab.RemoteCursorState
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.InputDrawMode
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerImage
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.RadialMenuSlotAction
import com.swayink.studio.core.engine.RadialMenuTriggerMode
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.SavedBrushPreset
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.core.engine.StylusButtonAction
import com.swayink.studio.core.engine.newStudioId
import com.swayink.studio.data.ProjectRepository
import com.swayink.studio.data.SettingsRepository
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import com.swayink.studio.export.ExportState
import com.swayink.studio.export.MediaExportManager
import com.swayink.studio.data.StudioJson
import com.swayink.studio.export.GifEncoder
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import android.graphics.Bitmap
import kotlin.math.roundToInt
import com.swayink.studio.renderer.CanvasSceneRenderer
import com.swayink.studio.renderer.ProjectImageCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import java.util.Base64
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.hypot

enum class InspectorPanel {
    NONE,
    BRUSHES,
    LAYERS,
    MOTION,
    COLOR
}

enum class AutosaveState(val label: String) {
    SAVED("Kaydedildi"),
    SAVING("Kaydediliyor"),
    DIRTY("Bekliyor")
}

data class BrushPresetState(
    val size: Float,
    val opacity: Float,
    val wiggleIntensity: Float,
    val animSpeed: Float,
    val stabilization: Float
)

data class RadialMenuState(
    val visible: Boolean = false,
    val anchorX: Float = 0f,
    val anchorY: Float = 0f,
    val hoveredSlotIndex: Int = -1
)

data class EditorUiState(
    val isLoaded: Boolean = false,
    val document: ProjectDocument = ProjectDocument(),
    val activeTool: ActiveTool = ActiveTool.BRUSH,
    val activeBrushType: BrushType = BrushType.WIGGLE_INK,
    val lastDrawBrushType: BrushType = BrushType.WIGGLE_INK,
    val brushSize: Float = 14f,
    val brushOpacity: Float = 1f,
    val wiggleIntensity: Float = 1f,
    val animSpeed: Float = 1f,
    val stabilization: Float = 0.35f,
    val activeColorArgb: Int = 0xFF1A1A1D.toInt(),
    val recentColors: List<Int> = listOf(
        0xFF1A1A1D.toInt(),
        0xFFE85A34.toInt(),
        0xFFE0A443.toInt(),
        0xFF3E7CB1.toInt(),
        0xFF5BB583.toInt(),
        0xFFF3F1EC.toInt()
    ),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isPlaying: Boolean = true,
    val currentTimeSec: Float = 0f,
    val openPanel: InspectorPanel = InspectorPanel.NONE,
    val isPivotEditMode: Boolean = false,
    val isImageEditMode: Boolean = false,
    val sessionStylusDetected: Boolean = false,
    val isFrameStripVisible: Boolean = false,
    val showGrid: Boolean = false,
    val zoomPercent: Int = 100,
    val autosaveState: AutosaveState = AutosaveState.SAVED,
    val radialMenu: RadialMenuState = RadialMenuState(),
    val showSPenSettings: Boolean = false,
    val showThemeDialog: Boolean = false,
    val showLanguageDialog: Boolean = false,
    val showExportDialog: Boolean = false,
    val showCollabDialog: Boolean = false,
    val showStylusGuideDialog: Boolean = false,
    val requestPhotoPickerTrigger: Int = 0,
    val exportConfig: ExportConfig = ExportConfig(),
    val exportState: ExportState = ExportState.Idle,
    val spenSettings: SPenSettings = SPenSettings(),
    val collabState: CollabSessionSnapshot = CollabSessionSnapshot(),
    val fitCanvasTrigger: Int = 0,
    val assetRevision: Int = 0,
    val statusMessage: String? = null
)

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val projectRepo = ProjectRepository(application)
    private val settingsRepo = SettingsRepository(application)
    private val exportManager = MediaExportManager(application)
    val imageCache = ProjectImageCache(application)
    private val renderer = CanvasSceneRenderer(imageCache)

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _collabLiveState = MutableStateFlow(CollabLiveVisualState())
    val collabLiveState: StateFlow<CollabLiveVisualState> = _collabLiveState.asStateFlow()

    private val undoStack = ArrayDeque<ProjectDocument>()
    private val redoStack = ArrayDeque<ProjectDocument>()
    private val maxUndoDepth = 60

    private val perBrushSettings = HashMap<BrushType, BrushPresetState>().apply {
        for (spec in BrushCatalog.all) {
            put(
                spec.type,
                BrushPresetState(
                    size = spec.defaultSize,
                    opacity = spec.defaultOpacity,
                    wiggleIntensity = 1f,
                    animSpeed = 1f,
                    stabilization = spec.defaultStabilization
                )
            )
        }
    }

    private var autosaveJob: Job? = null
    private var settingsSaveJob: Job? = null
    private var exportJob: Job? = null
    private var pivotPreDragDoc: ProjectDocument? = null
    private var imagePreDragDoc: ProjectDocument? = null
    private var lastLoadedProjectId: String? = null
    private var lastHoverScreenX: Float = 0f
    private var lastHoverScreenY: Float = 0f
    private var lastStylusButtonTriggerMs: Long = 0L

    private data class CollabUndoEntry(
        val frameIndex: Int,
        val layerId: String,
        val strokeId: String
    )

    private val localCollabStrokeStack = ArrayDeque<CollabUndoEntry>()
    private val committedStrokeIds = LinkedHashSet<String>()
    private val maxTrackedCommittedIds = 512
    private val documentLock = Any()
    private val autosaveLock = Any()

    @Volatile
    private var lastRelayCursorSentMs: Long = 0L

    @Volatile
    private var lastRelayLiveStrokeSentMs: Long = 0L

    @Volatile
    private var lastLiveStrokeId: String? = null

    @Volatile
    private var lastLiveSentPointCount: Int = 0

    private var collabHost: CollabRoomHost? = null
    private var collabClient: CollabRoomClient? = null
    private var collabRelayHost: CollabRelayHost? = null
    private var collabRelayClient: CollabRelayClient? = null
    private var collabJoinJob: Job? = null
    private var docSyncJob: Job? = null
    private val publicRoomClient = CommunityClient()
    private var publicRoomHostSecret: String = ""
    private var publicRoomCode: String = ""
    private var publicRoomHeartbeatJob: Job? = null
    private val lanDiscovery = LanRoomDiscovery(viewModelScope)
    private val remoteCursorMap = ConcurrentHashMap<String, RemoteCursorState>()
    private val remoteLiveStrokeMap = ConcurrentHashMap<String, Pair<String, Stroke>>()
    private val requestedAssetsInFlight = ConcurrentHashMap<String, Long>()

    init {
        viewModelScope.launch {
            lanDiscovery.rooms.collect { rooms ->
                _uiState.update { state ->
                    state.copy(collabState = state.collabState.copy(discoveredRooms = rooms))
                }
            }
        }
    }

    override fun onCleared() {
        leaveOrStopCollab()
        lanDiscovery.stop()
        super.onCleared()
    }

    fun loadProject(projectId: String, onLoaded: (() -> Unit)? = null) {
        if (lastLoadedProjectId == projectId && _uiState.value.isLoaded) {
            onLoaded?.invoke()
            return
        }
        lastLoadedProjectId = projectId
        clearHistoryAndCollabTracking()
        viewModelScope.launch {
            val settings = settingsRepo.load()
            val doc = projectRepo.loadProject(projectId) ?: ProjectDocument(id = projectId)

            for (spec in BrushCatalog.all) {
                val saved = settings.brushPresets[spec.type]
                perBrushSettings[spec.type] = if (saved != null) {
                    BrushPresetState(
                        size = saved.size.coerceIn(spec.minSize, spec.maxSize),
                        opacity = saved.opacity.coerceIn(0.05f, 1f),
                        wiggleIntensity = saved.wiggleIntensity.coerceIn(0f, 3f),
                        animSpeed = saved.animSpeed.coerceIn(0.25f, 3f),
                        stabilization = saved.stabilization.coerceIn(0f, 0.9f)
                    )
                } else {
                    BrushPresetState(
                        size = spec.defaultSize,
                        opacity = spec.defaultOpacity,
                        wiggleIntensity = 1f,
                        animSpeed = 1f,
                        stabilization = spec.defaultStabilization
                    )
                }
            }

            val restoredBrush = settings.lastSelectedBrush
            val restoredDrawBrush = if (BrushCatalog.spec(settings.lastDrawBrush).isEraser) {
                BrushType.WIGGLE_INK
            } else {
                settings.lastDrawBrush
            }
            val restoredSpec = BrushCatalog.spec(restoredBrush)
            val restoredPreset = perBrushSettings[restoredBrush]!!
            val restoredTool = if (restoredSpec.isEraser) ActiveTool.ERASER else ActiveTool.BRUSH
            val defaultContrastColor = if (!doc.transparentBackground && isDarkColor(doc.backgroundColor)) {
                0xFFF3F1EC.toInt()
            } else {
                0xFF1A1A1D.toInt()
            }
            val restoredColor = settings.savedActiveColorArgb ?: defaultContrastColor

            _uiState.update {
                it.copy(
                    isLoaded = true,
                    document = doc,
                    spenSettings = settings,
                    activeTool = restoredTool,
                    activeBrushType = restoredBrush,
                    lastDrawBrushType = restoredDrawBrush,
                    brushSize = restoredPreset.size,
                    brushOpacity = restoredPreset.opacity,
                    wiggleIntensity = restoredPreset.wiggleIntensity,
                    animSpeed = restoredPreset.animSpeed,
                    stabilization = restoredPreset.stabilization,
                    activeColorArgb = restoredColor,
                    recentColors = if (settings.savedRecentColors.isNotEmpty()) settings.savedRecentColors else it.recentColors,
                    canUndo = false,
                    canRedo = false,
                    isPlaying = true,
                    currentTimeSec = 0f,
                    openPanel = InspectorPanel.NONE,
                    isPivotEditMode = false,
                    isImageEditMode = false,
                    autosaveState = AutosaveState.SAVED,
                    fitCanvasTrigger = it.fitCanvasTrigger + 1
                )
            }
            onLoaded?.invoke()
        }
    }

    private fun isDarkColor(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) < 110.0
    }

    private fun recordCommittedStrokeIdLocked(strokeId: String) {
        if (strokeId.isBlank()) return
        committedStrokeIds.remove(strokeId)
        committedStrokeIds.add(strokeId)
        if (committedStrokeIds.size > maxTrackedCommittedIds) {
            val it = committedStrokeIds.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
    }

    private fun isRecentlyCommittedStroke(strokeId: String): Boolean =
        synchronized(documentLock) { strokeId in committedStrokeIds }

    private fun clearHistoryAndCollabTracking() {
        synchronized(documentLock) {
            undoStack.clear()
            redoStack.clear()
            localCollabStrokeStack.clear()
            committedStrokeIds.clear()
        }
    }

    private fun pushUndoSnapshot(prevDoc: ProjectDocument) {
        if (undoStack.size >= maxUndoDepth) {
            undoStack.removeFirst()
        }
        undoStack.addLast(prevDoc)
        redoStack.clear()
    }

    private fun applyDocumentChange(
        recordUndo: Boolean = true,
        broadcastCollabDoc: Boolean = true,
        mutator: (ProjectDocument) -> ProjectDocument
    ) {
        var changed = false
        synchronized(documentLock) {
            _uiState.update { state ->
                val current = state.document
                val updated = mutator(current)
                if (updated === current || updated == current) return@update state
                val isCollab = state.collabState.isActive
                if (recordUndo && !isCollab) {
                    pushUndoSnapshot(current)
                }
                changed = true
                state.copy(
                    document = updated,
                    canUndo = if (isCollab) localCollabStrokeStack.isNotEmpty() else undoStack.isNotEmpty(),
                    canRedo = if (isCollab) false else redoStack.isNotEmpty(),
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        if (!changed) return
        scheduleAutosave()
        if (broadcastCollabDoc && _uiState.value.collabState.isActive) {
            scheduleDocumentSyncBroadcast(immediate = recordUndo)
        }
    }

    private fun scheduleAutosave() {
        synchronized(autosaveLock) {
            autosaveJob?.cancel()
            autosaveJob = viewModelScope.launch {
                delay(800L)
                persistNow()
            }
        }
    }

    private fun buildSettingsWithBrushMemory(baseSettings: SPenSettings, state: EditorUiState): SPenSettings {
        val savedMap = HashMap<BrushType, SavedBrushPreset>(perBrushSettings.size)
        for ((type, preset) in perBrushSettings) {
            savedMap[type] = SavedBrushPreset(
                size = preset.size,
                opacity = preset.opacity,
                wiggleIntensity = preset.wiggleIntensity,
                animSpeed = preset.animSpeed,
                stabilization = preset.stabilization
            )
        }
        return baseSettings.copy(
            lastSelectedBrush = state.activeBrushType,
            lastDrawBrush = state.lastDrawBrushType,
            brushPresets = savedMap,
            savedRecentColors = state.recentColors,
            savedActiveColorArgb = state.activeColorArgb
        )
    }

    private fun scheduleSettingsSave(immediate: Boolean = false) {
        val state = _uiState.value
        if (!state.isLoaded) return
        val merged = buildSettingsWithBrushMemory(state.spenSettings, state)
        _uiState.update { it.copy(spenSettings = merged) }
        settingsSaveJob?.cancel()
        settingsSaveJob = viewModelScope.launch {
            if (!immediate) {
                delay(300L)
            }
            settingsRepo.save(merged)
        }
    }

    fun flushSaveImmediate(onComplete: (() -> Unit)? = null) {
        synchronized(autosaveLock) {
            autosaveJob?.cancel()
            autosaveJob = null
        }
        settingsSaveJob?.cancel()
        if (!_uiState.value.isLoaded) {
            onComplete?.invoke()
            return
        }
        val mergedSettings = buildSettingsWithBrushMemory(_uiState.value.spenSettings, _uiState.value)
        _uiState.update { it.copy(spenSettings = mergedSettings) }
        viewModelScope.launch(NonCancellable) {
            settingsRepo.save(mergedSettings)
            persistNow()
            onComplete?.invoke()
        }
    }

    private suspend fun persistNow() {
        val doc = _uiState.value.document
        _uiState.update { it.copy(autosaveState = AutosaveState.SAVING) }
        val savedDoc = withContext(Dispatchers.IO) {
            val thumb = renderer.renderThumbnail(doc, maxDimension = 480)
            try {
                projectRepo.saveProject(doc, thumb)
            } finally {
                thumb.recycle()
            }
        }
        _uiState.update { state ->
            val stillSame = state.document.frames == savedDoc.frames && state.document.name == savedDoc.name
            state.copy(
                autosaveState = if (stillSame) AutosaveState.SAVED else state.autosaveState
            )
        }
    }

    // --- Drawing & Undo / Redo ---

    fun commitStroke(stroke: Stroke) {
        var committedFrameIdx = 0
        var committedLayerId: String? = null
        var didCommit = false
        synchronized(documentLock) {
            _uiState.update { state ->
                val d = state.document
                val isCollab = state.collabState.isActive
                val safeFrameIdx = d.activeFrameIndex.coerceIn(0, (d.frames.size - 1).coerceAtLeast(0))
                val frame = d.frames.getOrNull(safeFrameIdx) ?: return@update state
                val destLayer = d.activeLayer() ?: frame.layers.lastOrNull() ?: return@update state
                if (destLayer.locked) return@update state
                val nextDoc = updateLayerById(d, destLayer.id) { layer ->
                    layer.copy(strokes = layer.strokes + stroke)
                }
                if (nextDoc == d) return@update state
                if (!isCollab) {
                    pushUndoSnapshot(d)
                } else {
                    if (localCollabStrokeStack.size >= maxUndoDepth) {
                        localCollabStrokeStack.removeFirst()
                    }
                    localCollabStrokeStack.addLast(CollabUndoEntry(safeFrameIdx, destLayer.id, stroke.id))
                }
                recordCommittedStrokeIdLocked(stroke.id)
                committedFrameIdx = safeFrameIdx
                committedLayerId = destLayer.id
                didCommit = true
                state.copy(
                    document = nextDoc,
                    canUndo = if (isCollab) localCollabStrokeStack.isNotEmpty() else undoStack.isNotEmpty(),
                    canRedo = if (isCollab) false else redoStack.isNotEmpty(),
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        if (!didCommit) return
        scheduleAutosave()
        val collab = _uiState.value.collabState
        val targetLayerId = committedLayerId
        if (collab.isActive && targetLayerId != null) {
            lastLiveStrokeId = null
            lastLiveSentPointCount = 0
            sendCollabPacket(
                CollabPacket.LiveStrokePacket(
                    peerId = collab.localPeerId,
                    layerId = targetLayerId,
                    stroke = null,
                    isFinished = true
                )
            )
            sendCollabPacket(
                CollabPacket.StrokeCommittedPacket(
                    peerId = collab.localPeerId,
                    frameIndex = committedFrameIdx,
                    layerId = targetLayerId,
                    stroke = stroke
                )
            )
        }
    }

    fun undo() {
        val collab = _uiState.value.collabState
        if (collab.isActive) {
            val entry = synchronized(documentLock) {
                localCollabStrokeStack.removeLastOrNull()
            } ?: return
            applyDocumentChange(recordUndo = false, broadcastCollabDoc = false) { doc ->
                val newFrames = doc.frames.mapIndexed { idx, frame ->
                    if (idx == entry.frameIndex) {
                        frame.copy(
                            layers = frame.layers.map { layer ->
                                if (layer.id == entry.layerId) {
                                    layer.copy(strokes = layer.strokes.filterNot { it.id == entry.strokeId })
                                } else layer
                            }
                        )
                    } else frame
                }
                doc.copy(frames = newFrames)
            }
            sendCollabPacket(
                CollabPacket.UndoStrokePacket(
                    peerId = collab.localPeerId,
                    frameIndex = entry.frameIndex,
                    layerId = entry.layerId,
                    strokeId = entry.strokeId
                )
            )
            _uiState.update { it.copy(canUndo = synchronized(documentLock) { localCollabStrokeStack.isNotEmpty() }) }
            return
        }

        var didUndo = false
        synchronized(documentLock) {
            _uiState.update { state ->
                val prev = undoStack.removeLastOrNull() ?: return@update state
                redoStack.addLast(state.document)
                didUndo = true
                state.copy(
                    document = prev,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        if (didUndo) {
            scheduleAutosave()
        }
    }

    fun redo() {
        if (_uiState.value.collabState.isActive) return
        var didRedo = false
        synchronized(documentLock) {
            _uiState.update { state ->
                val next = redoStack.removeLastOrNull() ?: return@update state
                undoStack.addLast(state.document)
                didRedo = true
                state.copy(
                    document = next,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        if (didRedo) {
            scheduleAutosave()
        }
    }

    // --- Tool & Brush Selection ---

    fun selectTool(tool: ActiveTool) {
        _uiState.update { state ->
            when (tool) {
                ActiveTool.ERASER -> {
                    val eraserType = if (BrushCatalog.spec(state.activeBrushType).isEraser) {
                        state.activeBrushType
                    } else {
                        BrushType.HARD_ERASER
                    }
                    val preset = perBrushSettings[eraserType]!!
                    state.copy(
                        activeTool = ActiveTool.ERASER,
                        activeBrushType = eraserType,
                        brushSize = preset.size,
                        brushOpacity = preset.opacity,
                        wiggleIntensity = preset.wiggleIntensity,
                        animSpeed = preset.animSpeed,
                        stabilization = preset.stabilization,
                        isPivotEditMode = false
                    )
                }

                ActiveTool.BRUSH -> {
                    val drawType = if (BrushCatalog.spec(state.activeBrushType).isEraser) {
                        state.lastDrawBrushType
                    } else {
                        state.activeBrushType
                    }
                    val preset = perBrushSettings[drawType]!!
                    state.copy(
                        activeTool = ActiveTool.BRUSH,
                        activeBrushType = drawType,
                        brushSize = preset.size,
                        brushOpacity = preset.opacity,
                        wiggleIntensity = preset.wiggleIntensity,
                        animSpeed = preset.animSpeed,
                        stabilization = preset.stabilization,
                        isPivotEditMode = false
                    )
                }

                ActiveTool.EYEDROPPER -> state.copy(
                    activeTool = ActiveTool.EYEDROPPER,
                    isPivotEditMode = false
                )
            }
        }
        if (tool == ActiveTool.BRUSH || tool == ActiveTool.ERASER) {
            scheduleSettingsSave(immediate = true)
        }
    }

    fun selectBrush(brushType: BrushType) {
        val spec = BrushCatalog.spec(brushType)
        val preset = perBrushSettings[brushType]!!
        _uiState.update { state ->
            state.copy(
                activeTool = if (spec.isEraser) ActiveTool.ERASER else ActiveTool.BRUSH,
                activeBrushType = brushType,
                lastDrawBrushType = if (spec.isEraser) state.lastDrawBrushType else brushType,
                brushSize = preset.size,
                brushOpacity = preset.opacity,
                wiggleIntensity = preset.wiggleIntensity,
                animSpeed = preset.animSpeed,
                stabilization = preset.stabilization,
                isPivotEditMode = false
            )
        }
        scheduleSettingsSave(immediate = true)
    }

    fun updateBrushSize(size: Float) {
        val spec = BrushCatalog.spec(_uiState.value.activeBrushType)
        val clamped = size.coerceIn(spec.minSize, spec.maxSize)
        val type = _uiState.value.activeBrushType
        perBrushSettings[type] = perBrushSettings[type]!!.copy(size = clamped)
        _uiState.update { it.copy(brushSize = clamped) }
        scheduleSettingsSave(immediate = false)
    }

    fun updateBrushOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0.05f, 1f)
        val type = _uiState.value.activeBrushType
        perBrushSettings[type] = perBrushSettings[type]!!.copy(opacity = clamped)
        _uiState.update { it.copy(brushOpacity = clamped) }
        scheduleSettingsSave(immediate = false)
    }

    fun updateBrushWiggle(wiggle: Float) {
        val clamped = wiggle.coerceIn(0f, 3f)
        val type = _uiState.value.activeBrushType
        perBrushSettings[type] = perBrushSettings[type]!!.copy(wiggleIntensity = clamped)
        _uiState.update { it.copy(wiggleIntensity = clamped) }
        scheduleSettingsSave(immediate = false)
    }

    fun updateBrushAnimSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3f)
        val type = _uiState.value.activeBrushType
        perBrushSettings[type] = perBrushSettings[type]!!.copy(animSpeed = clamped)
        _uiState.update { it.copy(animSpeed = clamped) }
        scheduleSettingsSave(immediate = false)
    }

    fun updateStabilization(stab: Float) {
        val clamped = stab.coerceIn(0f, 0.9f)
        val type = _uiState.value.activeBrushType
        perBrushSettings[type] = perBrushSettings[type]!!.copy(stabilization = clamped)
        _uiState.update { it.copy(stabilization = clamped) }
        scheduleSettingsSave(immediate = false)
    }

    fun selectColor(argb: Int, recordInRecent: Boolean = true) {
        _uiState.update { state ->
            val updatedRecent = if (recordInRecent) {
                (listOf(argb) + state.recentColors.filter { it != argb }).take(12)
            } else {
                state.recentColors
            }
            state.copy(
                activeColorArgb = argb,
                recentColors = updatedRecent
            )
        }
        scheduleSettingsSave(immediate = recordInRecent)
    }

    fun onColorSampled(argb: Int, isFinal: Boolean) {
        selectColor(argb, recordInRecent = isFinal)
        if (isFinal && _uiState.value.activeTool == ActiveTool.EYEDROPPER) {
            selectTool(ActiveTool.BRUSH)
        }
    }

    // --- Inspector Panels & Canvas Overlays ---

    fun togglePanel(panel: InspectorPanel) {
        _uiState.update { state ->
            val next = if (state.openPanel == panel) InspectorPanel.NONE else panel
            state.copy(
                openPanel = next,
                isPivotEditMode = if (next != InspectorPanel.MOTION) false else state.isPivotEditMode
            )
        }
    }

    fun closePanels() {
        _uiState.update { it.copy(openPanel = InspectorPanel.NONE, radialMenu = RadialMenuState()) }
    }

    fun togglePlayback() {
        _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun setPlaybackTime(timeSec: Float) {
        _uiState.update { it.copy(currentTimeSec = timeSec) }
    }

    fun togglePivotEditMode() {
        _uiState.update { state ->
            val turningOn = !state.isPivotEditMode
            val layer = state.document.activeLayer()
            val updatedDoc = if (turningOn && layer != null && layer.motion.pivotMode != PivotMode.CUSTOM) {
                val (rx, ry) = MotionMath.resolvePivot(layer, state.document.canvasWidth, state.document.canvasHeight)
                updateActiveLayer(state.document) {
                    it.copy(motion = it.motion.copy(pivotMode = PivotMode.CUSTOM, pivotX = rx, pivotY = ry))
                }
            } else {
                state.document
            }
            state.copy(
                document = updatedDoc,
                isPivotEditMode = turningOn,
                isImageEditMode = if (turningOn) false else state.isImageEditMode
            )
        }
    }

    fun toggleImageEditMode() {
        _uiState.update { state ->
            val turningOn = !state.isImageEditMode && state.document.activeLayer()?.image != null
            state.copy(
                isImageEditMode = turningOn,
                isPivotEditMode = if (turningOn) false else state.isPivotEditMode
            )
        }
    }

    private fun normalizeAngle180(deg: Float): Float {
        var norm = ((deg % 360f) + 360f) % 360f
        if (norm > 180f) norm -= 360f
        return norm
    }

    fun onImageTransformed(
        newX: Float,
        newY: Float,
        newScale: Float,
        newRotationDeg: Float,
        isFinished: Boolean
    ) {
        if (imagePreDragDoc == null) {
            imagePreDragDoc = _uiState.value.document
        }
        val clampedScale = newScale.coerceIn(0.1f, 4.0f)
        val normRot = normalizeAngle180(newRotationDeg)
        applyDocumentChange(recordUndo = false) { doc ->
            updateActiveLayer(doc) { layer ->
                val img = layer.image ?: return@updateActiveLayer layer
                layer.copy(
                    image = img.copy(
                        x = newX,
                        y = newY,
                        scale = clampedScale,
                        rotationDeg = normRot
                    )
                )
            }
        }
        if (isFinished) {
            imagePreDragDoc?.let { pushUndoSnapshot(it) }
            imagePreDragDoc = null
            _uiState.update {
                it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
            }
        }
    }

    fun onImageDragged(dxCanvas: Float, dyCanvas: Float, isFinished: Boolean) {
        val current = _uiState.value.document.activeLayer()?.image ?: return
        onImageTransformed(
            newX = current.x + dxCanvas,
            newY = current.y + dyCanvas,
            newScale = current.scale,
            newRotationDeg = current.rotationDeg,
            isFinished = isFinished
        )
    }

    fun triggerPhotoPicker() {
        _uiState.update { it.copy(requestPhotoPickerTrigger = it.requestPhotoPickerTrigger + 1) }
    }

    suspend fun exportBytesForCommunity(
        asGif: Boolean,
        includeProjectJson: Boolean
    ): Pair<ByteArray, String?> = withContext(Dispatchers.IO) {
        val doc = _uiState.value.document
        if (doc.id.isEmpty()) return@withContext ByteArray(0) to null
        val maxEdge = maxOf(doc.canvasWidth, doc.canvasHeight).coerceAtLeast(1)
        val maxDim = if (asGif) 720 else 1280
        val scale = (maxDim.toFloat() / maxEdge.toFloat()).coerceAtMost(1f)
        val outW = (doc.canvasWidth * scale).roundToInt().coerceAtLeast(1)
        val outH = (doc.canvasHeight * scale).roundToInt().coerceAtLeast(1)
        val exportDoc = doc.copy(
            transparentBackground = false,
            backgroundColor = if (doc.transparentBackground) 0xFFFFFFFF.toInt() else doc.backgroundColor
        )
        val mediaBytes = if (asGif) {
            val fps = 10
            val duration = exportDoc.loopDurationSec.coerceAtLeast(0.5f)
            val totalFrames = maxOf(1, (duration * fps).roundToInt())
            val delayMs = (1000f / fps).roundToInt().coerceAtLeast(20)
            val encoder = GifEncoder(outW, outH, transparentEnabled = false)
            encoder.writeHeader()
            val pixels = IntArray(outW * outH)
            for (f in 0 until totalFrames) {
                val t = (f.toFloat() / totalFrames.toFloat()) * duration
                val frameIdx = if (exportDoc.frames.size > 1) {
                    ((t / duration) * exportDoc.frames.size).toInt() % exportDoc.frames.size
                } else {
                    0
                }
                val bmp = renderer.renderFrameToBitmap(exportDoc, frameIdx, t, outW, outH, showCheckerboard = false)
                try {
                    bmp.getPixels(pixels, 0, outW, 0, 0, outW, outH)
                    encoder.addFrame(pixels, delayMs)
                } finally {
                    bmp.recycle()
                }
            }
            val bos = ByteArrayOutputStream()
            encoder.finish(bos)
            bos.toByteArray()
        } else {
            val bmp = renderer.renderFrameToBitmap(
                exportDoc,
                exportDoc.activeFrameIndex,
                _uiState.value.currentTimeSec,
                outW,
                outH,
                showCheckerboard = false
            )
            try {
                val bos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 95, bos)
                bos.toByteArray()
            } finally {
                bmp.recycle()
            }
        }
        val projJson = if (includeProjectJson) {
            runCatching { StudioJson.codec.encodeToString(doc) }.getOrNull()
        } else {
            null
        }
        mediaBytes to projJson
    }

    fun createTemplateLayerFromPngBytes(title: String, pngBytes: ByteArray, width: Int, height: Int) {
        val projectId = _uiState.value.document.id
        if (projectId.isEmpty() || pngBytes.isEmpty()) return
        viewModelScope.launch {
            val fileName = "tpl_${System.currentTimeMillis()}.png"
            val target = projectRepo.imageAssetFile(projectId, fileName)
            withContext(Dispatchers.IO) {
                target.parentFile?.mkdirs()
                target.writeBytes(pngBytes)
            }
            applyDocumentChange(recordUndo = true) { doc ->
                val cw = doc.canvasWidth.toFloat()
                val ch = doc.canvasHeight.toFloat()
                val fitScale = minOf((cw * 0.9f) / width.coerceAtLeast(1).toFloat(), (ch * 0.9f) / height.coerceAtLeast(1).toFloat())
                val dispW = width * fitScale
                val dispH = height * fitScale
                val layerImg = LayerImage(
                    assetFileName = fileName,
                    x = (cw - dispW) * 0.5f,
                    y = (ch - dispH) * 0.5f,
                    width = dispW,
                    height = dispH,
                    scale = 1f,
                    opacity = 0.9f
                )
                val frame = doc.currentFrame()
                val newLayer = DrawingLayer(name = title.take(24).ifBlank { "Şablon" }, image = layerImg)
                val mutable = frame.layers.toMutableList()
                mutable.add(0, newLayer)
                updateCurrentFrame(doc) { it.copy(layers = mutable) }
            }
            _uiState.update { it.copy(assetRevision = it.assetRevision + 1) }
        }
    }

    fun importPhotoToNewLayer(uri: Uri, layerName: String = "Fotoğraf Katmanı") {
        val projectId = _uiState.value.document.id
        if (projectId.isEmpty()) return
        viewModelScope.launch {
            val imported = projectRepo.importImageFromUri(projectId, uri) ?: return@launch
            if (_uiState.value.collabState.isActive) {
                val encoded = projectRepo.encodeAssetForCollab(projectId, imported.assetFileName)
                if (encoded != null) {
                    val (mime, b64) = encoded
                    sendCollabPacket(
                        CollabPacket.ImageAssetPacket(
                            peerId = _uiState.value.collabState.localPeerId,
                            assetFileName = imported.assetFileName,
                            mimeType = mime,
                            dataBase64 = b64
                        )
                    )
                }
            }
            applyDocumentChange(recordUndo = true) { doc ->
                val cw = doc.canvasWidth.toFloat()
                val ch = doc.canvasHeight.toFloat()
                val fitScale = minOf((cw * 0.82f) / imported.width.toFloat(), (ch * 0.82f) / imported.height.toFloat())
                val dispW = imported.width * fitScale
                val dispH = imported.height * fitScale
                val layerImg = LayerImage(
                    assetFileName = imported.assetFileName,
                    x = (cw - dispW) * 0.5f,
                    y = (ch - dispH) * 0.5f,
                    width = dispW,
                    height = dispH,
                    scale = 1f,
                    opacity = 1f
                )
                val frame = doc.currentFrame()
                val photoLayersCount = frame.layers.count { it.image != null } + 1
                val newLayer = DrawingLayer(
                    name = "$layerName $photoLayersCount",
                    image = layerImg
                )
                // Insert underneath active drawing layer if possible, or at index 0 for effortless background tracing
                val mutable = frame.layers.toMutableList()
                val activeIdx = mutable.indexOfFirst { it.id == doc.activeLayerId }
                val insertIdx = if (activeIdx >= 0) activeIdx else 0
                mutable.add(insertIdx, newLayer)
                updateCurrentFrame(doc) { it.copy(layers = mutable) }.copy(activeLayerId = newLayer.id)
            }
            _uiState.update {
                it.copy(
                    openPanel = InspectorPanel.LAYERS,
                    isImageEditMode = true,
                    isPivotEditMode = false
                )
            }
        }
    }

    fun updateActiveLayerImage(recordUndo: Boolean = false, mutator: (LayerImage) -> LayerImage) {
        applyDocumentChange(recordUndo = recordUndo) { doc ->
            updateActiveLayer(doc) { layer ->
                val img = layer.image ?: return@updateActiveLayer layer
                layer.copy(image = mutator(img))
            }
        }
    }

    fun fitActiveLayerImageToCanvas() {
        applyDocumentChange(recordUndo = true) { doc ->
            updateActiveLayer(doc) { layer ->
                val img = layer.image ?: return@updateActiveLayer layer
                val cw = doc.canvasWidth.toFloat()
                val ch = doc.canvasHeight.toFloat()
                val fitScale = minOf((cw * 0.86f) / img.width.coerceAtLeast(1f), (ch * 0.86f) / img.height.coerceAtLeast(1f))
                layer.copy(
                    image = img.copy(
                        x = (cw - img.width) * 0.5f,
                        y = (ch - img.height) * 0.5f,
                        scale = fitScale.coerceIn(0.15f, 3f),
                        rotationDeg = 0f
                    )
                )
            }
        }
    }

    fun removeActiveLayerImage() {
        applyDocumentChange(recordUndo = true) { doc ->
            updateActiveLayer(doc) { it.copy(image = null) }
        }
        _uiState.update { it.copy(isImageEditMode = false) }
    }

    fun onPivotDragged(canvasX: Float, canvasY: Float, isFinished: Boolean) {
        if (pivotPreDragDoc == null) {
            pivotPreDragDoc = _uiState.value.document
        }
        applyDocumentChange(recordUndo = false) { doc ->
            updateActiveLayer(doc) { layer ->
                layer.copy(
                    motion = layer.motion.copy(
                        pivotMode = PivotMode.CUSTOM,
                        pivotX = canvasX.coerceIn(-doc.canvasWidth * 0.25f, doc.canvasWidth * 1.25f),
                        pivotY = canvasY.coerceIn(-doc.canvasHeight * 0.25f, doc.canvasHeight * 1.25f)
                    )
                )
            }
        }
        if (isFinished) {
            pivotPreDragDoc?.let { pushUndoSnapshot(it) }
            pivotPreDragDoc = null
            _uiState.update {
                it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
            }
        }
    }

    fun toggleFrameStrip() {
        _uiState.update { it.copy(isFrameStripVisible = !it.isFrameStripVisible) }
    }

    fun toggleGrid() {
        _uiState.update { it.copy(showGrid = !it.showGrid) }
    }

    fun triggerFitCanvas() {
        _uiState.update { it.copy(fitCanvasTrigger = it.fitCanvasTrigger + 1) }
    }

    fun updateZoomPercent(scale: Float) {
        val pct = (scale * 100f).toInt().coerceIn(10, 1400)
        _uiState.update { it.copy(zoomPercent = pct) }
    }

    // --- Layer Management ---

    fun selectLayer(layerId: String) {
        _uiState.update { state ->
            val target = state.document.currentFrame().layers.firstOrNull { it.id == layerId }
            state.copy(
                document = state.document.copy(activeLayerId = layerId),
                isImageEditMode = if (target?.image == null) false else state.isImageEditMode
            )
        }
    }

    fun addLayer() {
        applyDocumentChange(recordUndo = true) { doc ->
            val frame = doc.currentFrame()
            val newLayer = DrawingLayer(name = "Katman ${frame.layers.size + 1}")
            updateCurrentFrame(doc) { f ->
                f.copy(layers = f.layers + newLayer)
            }.copy(activeLayerId = newLayer.id)
        }
    }

    fun duplicateLayer(layerId: String) {
        applyDocumentChange(recordUndo = true) { doc ->
            val frame = doc.currentFrame()
            val idx = frame.layers.indexOfFirst { it.id == layerId }
            if (idx < 0) return@applyDocumentChange doc
            val src = frame.layers[idx]
            val copyLayer = src.copy(
                id = newStudioId(),
                name = "${src.name} Kopya",
                strokes = src.strokes.map { it.copy(id = newStudioId()) },
                motion = src.motion.copy(effects = src.motion.effects.map { it.copy(id = newStudioId()) })
            )
            val mutable = frame.layers.toMutableList()
            mutable.add(idx + 1, copyLayer)
            updateCurrentFrame(doc) { it.copy(layers = mutable) }.copy(activeLayerId = copyLayer.id)
        }
    }

    fun deleteLayer(layerId: String) {
        applyDocumentChange(recordUndo = true) { doc ->
            val frame = doc.currentFrame()
            if (frame.layers.size <= 1) return@applyDocumentChange doc
            val remaining = frame.layers.filterNot { it.id == layerId }
            val nextActive = if (doc.activeLayerId == layerId) remaining.last().id else doc.activeLayerId
            updateCurrentFrame(doc) { it.copy(layers = remaining) }.copy(activeLayerId = nextActive)
        }
    }

    fun clearActiveLayer() {
        applyDocumentChange(recordUndo = true) { doc ->
            updateActiveLayer(doc) { it.copy(strokes = emptyList()) }
        }
    }

    fun toggleLayerVisibility(layerId: String) {
        applyDocumentChange(recordUndo = true) { doc ->
            updateLayerById(doc, layerId) { it.copy(visible = !it.visible) }
        }
    }

    fun toggleLayerLock(layerId: String) {
        applyDocumentChange(recordUndo = true) { doc ->
            updateLayerById(doc, layerId) { it.copy(locked = !it.locked) }
        }
    }

    fun renameLayer(layerId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        applyDocumentChange(recordUndo = true) { doc ->
            updateLayerById(doc, layerId) { it.copy(name = trimmed) }
        }
    }

    fun setLayerOpacity(layerId: String, opacity: Float) {
        applyDocumentChange(recordUndo = false) { doc ->
            updateLayerById(doc, layerId) { it.copy(opacity = opacity.coerceIn(0f, 1f)) }
        }
    }

    fun setLayerBlendMode(layerId: String, blendMode: LayerBlendMode) {
        applyDocumentChange(recordUndo = true) { doc ->
            updateLayerById(doc, layerId) { it.copy(blendMode = blendMode) }
        }
    }

    fun moveLayer(layerId: String, delta: Int) {
        applyDocumentChange(recordUndo = true) { doc ->
            val layers = doc.currentFrame().layers
            val idx = layers.indexOfFirst { it.id == layerId }
            val targetIdx = (idx + delta).coerceIn(0, layers.lastIndex)
            if (idx < 0 || idx == targetIdx) return@applyDocumentChange doc
            val mutable = layers.toMutableList()
            val item = mutable.removeAt(idx)
            mutable.add(targetIdx, item)
            updateCurrentFrame(doc) { it.copy(layers = mutable) }
        }
    }

    // --- Layer Motion & Pivot Controls ---

    fun updateActiveLayerMotion(recordUndo: Boolean = true, transform: (LayerMotion) -> LayerMotion) {
        applyDocumentChange(recordUndo = recordUndo) { doc ->
            updateActiveLayer(doc) { layer ->
                layer.copy(motion = transform(layer.motion))
            }
        }
    }

    fun setPivotMode(mode: PivotMode) {
        updateActiveLayerMotion(recordUndo = true) { motion ->
            if (mode == PivotMode.CUSTOM && motion.pivotMode != PivotMode.CUSTOM) {
                val doc = _uiState.value.document
                val layer = doc.activeLayer()
                val (rx, ry) = if (layer != null) {
                    MotionMath.resolvePivot(layer, doc.canvasWidth, doc.canvasHeight)
                } else {
                    (doc.canvasWidth * 0.5f) to (doc.canvasHeight * 0.5f)
                }
                motion.copy(pivotMode = PivotMode.CUSTOM, pivotX = rx, pivotY = ry)
            } else {
                motion.copy(pivotMode = mode)
            }
        }
    }

    fun toggleMotionEffect(type: MotionEffectType) {
        updateActiveLayerMotion(recordUndo = true) { motion ->
            val existing = motion.effects.firstOrNull { it.type == type }
            val updated = if (existing == null) {
                motion.effects + LayerTransformEffect(
                    type = type,
                    enabled = true,
                    intensity = type.defaultIntensity,
                    cyclesPerLoop = 1,
                    easing = if (type == MotionEffectType.SWING || type == MotionEffectType.BOUNCE) {
                        MotionEasing.SPRING
                    } else {
                        MotionEasing.SINE
                    }
                )
            } else {
                motion.effects.filterNot { it.type == type }
            }
            motion.copy(effects = updated)
        }
        // Auto-start preview playback when user turns on an animation effect
        if (!_uiState.value.isPlaying && _uiState.value.document.activeLayer()?.motion?.hasAnyMotion == true) {
            _uiState.update { it.copy(isPlaying = true) }
        }
    }

    fun updateMotionEffect(effectId: String, recordUndo: Boolean = false, updater: (LayerTransformEffect) -> LayerTransformEffect) {
        updateActiveLayerMotion(recordUndo = recordUndo) { motion ->
            motion.copy(
                effects = motion.effects.map { eff ->
                    if (eff.id == effectId) updater(eff) else eff
                }
            )
        }
    }

    fun setLoopDuration(seconds: Float) {
        applyDocumentChange(recordUndo = false) { doc ->
            doc.copy(loopDurationSec = seconds.coerceIn(0.5f, 10f))
        }
    }

    // --- Frame Strip & Onion Skin ---

    fun selectFrame(index: Int) {
        _uiState.update { state ->
            val safe = index.coerceIn(0, (state.document.frames.size - 1).coerceAtLeast(0))
            val targetFrame = state.document.frames[safe]
            val activeLayerId = if (targetFrame.layers.any { it.id == state.document.activeLayerId }) {
                state.document.activeLayerId
            } else {
                targetFrame.layers.lastOrNull()?.id ?: ""
            }
            state.copy(
                document = state.document.copy(activeFrameIndex = safe, activeLayerId = activeLayerId)
            )
        }
    }

    fun addFrame() {
        applyDocumentChange(recordUndo = true) { doc ->
            val newLayer = DrawingLayer(name = "Katman 1")
            val newFrame = AnimationFrame(layers = listOf(newLayer))
            val mutable = doc.frames.toMutableList()
            val insertIdx = (doc.activeFrameIndex + 1).coerceIn(0, mutable.size)
            mutable.add(insertIdx, newFrame)
            doc.copy(
                frames = mutable,
                activeFrameIndex = insertIdx,
                activeLayerId = newLayer.id
            )
        }
    }

    fun duplicateActiveFrame() {
        applyDocumentChange(recordUndo = true) { doc ->
            val curr = doc.currentFrame()
            val copiedLayers = curr.layers.map { layer ->
                layer.copy(
                    id = newStudioId(),
                    strokes = layer.strokes.map { it.copy(id = newStudioId()) },
                    motion = layer.motion.copy(effects = layer.motion.effects.map { it.copy(id = newStudioId()) })
                )
            }
            val copiedFrame = AnimationFrame(layers = copiedLayers)
            val mutable = doc.frames.toMutableList()
            val insertIdx = (doc.activeFrameIndex + 1).coerceIn(0, mutable.size)
            mutable.add(insertIdx, copiedFrame)
            doc.copy(
                frames = mutable,
                activeFrameIndex = insertIdx,
                activeLayerId = copiedLayers.lastOrNull()?.id ?: ""
            )
        }
    }

    fun deleteActiveFrame() {
        applyDocumentChange(recordUndo = true) { doc ->
            if (doc.frames.size <= 1) return@applyDocumentChange doc
            val mutable = doc.frames.toMutableList()
            val removeIdx = doc.activeFrameIndex.coerceIn(0, mutable.lastIndex)
            mutable.removeAt(removeIdx)
            val nextIdx = removeIdx.coerceAtMost(mutable.lastIndex)
            val nextLayerId = mutable[nextIdx].layers.lastOrNull()?.id ?: ""
            doc.copy(
                frames = mutable,
                activeFrameIndex = nextIdx,
                activeLayerId = nextLayerId
            )
        }
    }

    fun toggleOnionSkin() {
        applyDocumentChange(recordUndo = false) { doc ->
            doc.copy(onionSkinEnabled = !doc.onionSkinEnabled)
        }
    }

    fun setPlaybackFps(fps: Int) {
        applyDocumentChange(recordUndo = false) { doc ->
            doc.copy(playbackFps = fps.coerceIn(6, 60))
        }
    }

    // --- S Pen Hover Button & Radial Menu ---

    fun openRadialMenuAt(screenX: Float, screenY: Float) {
        lastStylusButtonTriggerMs = SystemClock.uptimeMillis()
        _uiState.update { state ->
            if (state.radialMenu.visible) {
                state.copy(radialMenu = RadialMenuState(visible = false))
            } else {
                state.copy(
                    radialMenu = RadialMenuState(
                        visible = true,
                        anchorX = screenX,
                        anchorY = screenY,
                        hoveredSlotIndex = -1
                    )
                )
            }
        }
    }

    fun onHardwareStylusKey(keyCode: Int, isDown: Boolean, viewportW: Float, viewportH: Float): Boolean {
        val ax = if (lastHoverScreenX > 0f) lastHoverScreenX else viewportW * 0.5f
        val ay = if (lastHoverScreenY > 0f) lastHoverScreenY else viewportH * 0.5f
        return when (keyCode) {
            KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY -> {
                if (isDown && SystemClock.uptimeMillis() - lastStylusButtonTriggerMs < 120L) {
                    return true
                }
                onStylusHoverButton(ax, ay, isDown)
                true
            }
            KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY -> {
                if (isDown) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastStylusButtonTriggerMs >= 120L) {
                        openRadialMenuAt(ax, ay)
                    }
                }
                true
            }
            KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL -> {
                if (isDown) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastStylusButtonTriggerMs >= 120L) {
                        lastStylusButtonTriggerMs = now
                        val next = if (_uiState.value.activeTool == ActiveTool.ERASER) {
                            ActiveTool.BRUSH
                        } else {
                            ActiveTool.ERASER
                        }
                        selectTool(next)
                    }
                }
                true
            }
            else -> false
        }
    }

    fun onStylusHoverButton(screenX: Float, screenY: Float, isDown: Boolean) {
        lastHoverScreenX = screenX
        lastHoverScreenY = screenY
        if (isDown) {
            val now = SystemClock.uptimeMillis()
            if (now - lastStylusButtonTriggerMs < 120L) return
            lastStylusButtonTriggerMs = now
        }
        val settings = _uiState.value.spenSettings
        val action = settings.hoverButtonAction

        if (action == StylusButtonAction.RADIAL_MENU) {
            if (isDown) {
                _uiState.update { state ->
                    if (state.radialMenu.visible && settings.radialMenuMode == RadialMenuTriggerMode.TAP_TO_SELECT) {
                        state.copy(radialMenu = RadialMenuState(visible = false))
                    } else {
                        state.copy(
                            radialMenu = RadialMenuState(
                                visible = true,
                                anchorX = screenX,
                                anchorY = screenY,
                                hoveredSlotIndex = -1
                            )
                        )
                    }
                }
            } else {
                if (settings.radialMenuMode == RadialMenuTriggerMode.HOLD_AND_RELEASE && _uiState.value.radialMenu.visible) {
                    val idx = _uiState.value.radialMenu.hoveredSlotIndex
                    val slots = settings.radialMenuSlots
                    _uiState.update { it.copy(radialMenu = RadialMenuState(visible = false)) }
                    if (idx in slots.indices) {
                        executeRadialSlot(slots[idx])
                    }
                }
            }
            return
        }

        if (isDown) {
            executeStylusAction(action, screenX, screenY)
        }
    }

    fun onStylusHoverDoubleClick(screenX: Float, screenY: Float) {
        val action = _uiState.value.spenSettings.hoverDoubleClickAction
        if (action != StylusButtonAction.NONE) {
            executeStylusAction(action, screenX, screenY)
        }
    }

    private fun executeStylusAction(action: StylusButtonAction, screenX: Float, screenY: Float) {
        when (action) {
            StylusButtonAction.RADIAL_MENU -> {
                _uiState.update {
                    it.copy(
                        radialMenu = RadialMenuState(
                            visible = !it.radialMenu.visible,
                            anchorX = screenX,
                            anchorY = screenY,
                            hoveredSlotIndex = -1
                        )
                    )
                }
            }

            StylusButtonAction.TEMP_ERASER,
            StylusButtonAction.TOGGLE_BRUSH_ERASER -> {
                val next = if (_uiState.value.activeTool == ActiveTool.ERASER) {
                    ActiveTool.BRUSH
                } else {
                    ActiveTool.ERASER
                }
                selectTool(next)
            }

            StylusButtonAction.EYEDROPPER -> selectTool(ActiveTool.EYEDROPPER)
            StylusButtonAction.UNDO -> undo()
            StylusButtonAction.REDO -> redo()
            StylusButtonAction.COLOR_PANEL -> togglePanel(InspectorPanel.COLOR)
            StylusButtonAction.LAYER_MOTION -> togglePanel(InspectorPanel.MOTION)
            StylusButtonAction.PLAY_PAUSE -> togglePlayback()
            StylusButtonAction.PAN_CANVAS,
            StylusButtonAction.NONE -> Unit
        }
    }

    fun onHoverPositionMoved(
        screenX: Float,
        screenY: Float,
        viewportW: Float = 0f,
        viewportH: Float = 0f,
        marginPx: Float = 0f
    ) {
        lastHoverScreenX = screenX
        lastHoverScreenY = screenY
        val menu = _uiState.value.radialMenu
        if (!menu.visible) return
        val centerX = if (viewportW > 0f && marginPx > 0f) {
            menu.anchorX.coerceIn(marginPx, (viewportW - marginPx).coerceAtLeast(marginPx))
        } else {
            menu.anchorX
        }
        val centerY = if (viewportH > 0f && marginPx > 0f) {
            menu.anchorY.coerceIn(marginPx, (viewportH - marginPx).coerceAtLeast(marginPx))
        } else {
            menu.anchorY
        }
        val dx = screenX - centerX
        val dy = screenY - centerY
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val slotsCount = _uiState.value.spenSettings.radialMenuSlots.size.coerceAtLeast(1)
        val newHovered = if (dist in 34f..320f) {
            val angleDeg = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f) + 360f) % 360f
            val step = 360f / slotsCount
            (((angleDeg + step * 0.5f) % 360f) / step).toInt().coerceIn(0, slotsCount - 1)
        } else {
            -1
        }
        if (newHovered != menu.hoveredSlotIndex) {
            _uiState.update { it.copy(radialMenu = menu.copy(hoveredSlotIndex = newHovered)) }
        }
    }

    fun dismissRadialMenu() {
        if (_uiState.value.radialMenu.visible) {
            _uiState.update { it.copy(radialMenu = RadialMenuState(visible = false)) }
        }
    }

    fun executeRadialSlot(slot: RadialMenuSlotAction) {
        dismissRadialMenu()
        when (slot) {
            RadialMenuSlotAction.BRUSH -> {
                if (_uiState.value.activeTool != ActiveTool.BRUSH) {
                    selectTool(ActiveTool.BRUSH)
                } else {
                    togglePanel(InspectorPanel.BRUSHES)
                }
            }
            RadialMenuSlotAction.ERASER -> selectTool(ActiveTool.ERASER)
            RadialMenuSlotAction.EYEDROPPER -> selectTool(ActiveTool.EYEDROPPER)
            RadialMenuSlotAction.COLOR_WHEEL -> togglePanel(InspectorPanel.COLOR)
            RadialMenuSlotAction.UNDO -> undo()
            RadialMenuSlotAction.REDO -> redo()
            RadialMenuSlotAction.LAYER_MOTION -> togglePanel(InspectorPanel.MOTION)
            RadialMenuSlotAction.PLAY_PAUSE -> togglePlayback()
            RadialMenuSlotAction.LAYERS -> togglePanel(InspectorPanel.LAYERS)
            RadialMenuSlotAction.PIVOT_EDIT -> {
                if (_uiState.value.openPanel != InspectorPanel.MOTION) {
                    _uiState.update { it.copy(openPanel = InspectorPanel.MOTION) }
                }
                togglePivotEditMode()
            }
            RadialMenuSlotAction.TOGGLE_GRID -> toggleGrid()
            RadialMenuSlotAction.ONION_SKIN -> toggleOnionSkin()
            RadialMenuSlotAction.FIT_CANVAS -> triggerFitCanvas()
            RadialMenuSlotAction.CLEAR_LAYER -> clearActiveLayer()
            RadialMenuSlotAction.ADD_PHOTO -> triggerPhotoPicker()
        }
    }

    // --- S Pen, Language & Theme Settings ---

    fun setSessionStylusDetected(detected: Boolean) {
        if (_uiState.value.sessionStylusDetected != detected) {
            _uiState.update { it.copy(sessionStylusDetected = detected) }
        }
    }

    fun cycleInputDrawMode() {
        val current = _uiState.value.spenSettings.inputDrawMode
        val next = when (current) {
            InputDrawMode.AUTO_SMART -> InputDrawMode.FINGER_AND_STYLUS
            InputDrawMode.FINGER_AND_STYLUS -> InputDrawMode.STYLUS_ONLY
            InputDrawMode.STYLUS_ONLY -> InputDrawMode.AUTO_SMART
        }
        updateSPenSettings(_uiState.value.spenSettings.copy(inputDrawMode = next))
    }

    fun setShowSPenSettings(show: Boolean) {
        _uiState.update { it.copy(showSPenSettings = show) }
    }

    fun setShowStylusGuideDialog(show: Boolean) {
        _uiState.update { it.copy(showStylusGuideDialog = show) }
    }

    fun markBrandStylusGuideSeen() {
        val settings = _uiState.value.spenSettings
        if (!settings.hasSeenBrandStylusGuide) {
            updateSPenSettings(settings.copy(hasSeenBrandStylusGuide = true))
        }
    }

    fun setCollabDiscoveryActive(active: Boolean) {
        if (active) {
            _uiState.update {
                it.copy(collabState = it.collabState.copy(rejectReason = null, connectionFailed = false))
            }
            lanDiscovery.start()
        } else {
            lanDiscovery.stop()
        }
    }

    fun setShowCollabDialog(show: Boolean) {
        _uiState.update {
            it.copy(
                showCollabDialog = show,
                collabState = if (show) {
                    it.collabState.copy(rejectReason = null, connectionFailed = false)
                } else {
                    it.collabState
                }
            )
        }
        if (show) {
            lanDiscovery.start()
        } else {
            lanDiscovery.stop()
        }
    }

    fun startCollabHost(
        displayName: String,
        roomName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        port: Int = DEFAULT_COLLAB_PORT,
        pin: String = ""
    ) {
        leaveOrStopCollab()
        val cleanName = displayName.trim().ifBlank { "Host" }.take(24)
        if (_uiState.value.spenSettings.collabDisplayName != cleanName) {
            updateSPenSettings(_uiState.value.spenSettings.copy(collabDisplayName = cleanName))
        }
        val cleanRoom = roomName.trim().ifBlank { _uiState.value.document.name }.ifBlank { "SwayInk Room" }
        val host = CollabRoomHost(
            scope = viewModelScope,
            roomName = cleanRoom,
            hostDisplayName = cleanName,
            initialMaxParticipants = maxParticipants.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS),
            configuredPort = port,
            pin = pin,
            documentProvider = { _uiState.value.document },
            onPeersChanged = { peers, cap ->
                onCollabPeersChanged(peers, cap)
            },
            onRemoteCursor = { cursor ->
                onCollabRemoteCursor(cursor)
            },
            onRemoteLiveStroke = { peerId, layerId, stroke, isFinished ->
                onCollabRemoteLiveStroke(peerId, layerId, stroke, isFinished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                onCollabRemoteStrokeCommitted(frameIdx, layerId, peerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                onCollabRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, remoteDoc ->
                onCollabRemoteDocumentSync(remoteDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                onCollabRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                onCollabRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                onCollabRemoteAssetRequest(assetFileName)
            }
        )
        runCatching {
            val actualPort = host.start()
            collabHost = host
            lanDiscovery.stop()
            clearHistoryAndCollabTracking()
            val addrs = NetworkAddressHelper.findLocalIpv4Addresses()
            _uiState.update { state ->
                state.copy(
                    canUndo = false,
                    canRedo = false,
                    collabState = state.collabState.copy(
                        role = CollabRole.HOST,
                        connectionMode = CollabConnectionMode.LOCAL_LAN,
                        roomCode = "",
                        roomName = cleanRoom,
                        localPeerId = host.hostPeerId,
                        hostAddresses = addrs,
                        tcpPort = actualPort,
                        pin = pin,
                        maxParticipants = host.maxParticipants,
                        peers = host.currentPeers(),
                        isConnecting = false,
                        rejectReason = null,
                        connectionFailed = false
                    )
                )
            }
        }.onFailure {
            runCatching { host.stop() }
            collabHost = null
            _uiState.update { state ->
                state.copy(
                    collabState = state.collabState.copy(
                        role = CollabRole.OFFLINE,
                        isConnecting = false,
                        connectionFailed = true
                    )
                )
            }
        }
    }

    fun startInternetCollabHost(
        displayName: String,
        roomName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        pin: String = "",
        isPublic: Boolean = false
    ) {
        leaveOrStopCollab()
        val cleanName = displayName.trim().ifBlank { "Host" }.take(24)
        if (_uiState.value.spenSettings.collabDisplayName != cleanName) {
            updateSPenSettings(_uiState.value.spenSettings.copy(collabDisplayName = cleanName))
        }
        val cleanRoom = roomName.trim().ifBlank { _uiState.value.document.name }.ifBlank { "SwayInk Room" }
        _uiState.update {
            it.copy(
                collabState = it.collabState.copy(
                    connectionMode = CollabConnectionMode.INTERNET_RELAY,
                    isConnecting = true,
                    rejectReason = null,
                    connectionFailed = false
                )
            )
        }

        val relayHost = CollabRelayHost(
            scope = viewModelScope,
            roomName = cleanRoom,
            hostDisplayName = cleanName,
            initialMaxParticipants = maxParticipants.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS),
            pin = pin.trim(),
            documentProvider = { _uiState.value.document },
            onPeersChanged = { peers, cap -> onCollabPeersChanged(peers, cap) },
            onRemoteCursor = { cursor -> onCollabRemoteCursor(cursor) },
            onRemoteLiveStroke = { peerId, layerId, stroke, isFinished ->
                onCollabRemoteLiveStroke(peerId, layerId, stroke, isFinished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                onCollabRemoteStrokeCommitted(frameIdx, layerId, peerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                onCollabRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, remoteDoc ->
                onCollabRemoteDocumentSync(remoteDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                onCollabRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                onCollabRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                onCollabRemoteAssetRequest(assetFileName)
            },
            onDisconnected = {
                viewModelScope.launch { resetCollabClientState() }
            }
        )
        collabRelayHost = relayHost
        collabJoinJob = viewModelScope.launch {
            val code = relayHost.start()
            if (code != null) {
                lanDiscovery.stop()
                clearHistoryAndCollabTracking()
                _uiState.update { state ->
                    state.copy(
                        canUndo = false,
                        canRedo = false,
                        collabState = state.collabState.copy(
                            role = CollabRole.HOST,
                            connectionMode = CollabConnectionMode.INTERNET_RELAY,
                            roomCode = code,
                            roomName = cleanRoom,
                            localPeerId = relayHost.hostPeerId,
                            hostAddresses = emptyList(),
                            pin = pin.trim(),
                            maxParticipants = relayHost.maxParticipants,
                            peers = relayHost.currentPeers(),
                            isConnecting = false,
                            rejectReason = null,
                            connectionFailed = false,
                            isPublic = false
                        )
                    )
                }
                if (isPublic) {
                    val settings = _uiState.value.spenSettings
                    val cfg = CommunityConfig(settings.resolvedCommunitySupabaseUrl(), settings.resolvedCommunitySupabaseAnonKey())
                    if (cfg.isConfigured) {
                        val doc = _uiState.value.document
                        val pubRes = publicRoomClient.publishPublicCollabRoom(
                            config = cfg,
                            roomCode = code,
                            roomName = cleanRoom,
                            hostName = cleanName,
                            currentCount = relayHost.currentPeers().size.coerceAtLeast(1),
                            maxParticipants = relayHost.maxParticipants,
                            hasPin = pin.trim().isNotEmpty(),
                            canvasWidth = doc.canvasWidth,
                            canvasHeight = doc.canvasHeight
                        )
                        if (pubRes.ok && pubRes.hostSecret.isNotBlank()) {
                            publicRoomCode = code
                            publicRoomHostSecret = pubRes.hostSecret
                            _uiState.update { st -> st.copy(collabState = st.collabState.copy(isPublic = true)) }
                            publicRoomHeartbeatJob?.cancel()
                            publicRoomHeartbeatJob = viewModelScope.launch {
                                while (collabRelayHost === relayHost) {
                                    delay(25_000L)
                                    if (collabRelayHost !== relayHost) break
                                    publicRoomClient.heartbeatPublicCollabRoom(
                                        config = cfg,
                                        roomCode = code,
                                        hostSecret = publicRoomHostSecret,
                                        currentCount = relayHost.currentPeers().size.coerceAtLeast(1),
                                        maxParticipants = relayHost.maxParticipants
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                relayHost.stop()
                collabRelayHost = null
                _uiState.update { state ->
                    state.copy(
                        collabState = state.collabState.copy(
                            role = CollabRole.OFFLINE,
                            isConnecting = false,
                            connectionFailed = true
                        )
                    )
                }
            }
        }
    }

    fun updateCollabMaxParticipants(newMax: Int) {
        collabHost?.updateMaxParticipants(newMax)
        collabRelayHost?.updateMaxParticipants(newMax)
    }

    fun joinInternetCollabRoom(
        displayName: String,
        roomCode: String,
        pin: String = ""
    ) {
        leaveOrStopCollab()
        val cleanName = displayName.trim().ifBlank { "Artist" }.take(24)
        if (_uiState.value.spenSettings.collabDisplayName != cleanName) {
            updateSPenSettings(_uiState.value.spenSettings.copy(collabDisplayName = cleanName))
        }
        _uiState.update {
            it.copy(
                collabState = it.collabState.copy(
                    connectionMode = CollabConnectionMode.INTERNET_RELAY,
                    isConnecting = true,
                    rejectReason = null,
                    connectionFailed = false
                )
            )
        }

        val relayClient = CollabRelayClient(
            scope = viewModelScope,
            rawRoomCode = roomCode,
            displayName = cleanName,
            pin = pin.trim(),
            onPeersChanged = { peers, cap -> onCollabPeersChanged(peers, cap) },
            onRemoteCursor = { cursor -> onCollabRemoteCursor(cursor) },
            onRemoteLiveStroke = { peerId, layerId, stroke, isFinished ->
                onCollabRemoteLiveStroke(peerId, layerId, stroke, isFinished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                onCollabRemoteStrokeCommitted(frameIdx, layerId, peerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                onCollabRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, remoteDoc ->
                onCollabRemoteDocumentSync(remoteDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                onCollabRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                onCollabRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                onCollabRemoteAssetRequest(assetFileName)
            },
            onDisconnected = {
                viewModelScope.launch { resetCollabClientState() }
            }
        )
        collabRelayClient = relayClient
        collabJoinJob = viewModelScope.launch {
            when (val outcome = relayClient.connect()) {
                is CollabConnectOutcome.Accepted -> {
                    lanDiscovery.stop()
                    clearHistoryAndCollabTracking()
                    val accepted = outcome.payload
                    val syncedDoc = accepted.document.copy(id = _uiState.value.document.id)
                    _uiState.update { state ->
                        state.copy(
                            document = syncedDoc,
                            canUndo = false,
                            canRedo = false,
                            collabState = state.collabState.copy(
                                role = CollabRole.GUEST,
                                connectionMode = CollabConnectionMode.INTERNET_RELAY,
                                roomCode = com.swayink.studio.core.collab.RelayDirectory.normalizeRoomCode(roomCode),
                                roomName = accepted.roomName,
                                localPeerId = accepted.assignedPeerId,
                                hostAddresses = emptyList(),
                                pin = pin.trim(),
                                maxParticipants = accepted.maxParticipants,
                                peers = accepted.peers,
                                isConnecting = false,
                                rejectReason = null,
                                connectionFailed = false
                            )
                        )
                    }
                    requestMissingAssetsForDocument(syncedDoc)
                }

                is CollabConnectOutcome.Rejected -> {
                    collabRelayClient = null
                    _uiState.update { state ->
                        state.copy(
                            collabState = state.collabState.copy(
                                role = CollabRole.OFFLINE,
                                isConnecting = false,
                                rejectReason = outcome.reason,
                                connectionFailed = false
                            )
                        )
                    }
                }

                is CollabConnectOutcome.Failed -> {
                    collabRelayClient = null
                    _uiState.update { state ->
                        state.copy(
                            collabState = state.collabState.copy(
                                role = CollabRole.OFFLINE,
                                isConnecting = false,
                                rejectReason = null,
                                connectionFailed = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun joinCollabRoom(
        displayName: String,
        hostAddress: String,
        port: Int = DEFAULT_COLLAB_PORT,
        pin: String = ""
    ) {
        leaveOrStopCollab()
        val cleanName = displayName.trim().ifBlank { "Artist" }.take(24)
        if (_uiState.value.spenSettings.collabDisplayName != cleanName) {
            updateSPenSettings(_uiState.value.spenSettings.copy(collabDisplayName = cleanName))
        }
        _uiState.update {
            it.copy(
                collabState = it.collabState.copy(
                    isConnecting = true,
                    rejectReason = null,
                    connectionFailed = false
                )
            )
        }

        val client = CollabRoomClient(
            scope = viewModelScope,
            hostAddress = hostAddress,
            port = port,
            displayName = cleanName,
            pin = pin,
            onPeersChanged = { peers, cap ->
                onCollabPeersChanged(peers, cap)
            },
            onRemoteCursor = { cursor ->
                onCollabRemoteCursor(cursor)
            },
            onRemoteLiveStroke = { peerId, layerId, stroke, isFinished ->
                onCollabRemoteLiveStroke(peerId, layerId, stroke, isFinished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                onCollabRemoteStrokeCommitted(frameIdx, layerId, peerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                onCollabRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, remoteDoc ->
                onCollabRemoteDocumentSync(remoteDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                onCollabRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                onCollabRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                onCollabRemoteAssetRequest(assetFileName)
            },
            onDisconnected = {
                viewModelScope.launch {
                    resetCollabClientState()
                }
            }
        )
        collabClient = client
        collabJoinJob = viewModelScope.launch {
            when (val outcome = client.connect()) {
                is CollabConnectOutcome.Accepted -> {
                    lanDiscovery.stop()
                    clearHistoryAndCollabTracking()
                    val accepted = outcome.payload
                    val syncedDoc = accepted.document.copy(id = _uiState.value.document.id)
                    _uiState.update { state ->
                        state.copy(
                            document = syncedDoc,
                            canUndo = false,
                            canRedo = false,
                            collabState = state.collabState.copy(
                                role = CollabRole.GUEST,
                                connectionMode = CollabConnectionMode.LOCAL_LAN,
                                roomCode = "",
                                roomName = accepted.roomName,
                                localPeerId = accepted.assignedPeerId,
                                hostAddresses = listOf(hostAddress.trim()),
                                tcpPort = port,
                                pin = pin,
                                maxParticipants = accepted.maxParticipants,
                                peers = accepted.peers,
                                isConnecting = false,
                                rejectReason = null,
                                connectionFailed = false
                            )
                        )
                    }
                    requestMissingAssetsForDocument(syncedDoc)
                }

                is CollabConnectOutcome.Rejected -> {
                    collabClient = null
                    _uiState.update { state ->
                        state.copy(
                            collabState = state.collabState.copy(
                                role = CollabRole.OFFLINE,
                                isConnecting = false,
                                rejectReason = outcome.reason,
                                connectionFailed = false
                            )
                        )
                    }
                }

                is CollabConnectOutcome.Failed -> {
                    collabClient = null
                    _uiState.update { state ->
                        state.copy(
                            collabState = state.collabState.copy(
                                role = CollabRole.OFFLINE,
                                isConnecting = false,
                                rejectReason = null,
                                connectionFailed = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun leaveOrStopCollab() {
        docSyncJob?.cancel()
        collabJoinJob?.cancel()
        publicRoomHeartbeatJob?.cancel()
        publicRoomHeartbeatJob = null
        val closingCode = publicRoomCode
        val closingSecret = publicRoomHostSecret
        publicRoomCode = ""
        publicRoomHostSecret = ""
        if (closingCode.isNotBlank() && closingSecret.isNotBlank()) {
            val settings = _uiState.value.spenSettings
            val cfg = CommunityConfig(settings.resolvedCommunitySupabaseUrl(), settings.resolvedCommunitySupabaseAnonKey())
            if (cfg.isConfigured) {
                viewModelScope.launch {
                    publicRoomClient.closePublicCollabRoom(cfg, closingCode, closingSecret)
                }
            }
        }
        collabHost?.stop()
        collabHost = null
        collabClient?.disconnect()
        collabClient = null
        collabRelayHost?.stop()
        collabRelayHost = null
        collabRelayClient?.disconnect()
        collabRelayClient = null
        resetCollabClientState()
    }

    private fun publishCollabLiveState() {
        _collabLiveState.value = CollabLiveVisualState(
            remoteCursors = remoteCursorMap.values.toList(),
            remoteLiveStrokes = remoteLiveStrokeMap.values.toList()
        )
    }

    private fun resetCollabClientState() {
        clearHistoryAndCollabTracking()
        lastLiveStrokeId = null
        lastLiveSentPointCount = 0
        requestedAssetsInFlight.clear()
        remoteCursorMap.clear()
        remoteLiveStrokeMap.clear()
        _collabLiveState.value = CollabLiveVisualState()
        _uiState.update { state ->
            state.copy(
                canUndo = false,
                canRedo = false,
                collabState = CollabSessionSnapshot(
                    discoveredRooms = state.collabState.discoveredRooms
                )
            )
        }
    }

    fun onLocalLiveStrokeUpdate(
        stroke: Stroke?,
        canvasX: Float,
        canvasY: Float,
        isDrawing: Boolean
    ) {
        val collab = _uiState.value.collabState
        if (!collab.isActive) return
        val activeLayerId = _uiState.value.document.activeLayer()?.id ?: return
        val now = System.currentTimeMillis()
        val isRelay = collab.connectionMode == CollabConnectionMode.INTERNET_RELAY

        if (!isDrawing || stroke == null) {
            lastLiveStrokeId = null
            lastLiveSentPointCount = 0
            lastRelayLiveStrokeSentMs = now
            sendCollabPacket(
                CollabPacket.LiveStrokePacket(
                    peerId = collab.localPeerId,
                    layerId = activeLayerId,
                    stroke = null,
                    isFinished = true
                )
            )
            if (!isRelay && now - lastRelayCursorSentMs >= 16L) {
                lastRelayCursorSentMs = now
                sendCollabPacket(
                    CollabPacket.CursorUpdate(
                        peerId = collab.localPeerId,
                        canvasX = canvasX,
                        canvasY = canvasY,
                        isDrawing = false,
                        brushSize = _uiState.value.brushSize
                    )
                )
            } else if (isRelay && now - lastRelayCursorSentMs >= 33L) {
                lastRelayCursorSentMs = now
                sendCollabPacket(
                    CollabPacket.CursorUpdate(
                        peerId = collab.localPeerId,
                        canvasX = canvasX,
                        canvasY = canvasY,
                        isDrawing = false,
                        brushSize = _uiState.value.brushSize
                    )
                )
            }
            return
        }

        val isNewStroke = stroke.id != lastLiveStrokeId || lastLiveSentPointCount == 0
        if (isNewStroke) {
            lastLiveStrokeId = stroke.id
            lastLiveSentPointCount = stroke.points.size
            lastRelayLiveStrokeSentMs = now
            lastRelayCursorSentMs = now
            sendCollabPacket(
                CollabPacket.CursorUpdate(
                    peerId = collab.localPeerId,
                    canvasX = canvasX,
                    canvasY = canvasY,
                    isDrawing = true,
                    brushSize = stroke.baseSize
                )
            )
            sendCollabPacket(
                CollabPacket.LiveStrokePacket(
                    peerId = collab.localPeerId,
                    layerId = activeLayerId,
                    stroke = stroke,
                    isFinished = false
                )
            )
            return
        }

        val minInterval = if (isRelay) 20L else 16L
        if (now - lastRelayLiveStrokeSentMs < minInterval) return
        val prevCount = lastLiveSentPointCount
        if (stroke.points.size <= prevCount) return

        val delta = stroke.points.subList(prevCount, stroke.points.size).toList()
        lastLiveSentPointCount = stroke.points.size
        lastRelayLiveStrokeSentMs = now
        lastRelayCursorSentMs = now
        sendCollabPacket(
            CollabPacket.LiveStrokeDeltaPacket(
                peerId = collab.localPeerId,
                layerId = activeLayerId,
                strokeId = stroke.id,
                points = delta,
                canvasX = canvasX,
                canvasY = canvasY,
                brushSize = stroke.baseSize
            )
        )
    }

    private fun sendCollabPacket(packet: CollabPacket) {
        collabHost?.broadcastFromHost(packet)
        collabClient?.send(packet)
        collabRelayHost?.broadcastFromHost(packet)
        collabRelayClient?.send(packet)
    }

    private fun scheduleDocumentSyncBroadcast(immediate: Boolean) {
        docSyncJob?.cancel()
        docSyncJob = viewModelScope.launch {
            if (!immediate) {
                delay(120L)
            }
            val collab = _uiState.value.collabState
            if (collab.isActive) {
                sendCollabPacket(
                    CollabPacket.DocumentSyncPacket(
                        peerId = collab.localPeerId,
                        document = _uiState.value.document
                    )
                )
            }
        }
    }

    private fun onCollabPeersChanged(peers: List<CollabPeer>, maxCap: Int) {
        val activeIds = peers.map { it.peerId }.toSet()
        remoteCursorMap.keys.retainAll(activeIds)
        remoteLiveStrokeMap.keys.retainAll(activeIds)
        publishCollabLiveState()
        _uiState.update { state ->
            state.copy(
                collabState = state.collabState.copy(
                    peers = peers,
                    maxParticipants = maxCap
                )
            )
        }
    }

    private fun onCollabRemoteCursor(cursor: RemoteCursorState) {
        remoteCursorMap[cursor.peerId] = cursor
        publishCollabLiveState()
    }

    private fun onCollabRemoteLiveStroke(
        peerId: String,
        layerId: String,
        stroke: Stroke?,
        isFinished: Boolean
    ) {
        if (isFinished || stroke == null) {
            remoteLiveStrokeMap.remove(peerId)
        } else {
            if (isRecentlyCommittedStroke(stroke.id)) return
            remoteLiveStrokeMap[peerId] = layerId to stroke
        }
        publishCollabLiveState()
    }

    private fun onCollabRemoteLiveStrokeDelta(
        peerId: String,
        layerId: String,
        strokeId: String,
        points: List<StrokePoint>,
        cursor: RemoteCursorState
    ) {
        remoteCursorMap[peerId] = cursor
        if (!isRecentlyCommittedStroke(strokeId) && points.isNotEmpty()) {
            val current = remoteLiveStrokeMap[peerId]
            if (current != null && current.second.id == strokeId) {
                remoteLiveStrokeMap[peerId] = layerId to current.second.copy(points = current.second.points + points)
            }
        }
        publishCollabLiveState()
    }

    private fun onCollabRemoteImageAsset(assetFileName: String, dataBase64: String) {
        if (!CollabAssetSanitizer.isValidAssetFileName(assetFileName) || dataBase64.isBlank()) return
        val projectId = _uiState.value.document.id
        if (projectId.isEmpty()) return
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { Base64.getDecoder().decode(dataBase64) }.getOrNull()
            } ?: return@launch
            val saved = projectRepo.saveImageAssetBytes(projectId, assetFileName, bytes)
            requestedAssetsInFlight.remove(assetFileName)
            if (saved) {
                imageCache.evict(projectId, assetFileName)
                renderer.clearLayerCache()
                _uiState.update { it.copy(assetRevision = it.assetRevision + 1) }
            }
        }
    }

    private fun onCollabRemoteAssetRequest(assetFileName: String) {
        if (!CollabAssetSanitizer.isValidAssetFileName(assetFileName)) return
        val projectId = _uiState.value.document.id
        if (projectId.isEmpty() || !projectRepo.hasImageAsset(projectId, assetFileName)) return
        viewModelScope.launch {
            val encoded = projectRepo.encodeAssetForCollab(projectId, assetFileName) ?: return@launch
            val (mime, b64) = encoded
            sendCollabPacket(
                CollabPacket.ImageAssetPacket(
                    peerId = _uiState.value.collabState.localPeerId,
                    assetFileName = assetFileName,
                    mimeType = mime,
                    dataBase64 = b64
                )
            )
        }
    }

    private fun requestMissingAssetsForDocument(doc: ProjectDocument) {
        val collab = _uiState.value.collabState
        if (!collab.isActive || doc.id.isEmpty()) return
        val now = System.currentTimeMillis()
        val missing = doc.frames
            .flatMap { it.layers }
            .mapNotNull { it.image?.assetFileName }
            .distinct()
            .filter { CollabAssetSanitizer.isValidAssetFileName(it) && !projectRepo.hasImageAsset(doc.id, it) }
        for (assetName in missing) {
            val lastReq = requestedAssetsInFlight[assetName]
            if (lastReq == null || now - lastReq >= 5_000L) {
                requestedAssetsInFlight[assetName] = now
                sendCollabPacket(
                    CollabPacket.AssetRequestPacket(
                        peerId = collab.localPeerId,
                        assetFileName = assetName
                    )
                )
            }
        }
    }

    private fun onCollabRemoteStrokeCommitted(
        frameIndex: Int,
        layerId: String,
        peerId: String,
        stroke: Stroke
    ) {
        var didRemoveLive = false
        if (peerId.isNotBlank()) {
            val currentLive = remoteLiveStrokeMap[peerId]
            if (currentLive != null && currentLive.second.id == stroke.id) {
                if (remoteLiveStrokeMap.remove(peerId, currentLive)) {
                    didRemoveLive = true
                }
            }
        } else {
            val it = remoteLiveStrokeMap.entries.iterator()
            while (it.hasNext()) {
                if (it.next().value.second.id == stroke.id) {
                    it.remove()
                    didRemoveLive = true
                }
            }
        }
        synchronized(documentLock) {
            recordCommittedStrokeIdLocked(stroke.id)
            _uiState.update { state ->
                val doc = state.document
                val safeFrameIdx = frameIndex.coerceIn(0, (doc.frames.size - 1).coerceAtLeast(0))
                val newFrames = doc.frames.mapIndexed { idx, frame ->
                    if (idx != safeFrameIdx) {
                        frame
                    } else {
                        val hasTarget = frame.layers.any { it.id == layerId }
                        val destLayerId = if (hasTarget) layerId else frame.layers.lastOrNull()?.id
                        frame.copy(
                            layers = frame.layers.map { layer ->
                                if (layer.id == destLayerId && layer.strokes.none { it.id == stroke.id }) {
                                    layer.copy(strokes = layer.strokes + stroke)
                                } else {
                                    layer
                                }
                            }
                        )
                    }
                }
                state.copy(
                    document = doc.copy(frames = newFrames),
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        if (didRemoveLive) {
            publishCollabLiveState()
        }
        if (_uiState.value.collabState.role == CollabRole.HOST) {
            scheduleAutosave()
        }
    }

    private fun onCollabRemoteUndoStroke(frameIndex: Int, layerId: String, strokeId: String) {
        synchronized(documentLock) {
            _uiState.update { state ->
                val doc = state.document
                val newFrames = doc.frames.mapIndexed { idx, frame ->
                    if (idx != frameIndex) {
                        frame
                    } else {
                        frame.copy(
                            layers = frame.layers.map { layer ->
                                if (layer.id == layerId) {
                                    layer.copy(strokes = layer.strokes.filterNot { it.id == strokeId })
                                } else {
                                    layer
                                }
                            }
                        )
                    }
                }
                state.copy(
                    document = doc.copy(frames = newFrames),
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        if (_uiState.value.collabState.role == CollabRole.HOST) {
            scheduleAutosave()
        }
    }

    private fun onCollabRemoteDocumentSync(remoteDoc: ProjectDocument) {
        var mergedForAssets: ProjectDocument? = null
        synchronized(documentLock) {
            _uiState.update { state ->
                val local = state.document
                val targetLayerExists = remoteDoc.frames
                    .getOrNull(local.activeFrameIndex.coerceIn(0, (remoteDoc.frames.size - 1).coerceAtLeast(0)))
                    ?.layers?.any { it.id == local.activeLayerId } == true
                val mergedDoc = remoteDoc.copy(
                    id = local.id,
                    activeFrameIndex = local.activeFrameIndex.coerceIn(0, (remoteDoc.frames.size - 1).coerceAtLeast(0)),
                    activeLayerId = if (targetLayerExists) {
                        local.activeLayerId
                    } else {
                        remoteDoc.frames.firstOrNull()?.layers?.lastOrNull()?.id ?: remoteDoc.activeLayerId
                    }
                )
                mergedForAssets = mergedDoc
                state.copy(
                    document = mergedDoc,
                    autosaveState = AutosaveState.DIRTY
                )
            }
        }
        mergedForAssets?.let { requestMissingAssetsForDocument(it) }
        if (_uiState.value.collabState.role == CollabRole.HOST) {
            scheduleAutosave()
        }
    }

    fun setShowThemeDialog(show: Boolean) {
        _uiState.update { it.copy(showThemeDialog = show) }
    }

    fun setShowLanguageDialog(show: Boolean) {
        _uiState.update { it.copy(showLanguageDialog = show) }
    }

    fun updateLanguage(language: AppLanguage) {
        updateSPenSettings(_uiState.value.spenSettings.copy(language = language))
    }

    fun updateTheme(preset: StudioThemePreset, darkTheme: Boolean) {
        val updated = _uiState.value.spenSettings.copy(themePreset = preset, darkTheme = darkTheme)
        updateSPenSettings(updated)
    }

    fun setCanvasBackground(colorArgb: Int, transparent: Boolean, recordUndo: Boolean = true) {
        applyDocumentChange(recordUndo = recordUndo) { doc ->
            doc.copy(backgroundColor = colorArgb, transparentBackground = transparent)
        }
    }

    fun updateSPenSettings(updated: SPenSettings) {
        val merged = buildSettingsWithBrushMemory(updated, _uiState.value)
        _uiState.update { it.copy(spenSettings = merged) }
        settingsSaveJob?.cancel()
        viewModelScope.launch {
            settingsRepo.save(merged)
        }
    }

    // --- Export ---

    fun openExportDialog() {
        _uiState.update { state ->
            val suggestedFormat = if (state.document.hasAnyMotion) {
                ExportFormat.MP4
            } else {
                ExportFormat.PNG
            }
            state.copy(
                showExportDialog = true,
                exportConfig = state.exportConfig.copy(
                    format = suggestedFormat,
                    fps = state.document.playbackFps,
                    includeTransparency = state.document.transparentBackground
                ),
                exportState = ExportState.Idle
            )
        }
    }

    fun closeExportDialog() {
        exportJob?.cancel()
        _uiState.update { it.copy(showExportDialog = false, exportState = ExportState.Idle) }
    }

    fun updateExportConfig(config: ExportConfig) {
        _uiState.update { it.copy(exportConfig = config) }
    }

    fun startExport() {
        val state = _uiState.value
        if (state.exportState is ExportState.Running) return
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _uiState.update { it.copy(exportState = ExportState.Running(0.02f, "Hazırlanıyor...")) }
            try {
                val result = exportManager.exportProject(
                    document = state.document,
                    config = state.exportConfig,
                    currentTimeSec = state.currentTimeSec
                ) { progress, msg ->
                    _uiState.update { it.copy(exportState = ExportState.Running(progress, msg)) }
                }
                _uiState.update { it.copy(exportState = result) }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Failed(
                            t.localizedMessage ?: "Dışa aktarma sırasında beklenmeyen bir hata oluştu"
                        )
                    )
                }
            }
        }
    }

    fun renameDocument(newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        applyDocumentChange(recordUndo = false) { it.copy(name = clean) }
    }

    // --- Helpers ---

    private fun updateCurrentFrame(
        doc: ProjectDocument,
        updater: (AnimationFrame) -> AnimationFrame
    ): ProjectDocument {
        val idx = doc.activeFrameIndex.coerceIn(0, (doc.frames.size - 1).coerceAtLeast(0))
        val newFrames = doc.frames.mapIndexed { i, frame ->
            if (i == idx) updater(frame) else frame
        }
        return doc.copy(frames = newFrames)
    }

    private fun updateActiveLayer(
        doc: ProjectDocument,
        updater: (DrawingLayer) -> DrawingLayer
    ): ProjectDocument {
        val targetId = doc.activeLayer()?.id ?: return doc
        return updateLayerById(doc, targetId, updater)
    }

    private fun updateLayerById(
        doc: ProjectDocument,
        layerId: String,
        updater: (DrawingLayer) -> DrawingLayer
    ): ProjectDocument {
        return updateCurrentFrame(doc) { frame ->
            frame.copy(
                layers = frame.layers.map { layer ->
                    if (layer.id == layerId) updater(layer) else layer
                }
            )
        }
    }
}
