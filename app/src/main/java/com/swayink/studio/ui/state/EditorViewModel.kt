package com.swayink.studio.ui.state

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.swayink.studio.canvas.ActiveTool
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
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.core.engine.StylusButtonAction
import com.swayink.studio.core.engine.newStudioId
import com.swayink.studio.data.ProjectRepository
import com.swayink.studio.data.SettingsRepository
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import com.swayink.studio.export.ExportState
import com.swayink.studio.export.MediaExportManager
import com.swayink.studio.renderer.CanvasSceneRenderer
import com.swayink.studio.renderer.ProjectImageCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val requestPhotoPickerTrigger: Int = 0,
    val exportConfig: ExportConfig = ExportConfig(),
    val exportState: ExportState = ExportState.Idle,
    val spenSettings: SPenSettings = SPenSettings(),
    val fitCanvasTrigger: Int = 0,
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

    fun loadProject(projectId: String) {
        if (lastLoadedProjectId == projectId && _uiState.value.isLoaded) return
        lastLoadedProjectId = projectId
        undoStack.clear()
        redoStack.clear()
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
        }
    }

    private fun isDarkColor(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) < 110.0
    }

    private fun pushUndoSnapshot(prevDoc: ProjectDocument) {
        if (undoStack.size >= maxUndoDepth) {
            undoStack.removeFirst()
        }
        undoStack.addLast(prevDoc)
        redoStack.clear()
    }

    private fun applyDocumentChange(recordUndo: Boolean = true, mutator: (ProjectDocument) -> ProjectDocument) {
        val current = _uiState.value.document
        val updated = mutator(current)
        if (updated === current || updated == current) return
        if (recordUndo) {
            pushUndoSnapshot(current)
        }
        _uiState.update {
            it.copy(
                document = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                autosaveState = AutosaveState.DIRTY
            )
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(800L)
            persistNow()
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
        autosaveJob?.cancel()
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
        applyDocumentChange(recordUndo = true) { doc ->
            updateActiveLayer(doc) { layer ->
                layer.copy(strokes = layer.strokes + stroke)
            }
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_uiState.value.document)
        _uiState.update {
            it.copy(
                document = prev,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                autosaveState = AutosaveState.DIRTY
            )
        }
        scheduleAutosave()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_uiState.value.document)
        _uiState.update {
            it.copy(
                document = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                autosaveState = AutosaveState.DIRTY
            )
        }
        scheduleAutosave()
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

    fun importPhotoToNewLayer(uri: Uri, layerName: String = "Fotoğraf Katmanı") {
        val projectId = _uiState.value.document.id
        if (projectId.isEmpty()) return
        viewModelScope.launch {
            val imported = projectRepo.importImageFromUri(projectId, uri) ?: return@launch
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
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Failed(
                            e.localizedMessage ?: "Dışa aktarma sırasında beklenmeyen bir hata oluştu"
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
