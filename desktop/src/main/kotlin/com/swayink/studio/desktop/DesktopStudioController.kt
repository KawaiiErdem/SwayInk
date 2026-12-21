package com.swayink.studio.desktop

import com.swayink.studio.community.CommunityClient
import com.swayink.studio.community.CommunityConfig
import com.swayink.studio.community.CommunitySession
import com.swayink.studio.core.collab.CollabAssetSanitizer
import com.swayink.studio.core.collab.CollabConnectOutcome
import com.swayink.studio.core.collab.CollabConnectionMode
import com.swayink.studio.core.collab.CollabLiveVisualState
import com.swayink.studio.core.collab.CollabPacket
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
import com.swayink.studio.core.collab.RelayDirectory
import com.swayink.studio.core.collab.RemoteCursorState
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerImage
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.ProjectSummary
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.SavedBrushPreset
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.StrokeSmoother
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.core.engine.newStudioId
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

enum class DesktopEditorPanel {
    NONE,
    BRUSHES,
    COLOR,
    LAYERS,
    MOTION
}

enum class DesktopActiveTool {
    BRUSH,
    ERASER,
    EYEDROPPER
}

enum class DesktopSaveStatus {
    SAVED,
    SAVING,
    DIRTY
}

enum class DesktopGallerySort {
    UPDATED,
    NAME,
    CREATED
}

data class DesktopGalleryUiState(
    val projects: List<ProjectSummary> = emptyList(),
    val searchQuery: String = "",
    val sortMode: DesktopGallerySort = DesktopGallerySort.UPDATED,
    val isLoading: Boolean = true
)

sealed interface DesktopExportState {
    data object Idle : DesktopExportState
    data class Running(val progress: Float, val statusText: String) : DesktopExportState
    data class Completed(val format: ExportFormat, val outputFile: File) : DesktopExportState
    data class Failed(val message: String) : DesktopExportState
}

data class DesktopEditorUiState(
    val document: ProjectDocument? = null,
    val isLoading: Boolean = false,
    val saveStatus: DesktopSaveStatus = DesktopSaveStatus.SAVED,
    val activeTool: DesktopActiveTool = DesktopActiveTool.BRUSH,
    val selectedBrush: BrushType = BrushType.WIGGLE_INK,
    val lastDrawBrush: BrushType = BrushType.WIGGLE_INK,
    val lastEraserBrush: BrushType = BrushType.HARD_ERASER,
    val activeColorArgb: Int = 0xFF1A1A1D.toInt(),
    val brushSize: Float = 14f,
    val brushOpacity: Float = 1f,
    val wiggleIntensity: Float = 1f,
    val animSpeed: Float = 1f,
    val stabilization: Float = 0.35f,
    val openPanel: DesktopEditorPanel = DesktopEditorPanel.NONE,
    val showFrameStrip: Boolean = false,
    val showGrid: Boolean = false,
    val isPlaying: Boolean = true,
    val isEditingPivot: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val recentColors: List<Int> = listOf(
        0xFF1A1A1D.toInt(),
        0xFFE85A34.toInt(),
        0xFF3E7CB1.toInt(),
        0xFF5BB583.toInt(),
        0xFFF2C14E.toInt(),
        0xFFFFFFFF.toInt()
    ),
    val viewportFitCounter: Int = 0,
    val assetRevision: Int = 0
)

