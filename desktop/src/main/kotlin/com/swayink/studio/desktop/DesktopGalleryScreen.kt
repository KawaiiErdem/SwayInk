package com.swayink.studio.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.collab.CollabSessionSnapshot
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.ProjectSummary
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.i18n.StudioStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import java.io.File
import org.jetbrains.skia.Image as SkiaImage

private data class DesktopCanvasPreset(
    val width: Int,
    val height: Int,
    val labelSelector: (StudioStrings) -> String
)

private val DESKTOP_CANVAS_PRESETS = listOf(
    DesktopCanvasPreset(1920, 1200) { "1920 × 1200 (16:10)" },
    DesktopCanvasPreset(1920, 1080) { it.presetFhd },
    DesktopCanvasPreset(2560, 1440) { "2560 × 1440 (2K)" },
    DesktopCanvasPreset(1080, 1080) { it.presetSquare },
    DesktopCanvasPreset(1080, 1920) { it.presetReels },
    DesktopCanvasPreset(2560, 1600) { it.presetHigh }
)

@Composable
fun DesktopGalleryScreen(
    controller: DesktopStudioController,
    settings: SPenSettings,
    galleryState: DesktopGalleryUiState,
    themePreset: StudioThemePreset,
    darkTheme: Boolean,
    language: AppLanguage,
    updateState: DesktopUpdateState,
    updateRepoSlug: String,
    collabState: CollabSessionSnapshot,
    defaultCollabDisplayName: String,
    onSearchChange: (String) -> Unit,
    onSortChange: (DesktopGallerySort) -> Unit,
    onOpenProject: (String) -> Unit,
    onCreateProject: (String, Int, Int, Int, Boolean) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onSelectTheme: (StudioThemePreset, Boolean) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSaveUpdateRepoSlug: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadAndApplyUpdate: () -> Unit,
    onStartLanDiscovery: () -> Unit,
    onStopLanDiscovery: () -> Unit,
    onHostInternetCollab: (displayName: String, maxParticipants: Int, pin: String, isPublic: Boolean) -> Unit,
    onJoinInternetCollab: (roomCode: String, displayName: String, pin: String) -> Unit,
    onHostLanCollab: (displayName: String, maxParticipants: Int, pin: String) -> Unit,
    onJoinLanCollab: (hostAddress: String, port: Int, displayName: String, pin: String) -> Unit,
    onClearCollabError: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current

    var showNewDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showCollabDialog by remember { mutableStateOf(false) }
    var showCommunityDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    val filtered = remember(galleryState.projects, galleryState.searchQuery, galleryState.sortMode) {
        val q = galleryState.searchQuery.trim()
        val matched = if (q.isEmpty()) {
            galleryState.projects
        } else {
            galleryState.projects.filter { it.name.contains(q, ignoreCase = true) }
        }
        when (galleryState.sortMode) {
            DesktopGallerySort.UPDATED -> matched.sortedByDescending { it.updatedAt }
            DesktopGallerySort.NAME -> matched.sortedBy { it.name.lowercase() }
            DesktopGallerySort.CREATED -> matched.sortedByDescending { it.createdAt }
        }
    }

    Scaffold(
        containerColor = cs.surface,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewDialog = true },
                containerColor = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
                shape = RoundedCornerShape(18.dp),
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(s.newDrawing, fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Brush,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "${s.appTitle} Studio",
                            color = cs.onSurface,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.worksCount(galleryState.projects.size),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier.widthIn(min = 240.dp, max = 320.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            OutlinedTextField(
                                value = galleryState.searchQuery,
                                onValueChange = onSearchChange,
                                placeholder = { Text(s.searchHint, fontSize = 13.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            if (galleryState.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchChange("") },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = s.clear,
                                        modifier = Modifier.size(16.dp),
                                        tint = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Box {
                        StudioSurfaceButton(
                            onClick = { showSortMenu = true },
                            icon = Icons.AutoMirrored.Outlined.Sort,
                            label = when (galleryState.sortMode) {
                                DesktopGallerySort.UPDATED -> s.sortUpdated
                                DesktopGallerySort.NAME -> s.sortName
                                DesktopGallerySort.CREATED -> s.sortCreated
                            },
                            height = 42.dp
                        )
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = cs.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text(s.sortUpdated) },
                                onClick = {
                                    onSortChange(DesktopGallerySort.UPDATED)
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.sortName) },
                                onClick = {
                                    onSortChange(DesktopGallerySort.NAME)
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.sortCreated) },
                                onClick = {
                                    onSortChange(DesktopGallerySort.CREATED)
                                    showSortMenu = false
                                }
                            )
                        }
                    }

                    StudioSurfaceButton(
                        onClick = { showCollabDialog = true },
                        icon = Icons.Outlined.Groups,
                        label = s.collab.button,
                        height = 42.dp
                    )

                    StudioSurfaceButton(
                        onClick = { showTemplatesDialog = true },
                        icon = Icons.Outlined.GridView,
                        label = "Şablonlar",
                        height = 42.dp
                    )

                    StudioSurfaceButton(
                        onClick = { showCommunityDialog = true },
                        icon = Icons.Outlined.Public,
                        label = "Topluluk",
                        height = 42.dp
                    )

                    StudioSurfaceButton(
                        onClick = { showUpdateDialog = true },
                        selected = updateState is DesktopUpdateState.Available,
                        icon = Icons.Outlined.SystemUpdate,
                        height = 42.dp
                    )

                    StudioSurfaceButton(
                        onClick = { showThemeDialog = true },
                        icon = Icons.Outlined.Palette,
                        height = 42.dp
                    )

                    StudioSurfaceButton(
                        onClick = { showLanguageDialog = true },
                        icon = Icons.Outlined.Language,
                        label = language.name,
                        height = 42.dp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (filtered.isEmpty() && !galleryState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(cs.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Brush,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = if (galleryState.searchQuery.isNotBlank()) s.noSearchMatch else s.noProjectsYet,
                            color = cs.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Button(
                            onClick = { showNewDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.primary,
                                contentColor = cs.onPrimary
                            )
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.openFirstCanvas)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 250.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    items(filtered, key = { it.id }) { project ->
                        DesktopProjectCard(
                            project = project,
                            onClick = { onOpenProject(project.id) },
                            onRename = { renameTarget = project },
                            onDuplicate = { onDuplicateProject(project.id) },
                            onDelete = { deleteTarget = project }
                        )
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        DesktopNewCanvasDialog(
            onDismiss = { showNewDialog = false },
            onCreate = { name, w, h, bg, transparent ->
                showNewDialog = false
                onCreateProject(name, w, h, bg, transparent)
            }
        )
    }

    renameTarget?.let { target ->
        var editedName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = cs.surfaceContainerHigh,
            title = { Text(s.editNameTitle, color = cs.onSurface) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    singleLine = true,
                    label = { Text(s.drawingNameLabel) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = editedName.trim()
                    if (clean.isNotEmpty()) {
                        onRenameProject(target.id, clean)
                    }
                    renameTarget = null
                }) {
                    Text(s.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(s.cancel) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = cs.surfaceContainerHigh,
            title = { Text(s.deleteDrawingTitle, color = cs.onSurface) },
            text = { Text(s.deleteDrawingBody(target.name), color = cs.onSurfaceVariant) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError
                    ),
                    onClick = {
                        onDeleteProject(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(s.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(s.cancel) }
            }
        )
    }

    if (showThemeDialog) {
        DesktopThemePickerDialog(
            currentPreset = themePreset,
            darkTheme = darkTheme,
            onSelectTheme = onSelectTheme,
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showLanguageDialog) {
        DesktopLanguagePickerDialog(
            currentLanguage = language,
            onSelectLanguage = onSelectLanguage,
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showUpdateDialog) {
        DesktopUpdateDialog(
            currentVersion = DESKTOP_APP_VERSION,
            repoSlug = updateRepoSlug,
            updateState = updateState,
            onSaveRepoSlug = onSaveUpdateRepoSlug,
            onCheckNow = onCheckUpdates,
            onDownloadAndApply = onDownloadAndApplyUpdate,
            onDismiss = { showUpdateDialog = false }
        )
    }

    if (showCollabDialog) {
        DesktopCollabDialog(
            collabState = collabState,
            defaultDisplayName = defaultCollabDisplayName,
            onStartLanDiscovery = onStartLanDiscovery,
            onStopLanDiscovery = onStopLanDiscovery,
            onHostInternetRoom = { displayName, maxP, pin, isPublic ->
                showCollabDialog = false
                onHostInternetCollab(displayName, maxP, pin, isPublic)
            },
            onJoinInternetRoom = { code, displayName, pin ->
                showCollabDialog = false
                onJoinInternetCollab(code, displayName, pin)
            },
            onHostLanRoom = { displayName, maxP, pin ->
                showCollabDialog = false
                onHostLanCollab(displayName, maxP, pin)
            },
            onJoinLanRoom = { host, port, displayName, pin ->
                showCollabDialog = false
                onJoinLanCollab(host, port, displayName, pin)
            },
            onUpdateMaxParticipants = {},
            onLeaveRoom = {},
            onClearError = onClearCollabError,
            onDismiss = { showCollabDialog = false }
        )
    }

    if (showCommunityDialog) {
        DesktopCommunityDialog(
            controller = controller,
            settings = settings,
            onOpenRemixedProject = { showCommunityDialog = false },
            onDismiss = { showCommunityDialog = false }
        )
    }

    if (showTemplatesDialog) {
        DesktopTemplatesDialog(
            settings = settings,
            onUpdateCatalogUrl = { controller.saveTemplateCatalogUrl(it) },
            onOpenTemplate = { title, pngBytes, w, h ->
                showTemplatesDialog = false
                controller.openProjectFromTemplate(title, pngBytes, w, h)
            },
            onDismiss = { showTemplatesDialog = false }
        )
    }
}

@Composable
private fun DesktopProjectCard(
    project: ProjectSummary,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var menuOpen by remember { mutableStateOf(false) }
    var thumbBitmap by remember(project.thumbnailPath, project.updatedAt) {
        mutableStateOf<ImageBitmap?>(null)
    }

    LaunchedEffect(project.thumbnailPath, project.updatedAt) {
        val path = project.thumbnailPath
        thumbBitmap = if (path != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(path)
                    if (!file.exists()) return@runCatching null
                    val skiaImg = SkiaImage.makeFromEncoded(file.readBytes())
                    try {
                        Bitmap.makeFromImage(skiaImg).asComposeImageBitmap()
                    } finally {
                        skiaImg.close()
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(cs.surfaceContainer)
            ) {
                val bmp = thumbBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = project.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (project.hasMotion) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.tertiaryContainer.copy(alpha = 0.92f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Animation,
                                contentDescription = null,
                                tint = cs.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = s.badgeAnimated,
                                color = cs.onTertiaryContainer,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainerHighest.copy(alpha = 0.85f))
                    ) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = null,
                            tint = cs.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = cs.surfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            text = { Text(s.rename) },
                            onClick = {
                                menuOpen = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                            text = { Text(s.duplicate) },
                            onClick = {
                                menuOpen = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(Icons.Outlined.Delete, contentDescription = null, tint = cs.error)
                            },
                            text = { Text(s.delete, color = cs.error) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = project.name,
                    color = cs.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${project.canvasWidth}×${project.canvasHeight} • ${s.layerCountFmt(project.layerCount)}",
                        color = cs.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    Text(
                        text = formatDesktopRelativeTime(project.updatedAt, s),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopNewCanvasDialog(
    onDismiss: () -> Unit,
    onCreate: (String, Int, Int, Int, Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var name by remember { mutableStateOf(s.defaultSketchName) }
    var selectedPresetIdx by remember { mutableStateOf(0) }
    var customWidthText by remember { mutableStateOf("1920") }
    var customHeightText by remember { mutableStateOf("1080") }
    var transparentBg by remember { mutableStateOf(false) }

    val bgOptions = listOf(
        0xFFF7F4EE.toInt() to s.colorCream,
        0xFFFFFFFF.toInt() to s.colorWhite,
        0xFF1A1A1F.toInt() to s.colorCharcoal,
        0xFF0E0E11.toInt() to s.colorBlack
    )
    var selectedBgIdx by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerLow,
        title = {
            Text(
                text = s.newCanvasTitle,
                color = cs.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(s.drawingNameLabel) },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = s.canvasSizeLabel,
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DESKTOP_CANVAS_PRESETS.forEachIndexed { idx, preset ->
                        val selected = idx == selectedPresetIdx
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedPresetIdx = idx },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = preset.labelSelector(s),
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    text = "${preset.width}×${preset.height}",
                                    style = TabularLabelStyle
                                )
                            }
                        }
                    }

                    val customIdx = DESKTOP_CANVAS_PRESETS.size
                    val customSelected = selectedPresetIdx == customIdx
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedPresetIdx = customIdx },
                        shape = RoundedCornerShape(14.dp),
                        color = if (customSelected) cs.primaryContainer else cs.surfaceContainerHigh
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = s.customSizePresetLabel,
                                    color = if (customSelected) cs.onPrimaryContainer else cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = if (customSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    text = s.customSizeRangeHint,
                                    color = if (customSelected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                            if (customSelected) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = customWidthText,
                                        onValueChange = { v ->
                                            customWidthText = v.filter { ch -> ch.isDigit() }.take(4)
                                        },
                                        singleLine = true,
                                        label = { Text(s.widthPxLabel, fontSize = 11.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val oldW = customWidthText
                                            customWidthText = customHeightText
                                            customHeightText = oldW
                                        }
                                    ) {
                                        Icon(
                                            Icons.Outlined.SwapHoriz,
                                            contentDescription = null,
                                            tint = cs.onPrimaryContainer
                                        )
                                    }
                                    OutlinedTextField(
                                        value = customHeightText,
                                        onValueChange = { v ->
                                            customHeightText = v.filter { ch -> ch.isDigit() }.take(4)
                                        },
                                        singleLine = true,
                                        label = { Text(s.heightPxLabel, fontSize = 11.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { transparentBg = !transparentBg }
                        .padding(vertical = 2.dp)
                ) {
                    Checkbox(
                        checked = transparentBg,
                        onCheckedChange = { transparentBg = it }
                    )
                    Text(
                        text = s.transparentBgLabel,
                        color = cs.onSurface,
                        fontSize = 13.sp
                    )
                }

                if (!transparentBg) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        bgOptions.forEachIndexed { idx, (argb, label) ->
                            val selected = idx == selectedBgIdx
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedBgIdx = idx },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                    )
                                    Text(
                                        text = label,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val (w, h) = if (selectedPresetIdx >= DESKTOP_CANVAS_PRESETS.size) {
                    val parsedW = (customWidthText.toIntOrNull() ?: 1920).coerceIn(320, 4096)
                    val parsedH = (customHeightText.toIntOrNull() ?: 1080).coerceIn(320, 4096)
                    parsedW to parsedH
                } else {
                    val p = DESKTOP_CANVAS_PRESETS[selectedPresetIdx]
                    p.width to p.height
                }
                onCreate(
                    name.trim().ifBlank { s.defaultSketchName },
                    w,
                    h,
                    bgOptions[selectedBgIdx].first,
                    transparentBg
                )
            }) {
                Text(s.openCanvasBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        }
    )
}

private fun formatDesktopRelativeTime(timestampMs: Long, s: StudioStrings): String {
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1 -> s.justNow
        hours < 1 -> s.minsAgo(mins)
        days < 1 -> s.hoursAgo(hours)
        else -> s.daysAgo(days)
    }
}
