package com.swayink.studio.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.swayink.studio.BuildConfig
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.ProjectSummary
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.core.engine.newStudioId
import com.swayink.studio.data.ProjectRepository
import com.swayink.studio.data.SettingsRepository
import com.swayink.studio.renderer.CanvasSceneRenderer
import com.swayink.studio.renderer.ProjectImageCache
import com.swayink.studio.update.AppUpdater
import com.swayink.studio.update.InstallLaunchResult
import com.swayink.studio.update.UpdateUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class GallerySortOrder(val label: String) {
    UPDATED("Son Düzenlenen"),
    NAME("Ada Göre"),
    CREATED("Oluşturulma")
}

data class GalleryUiState(
    val projects: List<ProjectSummary> = emptyList(),
    val searchQuery: String = "",
    val sortOrder: GallerySortOrder = GallerySortOrder.UPDATED,
    val isLoading: Boolean = true,
    val spenSettings: SPenSettings = SPenSettings(),
    val updateState: UpdateUiState = UpdateUiState.Idle
)

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val projectRepo = ProjectRepository(application)
    private val settingsRepo = SettingsRepository(application)
    private val renderer = CanvasSceneRenderer(ProjectImageCache(application))
    private val appUpdater = AppUpdater(application)

    private val rawProjects = MutableStateFlow<List<ProjectSummary>>(emptyList())
    private val searchQuery = MutableStateFlow("")
    private val sortOrder = MutableStateFlow(GallerySortOrder.UPDATED)
    private val isLoading = MutableStateFlow(true)
    private val spenSettings = MutableStateFlow(SPenSettings())
    private val updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)

    private var updateJob: Job? = null

    val uiState: StateFlow<GalleryUiState> = combine(
        combine(rawProjects, searchQuery, sortOrder, isLoading) { list, query, sort, loading ->
            val filtered = if (query.isBlank()) {
                list
            } else {
                val q = query.trim().lowercase()
                list.filter { it.name.lowercase().contains(q) }
            }
            val sorted = when (sort) {
                GallerySortOrder.UPDATED -> filtered.sortedByDescending { it.updatedAt }
                GallerySortOrder.NAME -> filtered.sortedBy { it.name.lowercase() }
                GallerySortOrder.CREATED -> filtered.sortedByDescending { it.createdAt }
            }
            Triple(sorted, query, sort) to loading
        },
        spenSettings,
        updateState
    ) { (triple, loading), settings, upd ->
        GalleryUiState(
            projects = triple.first,
            searchQuery = triple.second,
            sortOrder = triple.third,
            isLoading = loading,
            spenSettings = settings,
            updateState = upd
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GalleryUiState()
    )

    init {
        viewModelScope.launch {
            val loadedSettings = settingsRepo.load()
            spenSettings.value = loadedSettings
            projectRepo.ensureStarterProjectIfFirstRun(renderer)
            refreshProjectsInternal()
            if (loadedSettings.updateRepoSlug.isNotBlank()) {
                checkUpdatesInternal(loadedSettings.updateRepoSlug, silent = true)
            }
        }
    }

    fun refreshProjects() {
        viewModelScope.launch {
            spenSettings.value = settingsRepo.load()
            refreshProjectsInternal()
        }
    }

    private suspend fun refreshProjectsInternal() {
        isLoading.value = true
        rawProjects.value = projectRepo.listProjects()
        isLoading.value = false
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setSortOrder(order: GallerySortOrder) {
        sortOrder.value = order
    }

    fun createProject(
        name: String,
        width: Int,
        height: Int,
        backgroundColor: Int,
        transparentBackground: Boolean,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val doc = projectRepo.createProject(
                name = name,
                canvasWidth = width,
                canvasHeight = height,
                backgroundColor = backgroundColor,
                transparentBackground = transparentBackground,
                renderer = renderer
            )
            refreshProjectsInternal()
            onCreated(doc.id)
        }
    }

    fun importCommunityRemix(
        remoteDoc: ProjectDocument,
        onOpened: (String) -> Unit
    ) {
        viewModelScope.launch {
            val freshDoc = remoteDoc.copy(
                id = newStudioId(),
                name = "${remoteDoc.name.ifBlank { "Remix" }} (Remix)".take(60),
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            val thumb = renderer.renderThumbnail(freshDoc, maxDimension = 480)
            val saved = projectRepo.saveProject(freshDoc, thumb)
            thumb.recycle()
            refreshProjectsInternal()
            onOpened(saved.id)
        }
    }

    fun renameProject(id: String, newName: String) {
        viewModelScope.launch {
            projectRepo.renameProject(id, newName)
            refreshProjectsInternal()
        }
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch {
            projectRepo.duplicateProject(id)
            refreshProjectsInternal()
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            projectRepo.deleteProject(id)
            refreshProjectsInternal()
        }
    }

    fun updateSPenSettings(updated: SPenSettings) {
        spenSettings.value = updated
        viewModelScope.launch {
            settingsRepo.save(updated)
        }
    }

    fun updateTheme(preset: StudioThemePreset, darkTheme: Boolean) {
        updateSPenSettings(spenSettings.value.copy(themePreset = preset, darkTheme = darkTheme))
    }

    fun updateLanguage(language: AppLanguage) {
        updateSPenSettings(spenSettings.value.copy(language = language))
    }

    fun saveRepoAndCheckUpdates(repoSlug: String) {
        val clean = AppUpdater.normalizeRepoSlug(repoSlug)
        if (clean != spenSettings.value.updateRepoSlug) {
            updateSPenSettings(spenSettings.value.copy(updateRepoSlug = clean))
        }
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            checkUpdatesInternal(clean, silent = false)
        }
    }

    private suspend fun checkUpdatesInternal(repoSlug: String, silent: Boolean = false) {
        if (repoSlug.isBlank()) {
            updateState.value = if (silent) UpdateUiState.Idle else UpdateUiState.RepoNotConfigured
            return
        }
        if (!silent) {
            updateState.value = UpdateUiState.Checking
        }
        val result = appUpdater.checkLatestRelease(repoSlug, BuildConfig.VERSION_NAME)
        updateState.value = if (silent && result is UpdateUiState.Error) {
            UpdateUiState.Idle
        } else {
            result
        }
    }

    fun downloadAndInstallUpdate(available: UpdateUiState.Available) {
        val url = available.apkDownloadUrl ?: return
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            updateState.value = UpdateUiState.Downloading(available.tagName, 0f, 0L, available.sizeBytes)
            try {
                val apkFile = appUpdater.downloadReleaseApk(
                    downloadUrl = url,
                    tagName = available.tagName,
                    expectedSizeBytes = available.sizeBytes
                ) { progress, dl, total ->
                    updateState.value = UpdateUiState.Downloading(available.tagName, progress, dl, total)
                }
                val ready = UpdateUiState.ReadyToInstall(available.tagName, apkFile)
                updateState.value = ready
                appUpdater.installDownloadedApk(apkFile)
            } catch (e: Exception) {
                updateState.value = UpdateUiState.Error(e.localizedMessage ?: "Download error")
            }
        }
    }

    fun installReadyApk(ready: UpdateUiState.ReadyToInstall): InstallLaunchResult {
        return appUpdater.installDownloadedApk(ready.apkFile)
    }
}