class DesktopStudioController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val storage = DesktopStorage()
    val imageCache = DesktopImageCache(storage)
    val renderer = DesktopSceneRenderer(imageCache)

    private val _settings = MutableStateFlow(SPenSettings())
    val settings: StateFlow<SPenSettings> = _settings.asStateFlow()

    private val _galleryState = MutableStateFlow(DesktopGalleryUiState())
    val galleryState: StateFlow<DesktopGalleryUiState> = _galleryState.asStateFlow()

    private val _editorState = MutableStateFlow(DesktopEditorUiState())
    val editorState: StateFlow<DesktopEditorUiState> = _editorState.asStateFlow()

    private val _collabState = MutableStateFlow(CollabSessionSnapshot())
    val collabState: StateFlow<CollabSessionSnapshot> = _collabState.asStateFlow()

    private val _collabLiveState = MutableStateFlow(CollabLiveVisualState())
    val collabLiveState: StateFlow<CollabLiveVisualState> = _collabLiveState.asStateFlow()

    private val _exportState = MutableStateFlow<DesktopExportState>(DesktopExportState.Idle)
    val exportState: StateFlow<DesktopExportState> = _exportState.asStateFlow()

    private val _updateState = MutableStateFlow<DesktopUpdateState>(DesktopUpdateState.Idle)
    val updateState: StateFlow<DesktopUpdateState> = _updateState.asStateFlow()

    private val undoStack = ArrayDeque<ProjectDocument>()
    private val redoStack = ArrayDeque<ProjectDocument>()
    private val maxHistorySteps = 60
    private val localAuthoredStrokeIds = ArrayDeque<String>()
    private val committedStrokeIds = LinkedHashSet<String>()
    private val maxTrackedCommittedIds = 512
    private val documentLock = Any()
    private val autosaveLock = Any()

    private var autosaveJob: Job? = null
    private var settingsSaveJob: Job? = null
    private var collabHost: CollabRoomHost? = null
    private var collabClient: CollabRoomClient? = null
    private var collabRelayHost: CollabRelayHost? = null
    private var collabRelayClient: CollabRelayClient? = null
    private var collabJoinJob: Job? = null
    private var lanDiscovery: LanRoomDiscovery? = null
    private var discoveryObserverJob: Job? = null
    private val publicRoomClient = CommunityClient()
    private var publicRoomHostSecret: String = ""
    private var publicRoomCode: String = ""
    private var publicRoomHeartbeatJob: Job? = null

    private val remoteLiveStrokeMap = ConcurrentHashMap<String, Pair<String, Stroke>>()
    private val remoteCursorMap = ConcurrentHashMap<String, RemoteCursorState>()
    private val requestedAssetsInFlight = ConcurrentHashMap<String, Long>()

    @Volatile
    private var lastCursorSentMs = 0L

    @Volatile
    private var lastLiveStrokeSentMs = 0L

    @Volatile
    private var lastLiveStrokeId: String? = null

    @Volatile
    private var lastLiveSentPointCount: Int = 0

    init {
        scope.launch {
            val loaded = storage.loadSettings()
            _settings.value = loaded
            applySavedSettingsToEditor(loaded)
            storage.ensureStarterProjectIfFirstRun(renderer)
            refreshProjects()
            if (loaded.updateRepoSlug.isNotBlank()) {
                checkForUpdates(silent = true)
            }
        }
    }

    private fun applySavedSettingsToEditor(s: SPenSettings) {
        val lastBrush = s.lastSelectedBrush
        val lastDraw = if (BrushCatalog.spec(s.lastDrawBrush).isEraser) BrushType.WIGGLE_INK else s.lastDrawBrush
        val spec = BrushCatalog.spec(lastBrush)
        val savedPreset = s.brushPresets[lastBrush]
        _editorState.update { state ->
            state.copy(
                selectedBrush = lastBrush,
                lastDrawBrush = lastDraw,
                activeTool = if (spec.isEraser) DesktopActiveTool.ERASER else DesktopActiveTool.BRUSH,
                brushSize = savedPreset?.size ?: spec.defaultSize,
                brushOpacity = savedPreset?.opacity ?: spec.defaultOpacity,
                wiggleIntensity = savedPreset?.wiggleIntensity ?: 1f,
                animSpeed = savedPreset?.animSpeed ?: 1f,
                stabilization = savedPreset?.stabilization ?: spec.defaultStabilization,
                activeColorArgb = s.savedActiveColorArgb ?: state.activeColorArgb,
                recentColors = if (s.savedRecentColors.isNotEmpty()) s.savedRecentColors else state.recentColors
            )
        }
    }

    fun refreshProjects() {
        scope.launch {
            _galleryState.update { it.copy(isLoading = true) }
            val list = storage.listProjects()
            _galleryState.update { it.copy(projects = list, isLoading = false) }
        }
    }

    fun setSearchQuery(query: String) {
        _galleryState.update { it.copy(searchQuery = query) }
    }

    fun setSortMode(sort: DesktopGallerySort) {
        _galleryState.update { it.copy(sortMode = sort) }
    }

    fun createProject(
        name: String,
        width: Int,
        height: Int,
        backgroundColor: Int,
        transparentBackground: Boolean,
        onOpened: (String) -> Unit
    ) {
        scope.launch {
            val doc = storage.createProject(name, width, height, backgroundColor, transparentBackground, renderer)
            refreshProjects()
            openProject(doc.id)
            onOpened(doc.id)
        }
    }

    fun openProject(projectId: String) {
        stopCollabSession()
        synchronized(documentLock) {
            undoStack.clear()
            redoStack.clear()
            localAuthoredStrokeIds.clear()
            committedStrokeIds.clear()
        }
        _editorState.update { it.copy(isLoading = true, document = null, openPanel = DesktopEditorPanel.NONE) }
        scope.launch {
            val doc = storage.loadProject(projectId)
            if (doc != null) {
                val safeDoc = if (doc.frames.isEmpty()) {
                    doc.copy(frames = listOf(AnimationFrame()))
                } else {
                    doc
                }
                _editorState.update {
                    it.copy(
                        document = safeDoc,
                        isLoading = false,
                        saveStatus = DesktopSaveStatus.SAVED,
                        isPlaying = true,
                        canUndo = false,
                        canRedo = false,
                        viewportFitCounter = it.viewportFitCounter + 1
                    )
                }
            } else {
                _editorState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun closeProjectAndReturnToGallery() {
        stopCollabSession()
        synchronized(autosaveLock) {
            autosaveJob?.cancel()
            autosaveJob = null
        }
        val doc = _editorState.value.document
        scope.launch {
            if (doc != null) {
                val thumb = withContext(Dispatchers.IO) {
                    renderer.renderThumbnailPngBytes(doc, maxDimension = 480)
                }
                storage.saveProject(doc, thumb)
            }
            _editorState.update { it.copy(document = null, openPanel = DesktopEditorPanel.NONE) }
            refreshProjects()
        }
    }

    fun deleteProject(projectId: String) {
        scope.launch {
            storage.deleteProject(projectId)
            refreshProjects()
        }
    }

    fun duplicateProject(projectId: String) {
        scope.launch {
            storage.duplicateProject(projectId, renderer)
            refreshProjects()
        }
    }

    fun renameProjectInGallery(projectId: String, newName: String) {
        scope.launch {
            storage.renameProject(projectId, newName)
            refreshProjects()
        }
    }

    fun setTheme(preset: StudioThemePreset, darkTheme: Boolean) {
        _settings.update { it.copy(themePreset = preset, darkTheme = darkTheme) }
        persistSettingsDebounced()
    }

    fun setLanguage(language: AppLanguage) {
        _settings.update { it.copy(language = language) }
        persistSettingsDebounced()
    }

    fun setCollabDisplayName(name: String) {
        _settings.update { it.copy(collabDisplayName = name.take(24)) }
        persistSettingsDebounced()
    }

    private fun persistSettingsDebounced() {
        settingsSaveJob?.cancel()
        val snapshot = _settings.value
        settingsSaveJob = scope.launch {
            delay(250)
            storage.saveSettings(snapshot)
        }
    }

    fun togglePanel(panel: DesktopEditorPanel) {
        _editorState.update {
            it.copy(openPanel = if (it.openPanel == panel) DesktopEditorPanel.NONE else panel)
        }
    }

    fun closePanel() {
        _editorState.update { it.copy(openPanel = DesktopEditorPanel.NONE) }
    }

    fun requestFitToScreen() {
        _editorState.update { it.copy(viewportFitCounter = it.viewportFitCounter + 1) }
    }

    fun togglePlayback() {
        _editorState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun toggleFrameStrip() {
        _editorState.update { it.copy(showFrameStrip = !it.showFrameStrip) }
    }

    fun toggleGrid() {
        _editorState.update { it.copy(showGrid = !it.showGrid) }
    }

    fun toggleEditingPivot() {
        _editorState.update { it.copy(isEditingPivot = !it.isEditingPivot) }
    }

    fun activateBrushTool() {
        val current = _editorState.value
        if (BrushCatalog.spec(current.selectedBrush).isEraser) {
            selectBrush(current.lastDrawBrush)
        } else {
            _editorState.update { it.copy(activeTool = DesktopActiveTool.BRUSH) }
        }
    }

    fun activateEraserTool() {
        val current = _editorState.value
        if (!BrushCatalog.spec(current.selectedBrush).isEraser) {
            selectBrush(current.lastEraserBrush)
        } else {
            _editorState.update { it.copy(activeTool = DesktopActiveTool.ERASER) }
        }
    }

    fun activateEyedropperTool() {
        _editorState.update {
            it.copy(
                activeTool = if (it.activeTool == DesktopActiveTool.EYEDROPPER) {
                    if (BrushCatalog.spec(it.selectedBrush).isEraser) DesktopActiveTool.ERASER else DesktopActiveTool.BRUSH
                } else {
                    DesktopActiveTool.EYEDROPPER
                }
            )
        }
    }

    fun selectBrush(brushType: BrushType) {
        saveCurrentBrushPreset()
        val spec = BrushCatalog.spec(brushType)
        val saved = _settings.value.brushPresets[brushType]
        _editorState.update { state ->
            state.copy(
                selectedBrush = brushType,
                lastDrawBrush = if (!spec.isEraser) brushType else state.lastDrawBrush,
                lastEraserBrush = if (spec.isEraser) brushType else state.lastEraserBrush,
                activeTool = if (spec.isEraser) DesktopActiveTool.ERASER else DesktopActiveTool.BRUSH,
                brushSize = saved?.size ?: spec.defaultSize,
                brushOpacity = saved?.opacity ?: spec.defaultOpacity,
                wiggleIntensity = saved?.wiggleIntensity ?: 1f,
                animSpeed = saved?.animSpeed ?: 1f,
                stabilization = saved?.stabilization ?: spec.defaultStabilization
            )
        }
        _settings.update {
            it.copy(
                lastSelectedBrush = brushType,
                lastDrawBrush = if (!spec.isEraser) brushType else it.lastDrawBrush
            )
        }
        persistSettingsDebounced()
    }

    private fun saveCurrentBrushPreset() {
        val s = _editorState.value
        val preset = SavedBrushPreset(
            size = s.brushSize,
            opacity = s.brushOpacity,
            wiggleIntensity = s.wiggleIntensity,
            animSpeed = s.animSpeed,
            stabilization = s.stabilization
        )
        _settings.update { cur ->
            cur.copy(brushPresets = cur.brushPresets + (s.selectedBrush to preset))
        }
    }

    fun setBrushSize(size: Float) {
        val spec = BrushCatalog.spec(_editorState.value.selectedBrush)
        val clamped = size.coerceIn(spec.minSize, spec.maxSize)
        _editorState.update { it.copy(brushSize = clamped) }
        saveCurrentBrushPreset()
        persistSettingsDebounced()
    }

    fun nudgeBrushSize(delta: Float) {
        setBrushSize(_editorState.value.brushSize + delta)
    }

    fun setBrushOpacity(opacity: Float) {
        _editorState.update { it.copy(brushOpacity = opacity.coerceIn(0.05f, 1f)) }
        saveCurrentBrushPreset()
        persistSettingsDebounced()
    }

    fun setWiggleIntensity(value: Float) {
        _editorState.update { it.copy(wiggleIntensity = value.coerceIn(0f, 3f)) }
        saveCurrentBrushPreset()
        persistSettingsDebounced()
    }

    fun setAnimSpeed(value: Float) {
        _editorState.update { it.copy(animSpeed = value.coerceIn(0.2f, 3f)) }
        saveCurrentBrushPreset()
        persistSettingsDebounced()
    }

    fun setStabilization(value: Float) {
        _editorState.update { it.copy(stabilization = value.coerceIn(0f, 0.9f)) }
        saveCurrentBrushPreset()
        persistSettingsDebounced()
    }

    fun setActiveColor(colorArgb: Int, addToRecent: Boolean = true) {
        val solid = colorArgb or 0xFF000000.toInt()
        _editorState.update { state ->
            val updatedRecent = if (addToRecent) {
                (listOf(solid) + state.recentColors.filter { it != solid }).take(10)
            } else {
                state.recentColors
            }
            val nextTool = if (state.activeTool == DesktopActiveTool.EYEDROPPER) DesktopActiveTool.BRUSH else state.activeTool
            state.copy(
                activeColorArgb = solid,
                recentColors = updatedRecent,
                activeTool = nextTool
            )
        }
        _settings.update {
            it.copy(
                savedActiveColorArgb = solid,
                savedRecentColors = _editorState.value.recentColors
            )
        }
        persistSettingsDebounced()
    }

    fun sampleColorAt(canvasX: Float, canvasY: Float, timeSec: Float) {
        val doc = _editorState.value.document ?: return
        val sampled = renderer.sampleCanvasPixel(doc, canvasX, canvasY, timeSec)
        setActiveColor(sampled, addToRecent = true)
    }

    fun setCanvasBackground(colorArgb: Int, transparent: Boolean) {
        mutateDocument(recordUndo = true) { doc ->
            doc.copy(backgroundColor = colorArgb, transparentBackground = transparent)
        }
    }

    fun renameCurrentProject(newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        mutateDocument(recordUndo = false) { it.copy(name = clean) }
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

    private fun clearCollabHistory() {
        synchronized(documentLock) {
            undoStack.clear()
            redoStack.clear()
            localAuthoredStrokeIds.clear()
            committedStrokeIds.clear()
        }
    }

    private fun pushUndoSnapshot(prevDoc: ProjectDocument) {
        if (undoStack.size >= maxHistorySteps) {
            undoStack.removeFirst()
        }
        undoStack.addLast(prevDoc)
        redoStack.clear()
    }

    private fun mutateDocument(
        recordUndo: Boolean,
        broadcastSync: Boolean = _collabState.value.isActive,
        transform: (ProjectDocument) -> ProjectDocument
    ) {
        var updatedDoc: ProjectDocument? = null
        val isCollab = _collabState.value.isActive
        synchronized(documentLock) {
            _editorState.update { state ->
                val current = state.document ?: return@update state
                val next = transform(current)
                if (next == current) return@update state
                if (recordUndo && !isCollab) {
                    pushUndoSnapshot(current)
                }
                updatedDoc = next
                state.copy(
                    document = next,
                    saveStatus = DesktopSaveStatus.DIRTY,
                    canUndo = if (isCollab) localAuthoredStrokeIds.isNotEmpty() else undoStack.isNotEmpty(),
                    canRedo = if (isCollab) false else redoStack.isNotEmpty()
                )
            }
        }
        val emitted = updatedDoc ?: return
        if (broadcastSync) {
            broadcastPacket(CollabPacket.DocumentSyncPacket(_collabState.value.localPeerId, emitted))
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        synchronized(autosaveLock) {
            autosaveJob?.cancel()
            autosaveJob = scope.launch {
                delay(800)
                val doc = _editorState.value.document ?: return@launch
                _editorState.update { it.copy(saveStatus = DesktopSaveStatus.SAVING) }
                val thumb = withContext(Dispatchers.IO) {
                    renderer.renderThumbnailPngBytes(doc, maxDimension = 480)
                }
                val saved = storage.saveProject(doc, thumb)
                _editorState.update { cur ->
                    if (cur.document?.id == saved.id) {
                        cur.copy(saveStatus = DesktopSaveStatus.SAVED)
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun buildStrokeTemplate(strokeId: String = newStudioId()): Stroke? {
        val s = _editorState.value
        val doc = s.document ?: return null
        val layer = doc.activeLayer() ?: return null
        if (layer.locked) return null
        val spec = BrushCatalog.spec(s.selectedBrush)
        return Stroke(
            id = strokeId,
            brushType = s.selectedBrush,
            colorArgb = s.activeColorArgb,
            baseSize = s.brushSize,
            opacity = s.brushOpacity,
            isEraser = spec.isEraser,
            pressureToSize = _settings.value.pressureToSize,
            pressureToOpacity = _settings.value.pressureToOpacity,
            wiggleIntensity = s.wiggleIntensity,
            animSpeed = s.animSpeed,
            createdOrder = doc.maxStrokeOrder() + 1L
        )
    }

    fun commitLocalStroke(rawStroke: Stroke, targetLayerId: String) {
        if (rawStroke.points.isEmpty()) return
        val simplifiedPoints = StrokeSmoother.simplifyStroke(rawStroke.points)
        var committedStroke: Stroke? = null
        var committedFrameIdx = 0
        var committedLayerId = targetLayerId
        val isCollab = _collabState.value.isActive

        synchronized(documentLock) {
            _editorState.update { state ->
                val doc = state.document ?: return@update state
                val activeIdx = doc.activeFrameIndex.coerceIn(0, (doc.frames.size - 1).coerceAtLeast(0))
                val frames = doc.frames.toMutableList()
                val frame = frames.getOrNull(activeIdx) ?: return@update state
                val destLayerId = if (frame.layers.any { it.id == targetLayerId }) {
                    targetLayerId
                } else {
                    frame.layers.lastOrNull()?.id
                } ?: return@update state
                val targetLayer = frame.layers.firstOrNull { it.id == destLayerId } ?: return@update state
                if (targetLayer.locked) return@update state

                val committed = rawStroke.copy(
                    points = simplifiedPoints,
                    createdOrder = doc.maxStrokeOrder() + 1L
                )
                val layers = frame.layers.map { layer ->
                    if (layer.id == destLayerId && !layer.locked) {
                        layer.copy(strokes = layer.strokes + committed)
                    } else {
                        layer
                    }
                }
                frames[activeIdx] = frame.copy(layers = layers)
                val nextDoc = doc.copy(frames = frames)
                if (!isCollab) {
                    pushUndoSnapshot(doc)
                }
                recordCommittedStrokeIdLocked(committed.id)
                if (localAuthoredStrokeIds.size >= maxHistorySteps) {
                    localAuthoredStrokeIds.removeFirst()
                }
                localAuthoredStrokeIds.addLast(committed.id)
                committedStroke = committed
                committedFrameIdx = activeIdx
                committedLayerId = destLayerId
                state.copy(
                    document = nextDoc,
                    saveStatus = DesktopSaveStatus.DIRTY,
                    canUndo = if (isCollab) localAuthoredStrokeIds.isNotEmpty() else undoStack.isNotEmpty(),
                    canRedo = if (isCollab) false else redoStack.isNotEmpty()
                )
            }
        }

        val emitted = committedStroke ?: return
        scheduleAutosave()
        if (_collabState.value.isActive) {
            val localId = _collabState.value.localPeerId
            sendLiveStrokeUpdate(committedLayerId, null, 0f, 0f, isFinished = true, force = true)
            broadcastPacket(CollabPacket.StrokeCommittedPacket(localId, committedFrameIdx, committedLayerId, emitted))
        }
    }

    fun undo() {
        if (_collabState.value.isActive) {
            val targetId = synchronized(documentLock) {
                localAuthoredStrokeIds.removeLastOrNull()
            } ?: return
            val doc = _editorState.value.document ?: return
            for (fIdx in doc.frames.indices) {
                for (layer in doc.frames[fIdx].layers) {
                    if (layer.strokes.any { it.id == targetId }) {
                        removeStrokeById(fIdx, layer.id, targetId)
                        broadcastPacket(
                            CollabPacket.UndoStrokePacket(
                                peerId = _collabState.value.localPeerId,
                                frameIndex = fIdx,
                                layerId = layer.id,
                                strokeId = targetId
                            )
                        )
                        return
                    }
                }
            }
            _editorState.update { it.copy(canUndo = synchronized(documentLock) { localAuthoredStrokeIds.isNotEmpty() }) }
            return
        }
        var didUndo = false
        synchronized(documentLock) {
            _editorState.update { state ->
                val doc = state.document ?: return@update state
                val prev = undoStack.removeLastOrNull() ?: return@update state
                redoStack.addLast(doc)
                didUndo = true
                state.copy(
                    document = prev,
                    saveStatus = DesktopSaveStatus.DIRTY,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty()
                )
            }
        }
        if (didUndo) {
            scheduleAutosave()
        }
    }

    fun redo() {
        if (_collabState.value.isActive) return
        var didRedo = false
        synchronized(documentLock) {
            _editorState.update { state ->
                val doc = state.document ?: return@update state
                val next = redoStack.removeLastOrNull() ?: return@update state
                undoStack.addLast(doc)
                didRedo = true
                state.copy(
                    document = next,
                    saveStatus = DesktopSaveStatus.DIRTY,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty()
                )
            }
        }
        if (didRedo) {
            scheduleAutosave()
        }
    }

    private fun removeStrokeById(frameIdx: Int, layerId: String, strokeId: String) {
        mutateDocument(recordUndo = false, broadcastSync = false) { d ->
            if (frameIdx !in d.frames.indices) return@mutateDocument d
            val frames = d.frames.toMutableList()
            val frame = frames[frameIdx]
            val layers = frame.layers.map { l ->
                if (l.id == layerId) l.copy(strokes = l.strokes.filterNot { it.id == strokeId }) else l
            }
            frames[frameIdx] = frame.copy(layers = layers)
            d.copy(frames = frames)
        }
    }

    // ---- Layers & Photos ----

    fun selectLayer(layerId: String) {
        mutateDocument(recordUndo = false, broadcastSync = false) { it.copy(activeLayerId = layerId) }
    }

    fun addLayer() {
        mutateDocument(recordUndo = true) { doc ->
            val frames = doc.frames.toMutableList()
            val f = frames.getOrNull(doc.activeFrameIndex) ?: return@mutateDocument doc
            val newLayer = DrawingLayer(name = "Katman ${f.layers.size + 1}")
            frames[doc.activeFrameIndex] = f.copy(layers = f.layers + newLayer)
            doc.copy(frames = frames, activeLayerId = newLayer.id)
        }
    }

    fun duplicateLayer(layerId: String) {
        mutateDocument(recordUndo = true) { doc ->
            val frames = doc.frames.toMutableList()
            val f = frames.getOrNull(doc.activeFrameIndex) ?: return@mutateDocument doc
            val idx = f.layers.indexOfFirst { it.id == layerId }
            if (idx < 0) return@mutateDocument doc
            val src = f.layers[idx]
            val copy = src.copy(
                id = newStudioId(),
                name = "${src.name} (2)",
                strokes = src.strokes.map { it.copy(id = newStudioId()) }
            )
            val updated = f.layers.toMutableList().apply { add(idx + 1, copy) }
            frames[doc.activeFrameIndex] = f.copy(layers = updated)
            doc.copy(frames = frames, activeLayerId = copy.id)
        }
    }

    fun deleteLayer(layerId: String) {
        mutateDocument(recordUndo = true) { doc ->
            val frames = doc.frames.toMutableList()
            val f = frames.getOrNull(doc.activeFrameIndex) ?: return@mutateDocument doc
            if (f.layers.size <= 1) return@mutateDocument doc
            val updated = f.layers.filterNot { it.id == layerId }
            frames[doc.activeFrameIndex] = f.copy(layers = updated)
            val nextActive = if (doc.activeLayerId == layerId) updated.last().id else doc.activeLayerId
            doc.copy(frames = frames, activeLayerId = nextActive)
        }
    }

    fun toggleLayerVisibility(layerId: String) {
        mutateDocument(recordUndo = true) { doc ->
            updateLayerInActiveFrame(doc, layerId) { it.copy(visible = !it.visible) }
        }
    }

    fun toggleLayerLock(layerId: String) {
        mutateDocument(recordUndo = false) { doc ->
            updateLayerInActiveFrame(doc, layerId) { it.copy(locked = !it.locked) }
        }
    }

    fun setLayerOpacity(layerId: String, opacity: Float) {
        mutateDocument(recordUndo = false) { doc ->
            updateLayerInActiveFrame(doc, layerId) { it.copy(opacity = opacity.coerceIn(0f, 1f)) }
        }
    }

    fun setLayerBlendMode(layerId: String, mode: LayerBlendMode) {
        mutateDocument(recordUndo = true) { doc ->
            updateLayerInActiveFrame(doc, layerId) { it.copy(blendMode = mode) }
        }
    }

    fun renameLayer(layerId: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        mutateDocument(recordUndo = false) { doc ->
            updateLayerInActiveFrame(doc, layerId) { it.copy(name = clean) }
        }
    }

    fun moveLayer(layerId: String, delta: Int) {
        mutateDocument(recordUndo = true) { doc ->
            val frames = doc.frames.toMutableList()
            val f = frames.getOrNull(doc.activeFrameIndex) ?: return@mutateDocument doc
            val idx = f.layers.indexOfFirst { it.id == layerId }
            val target = (idx + delta).coerceIn(0, f.layers.lastIndex)
            if (idx < 0 || idx == target) return@mutateDocument doc
            val list = f.layers.toMutableList()
            val item = list.removeAt(idx)
            list.add(target, item)
            frames[doc.activeFrameIndex] = f.copy(layers = list)
            doc.copy(frames = frames)
        }
    }

    fun importPhotoLayer(file: File) {
        val doc = _editorState.value.document ?: return
        scope.launch {
            val imported = storage.importImageFromFile(doc.id, file) ?: return@launch
            val fitScale = minOf(
                (doc.canvasWidth * 0.85f) / imported.width.toFloat(),
                (doc.canvasHeight * 0.85f) / imported.height.toFloat(),
                1f
            )
            val drawW = imported.width * fitScale
            val drawH = imported.height * fitScale
            val layerImage = LayerImage(
                assetFileName = imported.assetFileName,
                x = (doc.canvasWidth - drawW) * 0.5f,
                y = (doc.canvasHeight - drawH) * 0.5f,
                width = drawW,
                height = drawH
            )
            if (_collabState.value.isActive) {
                val encoded = storage.encodeAssetForCollab(doc.id, imported.assetFileName)
                if (encoded != null) {
                    val (mime, b64) = encoded
                    broadcastPacket(
                        CollabPacket.ImageAssetPacket(
                            peerId = _collabState.value.localPeerId,
                            assetFileName = imported.assetFileName,
                            mimeType = mime,
                            dataBase64 = b64
                        )
                    )
                }
            }
            mutateDocument(recordUndo = true) { cur ->
                val frames = cur.frames.toMutableList()
                val f = frames.getOrNull(cur.activeFrameIndex) ?: return@mutateDocument cur
                val photoLayer = DrawingLayer(
                    name = file.nameWithoutExtension.take(24).ifBlank { "Fotoğraf" },
                    image = layerImage
                )
                val nextLayers = listOf(photoLayer) + f.layers
                frames[cur.activeFrameIndex] = f.copy(layers = nextLayers)
                cur.copy(frames = frames, activeLayerId = photoLayer.id)
            }
        }
    }

    fun removeLayerImage(layerId: String) {
        mutateDocument(recordUndo = true) { doc ->
            updateLayerInActiveFrame(doc, layerId) { it.copy(image = null) }
        }
    }

    fun updateLayerImage(layerId: String, transform: (LayerImage) -> LayerImage) {
        mutateDocument(recordUndo = false) { doc ->
            updateLayerInActiveFrame(doc, layerId) { layer ->
                val img = layer.image ?: return@updateLayerInActiveFrame layer
                layer.copy(image = transform(img))
            }
        }
    }

    private fun updateLayerInActiveFrame(
        doc: ProjectDocument,
        layerId: String,
        transform: (DrawingLayer) -> DrawingLayer
    ): ProjectDocument {
        val frames = doc.frames.toMutableList()
        val f = frames.getOrNull(doc.activeFrameIndex) ?: return doc
        val updated = f.layers.map { if (it.id == layerId) transform(it) else it }
        frames[doc.activeFrameIndex] = f.copy(layers = updated)
        return doc.copy(frames = frames)
    }

    // ---- Frames ----

    fun selectFrame(index: Int) {
        mutateDocument(recordUndo = false, broadcastSync = false) { doc ->
            val safe = index.coerceIn(0, doc.frames.lastIndex)
            val layers = doc.frames[safe].layers
            val nextLayerId = layers.firstOrNull { it.id == doc.activeLayerId }?.id ?: layers.lastOrNull()?.id ?: ""
            doc.copy(activeFrameIndex = safe, activeLayerId = nextLayerId)
        }
    }

    fun addFrame() {
        mutateDocument(recordUndo = true) { doc ->
            val newLayer = DrawingLayer(name = "Katman 1")
            val newFrame = AnimationFrame(layers = listOf(newLayer))
            val insertAt = (doc.activeFrameIndex + 1).coerceIn(0, doc.frames.size)
            val list = doc.frames.toMutableList().apply { add(insertAt, newFrame) }
            doc.copy(frames = list, activeFrameIndex = insertAt, activeLayerId = newLayer.id)
        }
    }

    fun duplicateFrame(index: Int) {
        mutateDocument(recordUndo = true) { doc ->
            val src = doc.frames.getOrNull(index) ?: return@mutateDocument doc
            val dupLayers = src.layers.map { l ->
                l.copy(id = newStudioId(), strokes = l.strokes.map { s -> s.copy(id = newStudioId()) })
            }
            val dupFrame = AnimationFrame(layers = dupLayers)
            val insertAt = (index + 1).coerceIn(0, doc.frames.size)
            val list = doc.frames.toMutableList().apply { add(insertAt, dupFrame) }
            doc.copy(frames = list, activeFrameIndex = insertAt, activeLayerId = dupLayers.last().id)
        }
    }

    fun deleteFrame(index: Int) {
        mutateDocument(recordUndo = true) { doc ->
            if (doc.frames.size <= 1) return@mutateDocument doc
            val list = doc.frames.toMutableList().apply { removeAt(index.coerceIn(0, lastIndex)) }
            val nextIdx = doc.activeFrameIndex.coerceIn(0, list.lastIndex)
            val nextLayer = list[nextIdx].layers.lastOrNull()?.id ?: ""
            doc.copy(frames = list, activeFrameIndex = nextIdx, activeLayerId = nextLayer)
        }
    }

    fun toggleOnionSkin() {
        mutateDocument(recordUndo = false, broadcastSync = false) {
            it.copy(onionSkinEnabled = !it.onionSkinEnabled)
        }
    }

    // ---- Motion ----

    fun updateActiveLayerMotion(transform: (LayerMotion) -> LayerMotion) {
        val doc = _editorState.value.document ?: return
        val activeId = doc.activeLayerId
        mutateDocument(recordUndo = true) { cur ->
            updateLayerInActiveFrame(cur, activeId) { it.copy(motion = transform(it.motion)) }
        }
    }

    fun updateActiveLayerMotionLive(transform: (LayerMotion) -> LayerMotion) {
        val doc = _editorState.value.document ?: return
        val activeId = doc.activeLayerId
        mutateDocument(recordUndo = false) { cur ->
            updateLayerInActiveFrame(cur, activeId) { it.copy(motion = transform(it.motion)) }
        }
    }

    fun setCustomPivot(canvasX: Float, canvasY: Float) {
        updateActiveLayerMotionLive {
            it.copy(pivotMode = PivotMode.CUSTOM, pivotX = canvasX, pivotY = canvasY)
        }
    }

    fun addMotionEffect(type: MotionEffectType) {
        updateActiveLayerMotion { m ->
            val effect = LayerTransformEffect(type = type, enabled = true, intensity = type.defaultIntensity)
            m.copy(effects = m.effects + effect)
        }
    }

    fun removeMotionEffect(effectId: String) {
        updateActiveLayerMotion { m ->
            m.copy(effects = m.effects.filterNot { it.id == effectId })
        }
    }

    fun updateMotionEffect(effectId: String, transform: (LayerTransformEffect) -> LayerTransformEffect) {
        updateActiveLayerMotionLive { m ->
            m.copy(effects = m.effects.map { if (it.id == effectId) transform(it) else it })
        }
    }

    fun setLoopDuration(seconds: Float) {
        mutateDocument(recordUndo = false) {
            it.copy(loopDurationSec = seconds.coerceIn(0.5f, 8.0f))
        }
    }

    // ---- Desktop In-App Updater ----

    fun setUpdateRepoSlug(slug: String) {
        _settings.update { it.copy(updateRepoSlug = slug.trim()) }
        persistSettingsDebounced()
    }

    // ---- Community (Supabase + Gemini Moderation) ----

    fun saveTemplateCatalogUrl(url: String) {
        _settings.update { it.copy(templateCatalogUrl = url.trim()) }
        persistSettingsDebounced()
    }

    fun openProjectFromTemplate(title: String, pngBytes: ByteArray, width: Int, height: Int) {
        if (pngBytes.isEmpty()) return
        val safeW = width.coerceIn(512, 2048)
        val safeH = height.coerceIn(512, 2048)
        scope.launch {
            val doc = storage.createProject(
                name = title.take(40).ifBlank { "Şablon" },
                width = safeW,
                height = safeH,
                backgroundColor = 0xFFFFFFFF.toInt(),
                transparentBackground = false,
                renderer = renderer
            )
            val tmpFile = withContext(Dispatchers.IO) {
                File.createTempFile("swayink_tpl_", ".png").apply {
                    writeBytes(pngBytes)
                }
            }
            val imported = storage.importImageFromFile(doc.id, tmpFile)
            tmpFile.delete()
            val finalDoc = if (imported != null) {
                val fitScale = minOf(
                    (safeW * 0.9f) / imported.width.coerceAtLeast(1).toFloat(),
                    (safeH * 0.9f) / imported.height.coerceAtLeast(1).toFloat()
                )
                val dw = imported.width * fitScale
                val dh = imported.height * fitScale
                val tplLayer = DrawingLayer(
                    name = title.take(24).ifBlank { "Şablon" },
                    image = LayerImage(
                        assetFileName = imported.assetFileName,
                        x = (safeW - dw) * 0.5f,
                        y = (safeH - dh) * 0.5f,
                        width = dw,
                        height = dh,
                        opacity = 0.9f
                    )
                )
                val frame = doc.currentFrame()
                val layers = frame.layers.toMutableList().apply { add(0, tplLayer) }
                val updated = doc.copy(frames = listOf(frame.copy(layers = layers)))
                val thumb = renderer.renderThumbnailPngBytes(updated, maxDimension = 480)
                storage.saveProject(updated, thumb)
                updated
            } else {
                doc
            }
            refreshProjects()
            openProject(finalDoc.id)
        }
    }

    fun saveCommunityConfig(supabaseUrl: String, anonKey: String) {
        _settings.update {
            it.copy(
                communitySupabaseUrl = supabaseUrl.trim().trimEnd('/'),
                communitySupabaseAnonKey = anonKey.trim()
            )
        }
        persistSettingsDebounced()
    }

    fun saveCommunitySession(session: CommunitySession) {
        _settings.update {
            it.copy(
                communityAccessToken = session.accessToken,
                communityRefreshToken = session.refreshToken,
                communityUserId = session.userId,
                communityDisplayName = session.displayName.trim().take(32),
                communityEmail = session.email.trim(),
                communityIsAnonymous = session.isAnonymous
            )
        }
        persistSettingsDebounced()
    }

    fun clearCommunitySession() {
        _settings.update {
            it.copy(
                communityAccessToken = "",
                communityRefreshToken = "",
                communityUserId = "",
                communityEmail = "",
                communityIsAnonymous = true
            )
        }
        persistSettingsDebounced()
    }

    fun importCommunityRemix(remoteDoc: ProjectDocument, onOpened: () -> Unit = {}) {
        scope.launch {
            val freshDoc = remoteDoc.copy(
                id = newStudioId(),
                name = "${remoteDoc.name.ifBlank { "Remix" }} (Remix)".take(60),
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            val saved = withContext(Dispatchers.IO) {
                val thumb = renderer.renderThumbnailPngBytes(freshDoc, maxDimension = 480)
                storage.saveProject(freshDoc, thumb)
            }
            refreshProjects()
            openProject(saved.id)
            onOpened()
        }
    }

    suspend fun exportBytesForCommunity(
        document: ProjectDocument,
        asGif: Boolean,
        timeSec: Float,
        includeProjectJson: Boolean
    ): Pair<ByteArray, String?> = withContext(Dispatchers.IO) {
        val maxDim = if (asGif) 720 else 1280
        val maxEdge = maxOf(document.canvasWidth, document.canvasHeight).coerceAtLeast(1)
        val scalePct = ((maxDim.toFloat() / maxEdge.toFloat()) * 100f).roundToInt().coerceIn(25, 100)
        val cfg = ExportConfig(
            format = if (asGif) ExportFormat.GIF else ExportFormat.PNG,
            scalePercent = scalePct,
            fps = 10,
            includeTransparency = false
        )
        val media = renderer.exportToBytes(document, cfg, timeSec)
        val projJson = if (includeProjectJson) {
            runCatching { DesktopJson.codec.encodeToString(document) }.getOrNull()
        } else {
            null
        }
        media to projJson
    }

    fun checkForUpdates(silent: Boolean = false) {
        val repoSlug = _settings.value.updateRepoSlug
        if (repoSlug.isBlank()) {
            if (!silent) _updateState.value = DesktopUpdateState.RepoNotConfigured
            return
        }
        if (_updateState.value is DesktopUpdateState.Checking ||
            _updateState.value is DesktopUpdateState.Downloading
        ) {
            return
        }
        if (!silent) {
            _updateState.value = DesktopUpdateState.Checking
        }
        scope.launch {
            val result = DesktopUpdater.checkLatestRelease(repoSlug, DESKTOP_APP_VERSION)
            if (silent && result !is DesktopUpdateState.Available) {
                if (_updateState.value is DesktopUpdateState.Checking) {
                    _updateState.value = DesktopUpdateState.Idle
                }
                return@launch
            }
            _updateState.value = result
        }
    }

    fun downloadAndApplyUpdate() {
        val avail = _updateState.value as? DesktopUpdateState.Available ?: return
        _updateState.value = DesktopUpdateState.Downloading(
            tagName = avail.tagName,
            progress = 0f,
            downloadedBytes = 0L,
            totalBytes = avail.sizeBytes
        )
        scope.launch {
            val result = DesktopUpdater.downloadAndApply(avail) { dl, total ->
                val p = if (total > 0L) (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _updateState.value = DesktopUpdateState.Downloading(
                    tagName = avail.tagName,
                    progress = p,
                    downloadedBytes = dl,
                    totalBytes = total
                )
            }
            _updateState.value = result
        }
    }

    fun resetUpdateState() {
        if (_updateState.value !is DesktopUpdateState.Downloading) {
            _updateState.value = DesktopUpdateState.Idle
        }
    }

    // ---- Cross-Platform Co-Draw (2-8 Participants, Default 4) ----

    private suspend fun openBlankProjectForCollab(roomTitle: String) {
        stopCollabSession()
        synchronized(documentLock) {
            undoStack.clear()
            redoStack.clear()
            localAuthoredStrokeIds.clear()
            committedStrokeIds.clear()
        }
        val doc = storage.createProject(
            name = roomTitle,
            width = 1920,
            height = 1200,
            backgroundColor = 0xFFFCF9F2.toInt(),
            transparentBackground = false,
            renderer = renderer
        )
        refreshProjects()
        val safeDoc = if (doc.frames.isEmpty()) doc.copy(frames = listOf(AnimationFrame())) else doc
        _editorState.update {
            it.copy(
                document = safeDoc,
                isLoading = false,
                saveStatus = DesktopSaveStatus.SAVED,
                isPlaying = true,
                canUndo = false,
                canRedo = false,
                openPanel = DesktopEditorPanel.NONE,
                viewportFitCounter = it.viewportFitCounter + 1
            )
        }
    }

    fun hostInternetCollabFromGallery(
        displayName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        pin: String = "",
        isPublic: Boolean = false
    ) {
        scope.launch {
            val title = "Co-Draw (${displayName.trim().ifBlank { "Host" }})"
            openBlankProjectForCollab(title)
            hostInternetCollabRoom(displayName, maxParticipants, pin, isPublic)
        }
    }

    fun joinInternetCollabFromGallery(
        roomCode: String,
        displayName: String,
        pin: String = ""
    ) {
        scope.launch {
            openBlankProjectForCollab("Co-Draw ${roomCode.trim().uppercase()}")
            joinInternetCollabRoom(roomCode, displayName, pin)
        }
    }

    fun hostLanCollabFromGallery(
        displayName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        pin: String = ""
    ) {
        scope.launch {
            val title = "Co-Draw (${displayName.trim().ifBlank { "Host" }})"
            openBlankProjectForCollab(title)
            hostCollabRoom(displayName, maxParticipants, pin)
        }
    }

    fun joinLanCollabFromGallery(
        hostAddress: String,
        port: Int = DEFAULT_COLLAB_PORT,
        displayName: String,
        pin: String = ""
    ) {
        scope.launch {
            openBlankProjectForCollab("Co-Draw LAN")
            joinCollabRoom(hostAddress, port, displayName, pin)
        }
    }

    fun hostCollabRoom(
        displayName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        pin: String = ""
    ) {
        val doc = _editorState.value.document ?: return
        stopCollabSession()
        clearCollabHistory()
        _editorState.update { it.copy(canUndo = false, canRedo = false) }
        val cleanName = displayName.trim().ifBlank { "Host" }.take(24)
        setCollabDisplayName(cleanName)
        val clampedMax = maxParticipants.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS)
        val hostIps = NetworkAddressHelper.findLocalIpv4Addresses()

        val host = CollabRoomHost(
            scope = scope,
            roomName = doc.name,
            hostDisplayName = cleanName,
            initialMaxParticipants = clampedMax,
            configuredPort = DEFAULT_COLLAB_PORT,
            pin = pin.trim(),
            documentProvider = { _editorState.value.document ?: doc },
            onPeersChanged = { peers, cap ->
                _collabState.update { it.copy(peers = peers, maxParticipants = cap) }
                pruneDisconnectedPeers(peers.map { p -> p.peerId }.toSet())
            },
            onRemoteCursor = { handleRemoteCursor(it) },
            onRemoteLiveStroke = { peerId, layerId, stroke, finished ->
                handleRemoteLiveStroke(peerId, layerId, stroke, finished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(peerId, frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                handleRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                handleRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                handleRemoteAssetRequest(assetFileName)
            }
        )

        val port = runCatching { host.start() }.getOrElse {
            _collabState.update { it.copy(connectionFailed = true) }
            return
        }
        collabHost = host
        _collabState.update {
            it.copy(
                role = CollabRole.HOST,
                connectionMode = CollabConnectionMode.LOCAL_LAN,
                roomCode = "",
                roomName = doc.name,
                localPeerId = host.hostPeerId,
                hostAddresses = hostIps,
                tcpPort = port,
                pin = pin.trim(),
                maxParticipants = clampedMax,
                peers = host.currentPeers(),
                rejectReason = null,
                connectionFailed = false,
                isConnecting = false
            )
        }
    }

    fun hostInternetCollabRoom(
        displayName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        pin: String = "",
        isPublic: Boolean = false
    ) {
        val doc = _editorState.value.document ?: return
        stopCollabSession()
        clearCollabHistory()
        _editorState.update { it.copy(canUndo = false, canRedo = false) }
        val cleanName = displayName.trim().ifBlank { "Host" }.take(24)
        setCollabDisplayName(cleanName)
        val clampedMax = maxParticipants.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS)
        _collabState.update {
            it.copy(
                connectionMode = CollabConnectionMode.INTERNET_RELAY,
                isConnecting = true,
                rejectReason = null,
                connectionFailed = false
            )
        }

        val relayHost = CollabRelayHost(
            scope = scope,
            roomName = doc.name,
            hostDisplayName = cleanName,
            initialMaxParticipants = clampedMax,
            pin = pin.trim(),
            documentProvider = { _editorState.value.document ?: doc },
            onPeersChanged = { peers, cap ->
                _collabState.update { it.copy(peers = peers, maxParticipants = cap) }
                pruneDisconnectedPeers(peers.map { p -> p.peerId }.toSet())
            },
            onRemoteCursor = { handleRemoteCursor(it) },
            onRemoteLiveStroke = { peerId, layerId, stroke, finished ->
                handleRemoteLiveStroke(peerId, layerId, stroke, finished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(peerId, frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                handleRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                handleRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                handleRemoteAssetRequest(assetFileName)
            },
            onDisconnected = {
                collabRelayHost = null
                clearLiveVisualState()
                _collabState.update { cur ->
                    CollabSessionSnapshot(discoveredRooms = cur.discoveredRooms)
                }
            }
        )
        collabRelayHost = relayHost
        collabJoinJob = scope.launch {
            val code = relayHost.start()
            if (code != null) {
                _collabState.update {
                    it.copy(
                        role = CollabRole.HOST,
                        connectionMode = CollabConnectionMode.INTERNET_RELAY,
                        roomCode = code,
                        roomName = doc.name,
                        localPeerId = relayHost.hostPeerId,
                        hostAddresses = emptyList(),
                        pin = pin.trim(),
                        maxParticipants = relayHost.maxParticipants,
                        peers = relayHost.currentPeers(),
                        rejectReason = null,
                        connectionFailed = false,
                        isConnecting = false,
                        isPublic = false
                    )
                }
                if (isPublic) {
                    val curSettings = _settings.value
                    val cfg = CommunityConfig(
                        curSettings.resolvedCommunitySupabaseUrl(),
                        curSettings.resolvedCommunitySupabaseAnonKey()
                    )
                    if (cfg.isConfigured) {
                        val pubRes = publicRoomClient.publishPublicCollabRoom(
                            config = cfg,
                            roomCode = code,
                            roomName = doc.name,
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
                            _collabState.update { it.copy(isPublic = true) }
                            publicRoomHeartbeatJob?.cancel()
                            publicRoomHeartbeatJob = scope.launch {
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
                _collabState.update { it.copy(isConnecting = false, connectionFailed = true) }
            }
        }
    }

    fun updateCollabMaxParticipants(newMax: Int) {
        val clamped = newMax.coerceIn(MIN_COLLAB_PARTICIPANTS, MAX_COLLAB_PARTICIPANTS)
        collabHost?.updateMaxParticipants(clamped)
        collabRelayHost?.updateMaxParticipants(clamped)
        _collabState.update { it.copy(maxParticipants = clamped) }
    }

    fun joinInternetCollabRoom(
        roomCode: String,
        displayName: String,
        pin: String = ""
    ) {
        stopCollabSession()
        val cleanName = displayName.trim().ifBlank { "Artist" }.take(24)
        setCollabDisplayName(cleanName)
        _collabState.update {
            it.copy(
                connectionMode = CollabConnectionMode.INTERNET_RELAY,
                isConnecting = true,
                rejectReason = null,
                connectionFailed = false
            )
        }

        val relayClient = CollabRelayClient(
            scope = scope,
            rawRoomCode = roomCode,
            displayName = cleanName,
            pin = pin.trim(),
            onPeersChanged = { peers, cap ->
                _collabState.update { it.copy(peers = peers, maxParticipants = cap) }
                pruneDisconnectedPeers(peers.map { p -> p.peerId }.toSet())
            },
            onRemoteCursor = { handleRemoteCursor(it) },
            onRemoteLiveStroke = { peerId, layerId, stroke, finished ->
                handleRemoteLiveStroke(peerId, layerId, stroke, finished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(peerId, frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                handleRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                handleRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                handleRemoteAssetRequest(assetFileName)
            },
            onDisconnected = { _ ->
                collabRelayClient = null
                clearLiveVisualState()
                _collabState.update { cur ->
                    CollabSessionSnapshot(discoveredRooms = cur.discoveredRooms)
                }
            }
        )
        collabRelayClient = relayClient

        collabJoinJob = scope.launch {
            when (val outcome = relayClient.connect()) {
                is CollabConnectOutcome.Accepted -> {
                    val payload = outcome.payload
                    clearCollabHistory()
                    val mergedDoc = payload.document.copy(id = _editorState.value.document?.id ?: payload.document.id)
                    _editorState.update {
                        it.copy(
                            document = mergedDoc,
                            saveStatus = DesktopSaveStatus.DIRTY,
                            canUndo = false,
                            canRedo = false,
                            viewportFitCounter = it.viewportFitCounter + 1
                        )
                    }
                    _collabState.update { cur ->
                        cur.copy(
                            role = CollabRole.GUEST,
                            connectionMode = CollabConnectionMode.INTERNET_RELAY,
                            roomCode = RelayDirectory.normalizeRoomCode(roomCode),
                            roomName = payload.roomName,
                            localPeerId = payload.assignedPeerId,
                            hostAddresses = emptyList(),
                            pin = pin.trim(),
                            maxParticipants = payload.maxParticipants,
                            peers = payload.peers,
                            isConnecting = false,
                            rejectReason = null,
                            connectionFailed = false
                        )
                    }
                    requestMissingAssetsForDocument(mergedDoc)
                }

                is CollabConnectOutcome.Rejected -> {
                    collabRelayClient = null
                    _collabState.update { it.copy(isConnecting = false, rejectReason = outcome.reason) }
                }

                is CollabConnectOutcome.Failed -> {
                    collabRelayClient = null
                    _collabState.update { it.copy(isConnecting = false, connectionFailed = true) }
                }
            }
        }
    }

    fun joinCollabRoom(
        hostAddress: String,
        port: Int = DEFAULT_COLLAB_PORT,
        displayName: String,
        pin: String = ""
    ) {
        stopCollabSession()
        val cleanName = displayName.trim().ifBlank { "Artist" }.take(24)
        setCollabDisplayName(cleanName)
        _collabState.update {
            it.copy(
                isConnecting = true,
                rejectReason = null,
                connectionFailed = false
            )
        }

        val client = CollabRoomClient(
            scope = scope,
            hostAddress = hostAddress.trim(),
            port = port,
            displayName = cleanName,
            pin = pin.trim(),
            onPeersChanged = { peers, cap ->
                _collabState.update { it.copy(peers = peers, maxParticipants = cap) }
                pruneDisconnectedPeers(peers.map { p -> p.peerId }.toSet())
            },
            onRemoteCursor = { handleRemoteCursor(it) },
            onRemoteLiveStroke = { peerId, layerId, stroke, finished ->
                handleRemoteLiveStroke(peerId, layerId, stroke, finished)
            },
            onRemoteStrokeCommitted = { peerId, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(peerId, frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onRemoteLiveStrokeDelta = { peerId, layerId, strokeId, points, cursor ->
                handleRemoteLiveStrokeDelta(peerId, layerId, strokeId, points, cursor)
            },
            onRemoteImageAsset = { _, assetFileName, dataBase64 ->
                handleRemoteImageAsset(assetFileName, dataBase64)
            },
            onRemoteAssetRequest = { _, assetFileName ->
                handleRemoteAssetRequest(assetFileName)
            },
            onDisconnected = { _ ->
                collabClient = null
                clearLiveVisualState()
                _collabState.update { cur ->
                    CollabSessionSnapshot(discoveredRooms = cur.discoveredRooms)
                }
            }
        )
        collabClient = client

        scope.launch {
            when (val outcome = client.connect()) {
                is CollabConnectOutcome.Accepted -> {
                    val payload = outcome.payload
                    clearCollabHistory()
                    val mergedDoc = payload.document.copy(id = _editorState.value.document?.id ?: payload.document.id)
                    _editorState.update {
                        it.copy(
                            document = mergedDoc,
                            saveStatus = DesktopSaveStatus.DIRTY,
                            canUndo = false,
                            canRedo = false,
                            viewportFitCounter = it.viewportFitCounter + 1
                        )
                    }
                    _collabState.update { cur ->
                        cur.copy(
                            role = CollabRole.GUEST,
                            connectionMode = CollabConnectionMode.LOCAL_LAN,
                            roomCode = "",
                            roomName = payload.roomName,
                            localPeerId = payload.assignedPeerId,
                            hostAddresses = listOf(hostAddress.trim()),
                            tcpPort = port,
                            maxParticipants = payload.maxParticipants,
                            peers = payload.peers,
                            isConnecting = false,
                            rejectReason = null,
                            connectionFailed = false
                        )
                    }
                    requestMissingAssetsForDocument(mergedDoc)
                }

                is CollabConnectOutcome.Rejected -> {
                    collabClient = null
                    _collabState.update {
                        it.copy(isConnecting = false, rejectReason = outcome.reason)
                    }
                }

                is CollabConnectOutcome.Failed -> {
                    collabClient = null
                    _collabState.update {
                        it.copy(isConnecting = false, connectionFailed = true)
                    }
                }
            }
        }
    }

    fun stopCollabSession() {
        collabJoinJob?.cancel()
        collabJoinJob = null
        publicRoomHeartbeatJob?.cancel()
        publicRoomHeartbeatJob = null
        val closingCode = publicRoomCode
        val closingSecret = publicRoomHostSecret
        publicRoomCode = ""
        publicRoomHostSecret = ""
        if (closingCode.isNotBlank() && closingSecret.isNotBlank()) {
            val curSettings = _settings.value
            val cfg = CommunityConfig(
                curSettings.resolvedCommunitySupabaseUrl(),
                curSettings.resolvedCommunitySupabaseAnonKey()
            )
            if (cfg.isConfigured) {
                scope.launch {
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
        clearLiveVisualState()
        clearCollabHistory()
        _editorState.update { it.copy(canUndo = false, canRedo = false) }
        _collabState.update { cur ->
            CollabSessionSnapshot(discoveredRooms = cur.discoveredRooms)
        }
    }

    fun clearCollabError() {
        _collabState.update { it.copy(rejectReason = null, connectionFailed = false) }
    }

    fun startLanDiscovery() {
        if (lanDiscovery == null) {
            val discovery = LanRoomDiscovery(scope)
            lanDiscovery = discovery
            discovery.start()
            discoveryObserverJob?.cancel()
            discoveryObserverJob = scope.launch {
                discovery.rooms.collect { rooms ->
                    _collabState.update { it.copy(discoveredRooms = rooms) }
                }
            }
        }
    }

    fun stopLanDiscovery() {
        discoveryObserverJob?.cancel()
        discoveryObserverJob = null
        lanDiscovery?.stop()
        lanDiscovery = null
    }

    private fun clearLiveVisualState() {
        lastLiveStrokeId = null
        lastLiveSentPointCount = 0
        requestedAssetsInFlight.clear()
        remoteLiveStrokeMap.clear()
        remoteCursorMap.clear()
        _collabLiveState.value = CollabLiveVisualState()
    }

    private fun publishLiveVisualState() {
        _collabLiveState.value = CollabLiveVisualState(
            remoteCursors = remoteCursorMap.values.toList(),
            remoteLiveStrokes = remoteLiveStrokeMap.values.toList()
        )
    }

    fun sendLocalCursor(canvasX: Float, canvasY: Float, isDrawing: Boolean) {
        val collab = _collabState.value
        if (!collab.isActive) return
        val now = System.currentTimeMillis()
        val minInterval = if (collab.connectionMode == CollabConnectionMode.INTERNET_RELAY) 33L else 16L
        if (now - lastCursorSentMs < minInterval) return
        lastCursorSentMs = now
        val peerId = collab.localPeerId
        broadcastPacket(
            CollabPacket.CursorUpdate(
                peerId = peerId,
                canvasX = canvasX,
                canvasY = canvasY,
                isDrawing = isDrawing,
                brushSize = _editorState.value.brushSize
            )
        )
    }

    fun sendLiveStrokeUpdate(
        layerId: String,
        stroke: Stroke?,
        canvasX: Float,
        canvasY: Float,
        isFinished: Boolean,
        force: Boolean = false
    ) {
        val collab = _collabState.value
        if (!collab.isActive) return
        val peerId = collab.localPeerId
        if (isFinished || stroke == null) {
            lastLiveStrokeId = null
            lastLiveSentPointCount = 0
            lastLiveStrokeSentMs = System.currentTimeMillis()
            broadcastPacket(
                CollabPacket.LiveStrokePacket(
                    peerId = peerId,
                    layerId = layerId,
                    stroke = null,
                    isFinished = true
                )
            )
            return
        }

        val now = System.currentTimeMillis()
        val isNewStroke = stroke.id != lastLiveStrokeId || lastLiveSentPointCount == 0
        if (isNewStroke) {
            lastLiveStrokeId = stroke.id
            lastLiveSentPointCount = stroke.points.size
            lastLiveStrokeSentMs = now
            lastCursorSentMs = now
            broadcastPacket(
                CollabPacket.CursorUpdate(
                    peerId = peerId,
                    canvasX = canvasX,
                    canvasY = canvasY,
                    isDrawing = true,
                    brushSize = stroke.baseSize
                )
            )
            broadcastPacket(
                CollabPacket.LiveStrokePacket(
                    peerId = peerId,
                    layerId = layerId,
                    stroke = stroke,
                    isFinished = false
                )
            )
            return
        }

        val minInterval = if (collab.connectionMode == CollabConnectionMode.INTERNET_RELAY) 20L else 16L
        if (!force && now - lastLiveStrokeSentMs < minInterval) return
        val prevCount = lastLiveSentPointCount
        if (stroke.points.size <= prevCount) return

        val delta = stroke.points.subList(prevCount, stroke.points.size).toList()
        lastLiveSentPointCount = stroke.points.size
        lastLiveStrokeSentMs = now
        lastCursorSentMs = now
        broadcastPacket(
            CollabPacket.LiveStrokeDeltaPacket(
                peerId = peerId,
                layerId = layerId,
                strokeId = stroke.id,
                points = delta,
                canvasX = canvasX,
                canvasY = canvasY,
                brushSize = stroke.baseSize
            )
        )
    }

    fun sendLiveStroke(layerId: String, stroke: Stroke?, isFinished: Boolean, force: Boolean = false) {
        val lastPt = stroke?.points?.lastOrNull()
        sendLiveStrokeUpdate(
            layerId = layerId,
            stroke = stroke,
            canvasX = lastPt?.x ?: 0f,
            canvasY = lastPt?.y ?: 0f,
            isFinished = isFinished,
            force = force
        )
    }

    private fun broadcastPacket(packet: CollabPacket) {
        when (_collabState.value.role) {
            CollabRole.HOST -> {
                collabHost?.broadcastFromHost(packet)
                collabRelayHost?.broadcastFromHost(packet)
            }
            CollabRole.GUEST -> {
                collabClient?.send(packet)
                collabRelayClient?.send(packet)
            }
            CollabRole.OFFLINE -> Unit
        }
    }

    private fun pruneDisconnectedPeers(validIds: Set<String>) {
        remoteCursorMap.keys.removeIf { it !in validIds }
        remoteLiveStrokeMap.keys.removeIf { it !in validIds }
        publishLiveVisualState()
    }

    private fun handleRemoteCursor(cursor: RemoteCursorState) {
        remoteCursorMap[cursor.peerId] = cursor
        publishLiveVisualState()
    }

    private fun handleRemoteLiveStroke(peerId: String, layerId: String, stroke: Stroke?, finished: Boolean) {
        if (finished || stroke == null) {
            remoteLiveStrokeMap.remove(peerId)
        } else {
            if (isRecentlyCommittedStroke(stroke.id)) return
            remoteLiveStrokeMap[peerId] = layerId to stroke
        }
        publishLiveVisualState()
    }

    private fun handleRemoteLiveStrokeDelta(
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
        publishLiveVisualState()
    }

    private fun handleRemoteImageAsset(assetFileName: String, dataBase64: String) {
        if (!CollabAssetSanitizer.isValidAssetFileName(assetFileName) || dataBase64.isBlank()) return
        val docId = _editorState.value.document?.id ?: return
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { Base64.getDecoder().decode(dataBase64) }.getOrNull()
            } ?: return@launch
            val saved = storage.saveImageAssetBytes(docId, assetFileName, bytes)
            requestedAssetsInFlight.remove(assetFileName)
            if (saved) {
                imageCache.evict(docId, assetFileName)
                renderer.clearLayerCache()
                _editorState.update { it.copy(assetRevision = it.assetRevision + 1) }
            }
        }
    }

    private fun handleRemoteAssetRequest(assetFileName: String) {
        if (!CollabAssetSanitizer.isValidAssetFileName(assetFileName)) return
        val docId = _editorState.value.document?.id ?: return
        if (!storage.hasImageAsset(docId, assetFileName)) return
        scope.launch {
            val encoded = storage.encodeAssetForCollab(docId, assetFileName) ?: return@launch
            val (mime, b64) = encoded
            broadcastPacket(
                CollabPacket.ImageAssetPacket(
                    peerId = _collabState.value.localPeerId,
                    assetFileName = assetFileName,
                    mimeType = mime,
                    dataBase64 = b64
                )
            )
        }
    }

    private fun requestMissingAssetsForDocument(doc: ProjectDocument) {
        if (!_collabState.value.isActive) return
        val now = System.currentTimeMillis()
        val missing = doc.frames
            .flatMap { it.layers }
            .mapNotNull { it.image?.assetFileName }
            .distinct()
            .filter { CollabAssetSanitizer.isValidAssetFileName(it) && !storage.hasImageAsset(doc.id, it) }
        for (assetName in missing) {
            val lastReq = requestedAssetsInFlight[assetName]
            if (lastReq == null || now - lastReq >= 5_000L) {
                requestedAssetsInFlight[assetName] = now
                broadcastPacket(
                    CollabPacket.AssetRequestPacket(
                        peerId = _collabState.value.localPeerId,
                        assetFileName = assetName
                    )
                )
            }
        }
    }

    private fun applyRemoteStrokeCommitted(
        peerId: String,
        frameIndex: Int,
        layerId: String,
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
        if (didRemoveLive) {
            publishLiveVisualState()
        }
        synchronized(documentLock) {
            recordCommittedStrokeIdLocked(stroke.id)
        }
        mutateDocument(recordUndo = false, broadcastSync = false) { doc ->
            if (doc.frames.isEmpty()) return@mutateDocument doc
            val safeFrameIdx = frameIndex.coerceIn(0, doc.frames.lastIndex)
            val frames = doc.frames.toMutableList()
            val frame = frames[safeFrameIdx]
            val destLayerId = if (frame.layers.any { it.id == layerId }) {
                layerId
            } else {
                frame.layers.lastOrNull()?.id
            } ?: return@mutateDocument doc
            val updatedLayers = frame.layers.map { layer ->
                if (layer.id == destLayerId && layer.strokes.none { it.id == stroke.id }) {
                    layer.copy(strokes = layer.strokes + stroke)
                } else {
                    layer
                }
            }
            frames[safeFrameIdx] = frame.copy(layers = updatedLayers)
            doc.copy(frames = frames)
        }
    }

    private fun applyRemoteUndoStroke(frameIndex: Int, layerId: String, strokeId: String) {
        removeStrokeById(frameIndex, layerId, strokeId)
    }

    private fun applyRemoteDocumentSync(synced: ProjectDocument) {
        var mergedForAssets: ProjectDocument? = null
        synchronized(documentLock) {
            _editorState.update { state ->
                val current = state.document
                val maxIdx = (synced.frames.size - 1).coerceAtLeast(0)
                val localFrameIdx = current?.activeFrameIndex?.coerceIn(0, maxIdx)
                    ?: synced.activeFrameIndex.coerceIn(0, maxIdx)
                val targetFrame = synced.frames.getOrNull(localFrameIdx)
                val preservedLayerId = if (current != null && targetFrame != null && targetFrame.layers.any { it.id == current.activeLayerId }) {
                    current.activeLayerId
                } else {
                    targetFrame?.layers?.lastOrNull()?.id ?: synced.activeLayerId
                }
                val merged = synced.copy(
                    id = current?.id ?: synced.id,
                    activeFrameIndex = localFrameIdx,
                    activeLayerId = preservedLayerId
                )
                mergedForAssets = merged
                state.copy(
                    document = merged,
                    saveStatus = DesktopSaveStatus.DIRTY
                )
            }
        }
        mergedForAssets?.let { requestMissingAssetsForDocument(it) }
        scheduleAutosave()
    }

    // ---- Export ----

    fun startExport(config: ExportConfig, outputFile: File, currentTimeSec: Float) {
        val doc = _editorState.value.document ?: return
        scope.launch {
            try {
                _exportState.value = DesktopExportState.Running(0.05f, "${config.format.extension.uppercase()}...")
                val bytes = withContext(Dispatchers.IO) {
                    renderer.exportToBytes(
                        document = doc,
                        config = config,
                        currentTimeSec = currentTimeSec,
                        onProgress = { p ->
                            _exportState.value = DesktopExportState.Running(p, "${(p * 100f).roundToInt()}%")
                        }
                    )
                }
                withContext(Dispatchers.IO) {
                    outputFile.parentFile?.mkdirs()
                    outputFile.writeBytes(bytes)
                }
                _exportState.value = DesktopExportState.Completed(config.format, outputFile)
            } catch (t: Throwable) {
                _exportState.value = DesktopExportState.Failed(t.message ?: "Export error")
            }
        }
    }

    fun resetExportState() {
        _exportState.value = DesktopExportState.Idle
    }

    fun close() {
        stopLanDiscovery()
        stopCollabSession()
        synchronized(autosaveLock) {
            autosaveJob?.cancel()
            autosaveJob = null
        }
        settingsSaveJob?.cancel()
        val doc = _editorState.value.document
        val settingsSnap = _settings.value
        runBlocking {
            storage.saveSettings(settingsSnap)
            if (doc != null) {
                val thumb = renderer.renderThumbnailPngBytes(doc, maxDimension = 480)
                storage.saveProject(doc, thumb)
            }
        }
        scope.cancel()
    }
}
