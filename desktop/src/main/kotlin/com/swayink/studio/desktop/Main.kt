package com.swayink.studio.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

fun main() {
    DesktopRawPointerCapture.install()
    application {
    val controller = remember { DesktopStudioController() }
    val settings by controller.settings.collectAsState()
    val galleryState by controller.galleryState.collectAsState()
    val editorState by controller.editorState.collectAsState()
    val collabState by controller.collabState.collectAsState()
    val exportState by controller.exportState.collectAsState()
    val updateState by controller.updateState.collectAsState()

    var isSpaceHeld by remember { mutableStateOf(false) }
    var isModalDialogOpen by remember { mutableStateOf(false) }

    val windowState = rememberWindowState(size = DpSize(1380.dp, 860.dp))

    Window(
        onCloseRequest = {
            controller.close()
            exitApplication()
        },
        state = windowState,
        title = "SwayInk Studio $DESKTOP_APP_VERSION",
        onPreviewKeyEvent = { event ->
            val inEditor = controller.editorState.value.document != null
            if (!inEditor) {
                false
            } else if (event.key == Key.Spacebar && !isModalDialogOpen) {
                isSpaceHeld = event.type == KeyEventType.KeyDown
                false
            } else if (event.type == KeyEventType.KeyDown) {
                val ctrlOrMeta = event.isCtrlPressed || event.isMetaPressed
                when {
                    ctrlOrMeta && event.key == Key.Z && event.isShiftPressed -> {
                        controller.redo()
                        true
                    }
                    ctrlOrMeta && event.key == Key.Y -> {
                        controller.redo()
                        true
                    }
                    ctrlOrMeta && event.key == Key.Z -> {
                        controller.undo()
                        true
                    }
                    !isModalDialogOpen && !ctrlOrMeta && event.key == Key.B -> {
                        controller.activateBrushTool()
                        true
                    }
                    !isModalDialogOpen && !ctrlOrMeta && event.key == Key.E -> {
                        controller.activateEraserTool()
                        true
                    }
                    !isModalDialogOpen && !ctrlOrMeta && event.key == Key.I -> {
                        controller.activateEyedropperTool()
                        true
                    }
                    !isModalDialogOpen && !ctrlOrMeta && event.key == Key.LeftBracket -> {
                        controller.nudgeBrushSize(-3f)
                        true
                    }
                    !isModalDialogOpen && !ctrlOrMeta && event.key == Key.RightBracket -> {
                        controller.nudgeBrushSize(3f)
                        true
                    }
                    !isModalDialogOpen && !ctrlOrMeta && event.key == Key.Zero -> {
                        controller.requestFitToScreen()
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }
    ) {
        DisposableEffect(window) {
            window.minimumSize = Dimension(960, 640)
            onDispose {}
        }

        SwayInkDesktopTheme(
            preset = settings.themePreset,
            darkTheme = settings.darkTheme,
            language = settings.language
        ) {
            Crossfade(targetState = editorState.document != null) { inEditor ->
                if (!inEditor) {
                    DesktopGalleryScreen(
                        controller = controller,
                        settings = settings,
                        galleryState = galleryState,
                        themePreset = settings.themePreset,
                        darkTheme = settings.darkTheme,
                        language = settings.language,
                        updateState = updateState,
                        updateRepoSlug = settings.updateRepoSlug,
                        collabState = collabState,
                        defaultCollabDisplayName = settings.collabDisplayName,
                        onSearchChange = { controller.setSearchQuery(it) },
                        onSortChange = { controller.setSortMode(it) },
                        onOpenProject = { controller.openProject(it) },
                        onCreateProject = { name, w, h, bg, trans ->
                            controller.createProject(name, w, h, bg, trans) {}
                        },
                        onDuplicateProject = { controller.duplicateProject(it) },
                        onRenameProject = { id, newName -> controller.renameProjectInGallery(id, newName) },
                        onDeleteProject = { controller.deleteProject(it) },
                        onSelectTheme = { preset, dark -> controller.setTheme(preset, dark) },
                        onSelectLanguage = { controller.setLanguage(it) },
                        onSaveUpdateRepoSlug = { controller.setUpdateRepoSlug(it) },
                        onCheckUpdates = { controller.checkForUpdates(silent = false) },
                        onDownloadAndApplyUpdate = { controller.downloadAndApplyUpdate() },
                        onStartLanDiscovery = { controller.startLanDiscovery() },
                        onStopLanDiscovery = { controller.stopLanDiscovery() },
                        onHostInternetCollab = { name, maxP, pin, isPublic ->
                            controller.hostInternetCollabFromGallery(name, maxP, pin, isPublic)
                        },
                        onJoinInternetCollab = { code, name, pin ->
                            controller.joinInternetCollabFromGallery(code, name, pin)
                        },
                        onHostLanCollab = { name, maxP, pin ->
                            controller.hostLanCollabFromGallery(name, maxP, pin)
                        },
                        onJoinLanCollab = { host, port, name, pin ->
                            controller.joinLanCollabFromGallery(host, port, name, pin)
                        },
                        onClearCollabError = { controller.clearCollabError() }
                    )
                } else {
                    DesktopEditorScreen(
                        controller = controller,
                        editorState = editorState,
                        settings = settings,
                        collabState = collabState,
                        exportState = exportState,
                        isSpaceHeld = isSpaceHeld,
                        onModalDialogChanged = { isModalDialogOpen = it }
                    )
                }
            }
        }
    }
}
}
