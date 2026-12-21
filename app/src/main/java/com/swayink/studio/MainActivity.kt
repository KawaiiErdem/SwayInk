package com.swayink.studio

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.swayink.studio.ui.editor.EditorScreen
import com.swayink.studio.ui.gallery.GalleryScreen
import com.swayink.studio.ui.state.EditorViewModel
import com.swayink.studio.ui.state.GalleryViewModel
import com.swayink.studio.ui.theme.SwayInkTheme

class MainActivity : ComponentActivity() {

    private var stylusKeyHandler: ((Int, Boolean) -> Boolean)? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isStylusKey = code == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY ||
            code == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY ||
            code == KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL
        if (isStylusKey) {
            if (event.repeatCount > 0) return true
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                if (stylusKeyHandler?.invoke(code, event.action == KeyEvent.ACTION_DOWN) == true) {
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val galleryViewModel: GalleryViewModel = viewModel()
            val editorViewModel: EditorViewModel = viewModel()
            var activeProjectId by remember { mutableStateOf<String?>(null) }

            val galleryState by galleryViewModel.uiState.collectAsStateWithLifecycle()
            val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()

            val activeSettings = if (activeProjectId != null && editorState.isLoaded) {
                editorState.spenSettings
            } else {
                galleryState.spenSettings
            }

            SideEffect {
                val barStyle = if (activeSettings.darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(activeProjectId) {
                stylusKeyHandler = if (activeProjectId != null) {
                    { keyCode, isDown ->
                        editorViewModel.onHardwareStylusKey(
                            keyCode = keyCode,
                            isDown = isDown,
                            viewportW = window.decorView.width.toFloat(),
                            viewportH = window.decorView.height.toFloat()
                        )
                    }
                } else {
                    null
                }
                onDispose {
                    stylusKeyHandler = null
                }
            }
            DisposableEffect(lifecycleOwner, activeProjectId) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                        if (activeProjectId != null) {
                            editorViewModel.flushSaveImmediate()
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            SwayInkTheme(
                preset = activeSettings.themePreset,
                darkTheme = activeSettings.darkTheme,
                language = activeSettings.language
            ) {
                val projectId = activeProjectId
                if (projectId == null) {
                    GalleryScreen(
                        state = galleryState,
                        collabState = editorState.collabState,
                        onOpenProject = { id ->
                            editorViewModel.loadProject(id)
                            activeProjectId = id
                        },
                        onCreateProject = { name, w, h, bg, transparent ->
                            galleryViewModel.createProject(name, w, h, bg, transparent) { newId ->
                                editorViewModel.loadProject(newId)
                                activeProjectId = newId
                            }
                        },
                        onRenameProject = { id, newName -> galleryViewModel.renameProject(id, newName) },
                        onDuplicateProject = { id -> galleryViewModel.duplicateProject(id) },
                        onDeleteProject = { id -> galleryViewModel.deleteProject(id) },
                        onSearchChange = { galleryViewModel.setSearchQuery(it) },
                        onSortChange = { galleryViewModel.setSortOrder(it) },
                        onUpdateSPenSettings = { galleryViewModel.updateSPenSettings(it) },
                        onUpdateTheme = { preset, dark -> galleryViewModel.updateTheme(preset, dark) },
                        onUpdateLanguage = { lang -> galleryViewModel.updateLanguage(lang) },
                        onCheckUpdates = { slug -> galleryViewModel.saveRepoAndCheckUpdates(slug) },
                        onDownloadUpdate = { avail -> galleryViewModel.downloadAndInstallUpdate(avail) },
                        onInstallReadyApk = { ready -> galleryViewModel.installReadyApk(ready) },
                        onCollabDiscoveryActive = { active ->
                            editorViewModel.setCollabDiscoveryActive(active)
                        },
                        onStartInternetCollabHost = { displayName, roomName, maxParticipants, pin, isPublic ->
                            val cleanTitle = roomName.trim().ifBlank { "Co-Draw" }
                            galleryViewModel.createProject(cleanTitle, 1920, 1200, 0xFFFCF9F2.toInt(), false) { newId ->
                                editorViewModel.loadProject(newId) {
                                    editorViewModel.startInternetCollabHost(displayName, cleanTitle, maxParticipants, pin, isPublic)
                                }
                                activeProjectId = newId
                            }
                        },
                        onJoinInternetCollabRoom = { displayName, roomCode, pin ->
                            val cleanTitle = "Co-Draw ${roomCode.trim().uppercase()}"
                            galleryViewModel.createProject(cleanTitle, 1920, 1200, 0xFFFCF9F2.toInt(), false) { newId ->
                                editorViewModel.loadProject(newId) {
                                    editorViewModel.joinInternetCollabRoom(displayName, roomCode, pin)
                                }
                                activeProjectId = newId
                            }
                        },
                        onStartLanCollabHost = { displayName, roomName, maxParticipants, port, pin ->
                            val cleanTitle = roomName.trim().ifBlank { "Co-Draw" }
                            galleryViewModel.createProject(cleanTitle, 1920, 1200, 0xFFFCF9F2.toInt(), false) { newId ->
                                editorViewModel.loadProject(newId) {
                                    editorViewModel.startCollabHost(displayName, cleanTitle, maxParticipants, port, pin)
                                }
                                activeProjectId = newId
                            }
                        },
                        onJoinLanCollabRoom = { displayName, hostAddress, port, pin ->
                            galleryViewModel.createProject("Co-Draw LAN", 1920, 1200, 0xFFFCF9F2.toInt(), false) { newId ->
                                editorViewModel.loadProject(newId) {
                                    editorViewModel.joinCollabRoom(displayName, hostAddress, port, pin)
                                }
                                activeProjectId = newId
                            }
                        },
                        onImportCommunityRemix = { remoteDoc ->
                            galleryViewModel.importCommunityRemix(remoteDoc) { newId ->
                                editorViewModel.loadProject(newId)
                                activeProjectId = newId
                            }
                        },
                        onCreateFromTemplate = { title, pngBytes, w, h ->
                            val safeW = w.coerceIn(512, 2048)
                            val safeH = h.coerceIn(512, 2048)
                            galleryViewModel.createProject(title.take(40), safeW, safeH, 0xFFFFFFFF.toInt(), false) { newId ->
                                editorViewModel.loadProject(newId) {
                                    editorViewModel.createTemplateLayerFromPngBytes(title, pngBytes, safeW, safeH)
                                }
                                activeProjectId = newId
                            }
                        }
                    )
                } else {
                    EditorScreen(
                        state = editorState,
                        viewModel = editorViewModel,
                        onNavigateBack = {
                            editorViewModel.leaveOrStopCollab()
                            editorViewModel.flushSaveImmediate {
                                activeProjectId = null
                                galleryViewModel.refreshProjects()
                            }
                        }
                    )
                }
            }
        }
    }
}
