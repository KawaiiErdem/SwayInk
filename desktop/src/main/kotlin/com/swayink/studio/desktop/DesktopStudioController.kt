package com.swayink.studio.desktop

import com.swayink.studio.core.collab.CollabConnectOutcome
import com.swayink.studio.core.collab.CollabConnectionMode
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
    val viewportFitCounter: Int = 0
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

    private val _exportState = MutableStateFlow<DesktopExportState>(DesktopExportState.Idle)
    val exportState: StateFlow<DesktopExportState> = _exportState.asStateFlow()

    private val undoStack = ArrayDeque<ProjectDocument>()
    private val redoStack = ArrayDeque<ProjectDocument>()
    private val maxHistorySteps = 60
    private val localAuthoredStrokeIds = ArrayDeque<String>()

    private var autosaveJob: Job? = null
    private var settingsSaveJob: Job? = null
    private var collabHost: CollabRoomHost? = null
    private var collabClient: CollabRoomClient? = null
    private var collabRelayHost: CollabRelayHost? = null
    private var collabRelayClient: CollabRelayClient? = null
    private var collabJoinJob: Job? = null
    private var lanDiscovery: LanRoomDiscovery? = null
    private var discoveryObserverJob: Job? = null

    private val remoteLiveStrokeMap = ConcurrentHashMap<String, Pair<String, Stroke>>()
    private val remoteCursorMap = ConcurrentHashMap<String, RemoteCursorState>()

    @Volatile
    private var lastCursorSentMs = 0L

    @Volatile
    private var lastLiveStrokeSentMs = 0L

    init {
        scope.launch {
            val loaded = storage.loadSettings()
            _settings.value = loaded
            applySavedSettingsToEditor(loaded)
            storage.ensureStarterProjectIfFirstRun(renderer)
            refreshProjects()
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
        undoStack.clear()
        redoStack.clear()
        localAuthoredStrokeIds.clear()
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
        autosaveJob?.cancel()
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
        val current = _editorState.value.document ?: return
        val next = transform(current)
        if (next == current) return
        if (recordUndo) {
            pushUndoSnapshot(current)
        }
        _editorState.update {
            it.copy(
                document = next,
                saveStatus = DesktopSaveStatus.DIRTY,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        if (broadcastSync) {
            broadcastPacket(CollabPacket.DocumentSyncPacket("", next))
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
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
        val doc = _editorState.value.document ?: return
        if (rawStroke.points.isEmpty()) return
        val simplifiedPoints = StrokeSmoother.simplifyStroke(rawStroke.points)
        val committed = rawStroke.copy(
            points = simplifiedPoints,
            createdOrder = doc.maxStrokeOrder() + 1L
        )
        val activeIdx = doc.activeFrameIndex
        mutateDocument(recordUndo = true, broadcastSync = false) { d ->
            val frames = d.frames.toMutableList()
            val frame = frames.getOrNull(activeIdx) ?: return@mutateDocument d
            val layers = frame.layers.map { layer ->
                if (layer.id == targetLayerId && !layer.locked) {
                    layer.copy(strokes = layer.strokes + committed)
                } else {
                    layer
                }
            }
            frames[activeIdx] = frame.copy(layers = layers)
            d.copy(frames = frames)
        }
        localAuthoredStrokeIds.addLast(committed.id)
        if (_collabState.value.isActive) {
            sendLiveStroke(targetLayerId, null, isFinished = true, force = true)
            broadcastPacket(CollabPacket.StrokeCommittedPacket("", activeIdx, targetLayerId, committed))
        }
    }

    fun undo() {
        val doc = _editorState.value.document ?: return
        if (_collabState.value.isActive) {
            val targetId = localAuthoredStrokeIds.removeLastOrNull() ?: return
            for (fIdx in doc.frames.indices) {
                for (layer in doc.frames[fIdx].layers) {
                    if (layer.strokes.any { it.id == targetId }) {
                        removeStrokeById(fIdx, layer.id, targetId)
                        broadcastPacket(CollabPacket.UndoStrokePacket("", fIdx, layer.id, targetId))
                        return
                    }
                }
            }
            return
        }
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(doc)
        _editorState.update {
            it.copy(
                document = prev,
                saveStatus = DesktopSaveStatus.DIRTY,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleAutosave()
    }

    fun redo() {
        val doc = _editorState.value.document ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(doc)
        _editorState.update {
            it.copy(
                document = next,
                saveStatus = DesktopSaveStatus.DIRTY,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleAutosave()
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

    // ---- Cross-Platform Co-Draw (2-8 Participants, Default 4) ----

    fun hostCollabRoom(
        displayName: String,
        maxParticipants: Int = DEFAULT_COLLAB_PARTICIPANTS,
        pin: String = ""
    ) {
        val doc = _editorState.value.document ?: return
        stopCollabSession()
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
            onRemoteStrokeCommitted = { _, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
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
        pin: String = ""
    ) {
        val doc = _editorState.value.document ?: return
        stopCollabSession()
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
            onRemoteStrokeCommitted = { _, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onDisconnected = {
                collabRelayHost = null
                remoteLiveStrokeMap.clear()
                remoteCursorMap.clear()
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
                        isConnecting = false
                    )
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
            onRemoteStrokeCommitted = { _, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onDisconnected = { _ ->
                collabRelayClient = null
                remoteLiveStrokeMap.clear()
                remoteCursorMap.clear()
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
                    undoStack.clear()
                    redoStack.clear()
                    localAuthoredStrokeIds.clear()
                    _editorState.update {
                        it.copy(
                            document = payload.document,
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
            onRemoteStrokeCommitted = { _, frameIdx, layerId, stroke ->
                applyRemoteStrokeCommitted(frameIdx, layerId, stroke)
            },
            onRemoteUndoStroke = { _, frameIdx, layerId, strokeId ->
                applyRemoteUndoStroke(frameIdx, layerId, strokeId)
            },
            onRemoteDocumentSync = { _, syncedDoc ->
                applyRemoteDocumentSync(syncedDoc)
            },
            onDisconnected = { _ ->
                collabClient = null
                remoteLiveStrokeMap.clear()
                remoteCursorMap.clear()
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
                    undoStack.clear()
                    redoStack.clear()
                    localAuthoredStrokeIds.clear()
                    _editorState.update {
                        it.copy(
                            document = payload.document,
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
        collabHost?.stop()
        collabHost = null
        collabClient?.disconnect()
        collabClient = null
        collabRelayHost?.stop()
        collabRelayHost = null
        collabRelayClient?.disconnect()
        collabRelayClient = null
        remoteLiveStrokeMap.clear()
        remoteCursorMap.clear()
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

    fun sendLocalCursor(canvasX: Float, canvasY: Float, isDrawing: Boolean) {
        if (!_collabState.value.isActive) return
        val now = System.currentTimeMillis()
        if (now - lastCursorSentMs < 55L) return
        lastCursorSentMs = now
        val peerId = _collabState.value.localPeerId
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

    fun sendLiveStroke(layerId: String, stroke: Stroke?, isFinished: Boolean, force: Boolean = false) {
        if (!_collabState.value.isActive) return
        val now = System.currentTimeMillis()
        if (!force && !isFinished && now - lastLiveStrokeSentMs < 40L) return
        lastLiveStrokeSentMs = now
        val peerId = _collabState.value.localPeerId
        broadcastPacket(
            CollabPacket.LiveStrokePacket(
                peerId = peerId,
                layerId = layerId,
                stroke = stroke,
                isFinished = isFinished
            )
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
        _collabState.update {
            it.copy(
                remoteCursors = remoteCursorMap.values.toList(),
                remoteLiveStrokes = remoteLiveStrokeMap.values.toList()
            )
        }
    }

    private fun handleRemoteCursor(cursor: RemoteCursorState) {
        remoteCursorMap[cursor.peerId] = cursor
        _collabState.update { it.copy(remoteCursors = remoteCursorMap.values.toList()) }
    }

    private fun handleRemoteLiveStroke(peerId: String, layerId: String, stroke: Stroke?, finished: Boolean) {
        if (finished || stroke == null) {
            remoteLiveStrokeMap.remove(peerId)
        } else {
            remoteLiveStrokeMap[peerId] = layerId to stroke
        }
        _collabState.update { it.copy(remoteLiveStrokes = remoteLiveStrokeMap.values.toList()) }
    }

    private fun applyRemoteStrokeCommitted(frameIndex: Int, layerId: String, stroke: Stroke) {
        mutateDocument(recordUndo = false, broadcastSync = false) { doc ->
            if (frameIndex !in doc.frames.indices) return@mutateDocument doc
            val frames = doc.frames.toMutableList()
            val frame = frames[frameIndex]
            val updatedLayers = frame.layers.map { layer ->
                if (layer.id == layerId && layer.strokes.none { it.id == stroke.id }) {
                    layer.copy(strokes = layer.strokes + stroke)
                } else {
                    layer
                }
            }
            frames[frameIndex] = frame.copy(layers = updatedLayers)
            doc.copy(frames = frames)
        }
    }

    private fun applyRemoteUndoStroke(frameIndex: Int, layerId: String, strokeId: String) {
        removeStrokeById(frameIndex, layerId, strokeId)
    }

    private fun applyRemoteDocumentSync(synced: ProjectDocument) {
        _editorState.update { state ->
            val current = state.document
            val localFrameIdx = current?.activeFrameIndex?.coerceIn(0, synced.frames.lastIndex)
                ?: synced.activeFrameIndex.coerceIn(0, synced.frames.lastIndex)
            val targetFrame = synced.frames.getOrNull(localFrameIdx)
            val preservedLayerId = if (current != null && targetFrame != null && targetFrame.layers.any { it.id == current.activeLayerId }) {
                current.activeLayerId
            } else {
                targetFrame?.layers?.lastOrNull()?.id ?: synced.activeLayerId
            }
            state.copy(
                document = synced.copy(activeFrameIndex = localFrameIdx, activeLayerId = preservedLayerId),
                saveStatus = DesktopSaveStatus.DIRTY
            )
        }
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
        autosaveJob?.cancel()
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
