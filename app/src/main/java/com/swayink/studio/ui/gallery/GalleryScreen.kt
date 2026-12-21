package com.swayink.studio.ui.gallery

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.BuildConfig
import com.swayink.studio.core.collab.CollabSessionSnapshot
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.ProjectSummary
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.i18n.StudioStrings
import com.swayink.studio.ui.community.CommunityDialog
import com.swayink.studio.ui.templates.TemplateBrowserDialog
import com.swayink.studio.ui.editor.CollabDialog
import com.swayink.studio.ui.editor.SPenSettingsDialog
import com.swayink.studio.ui.editor.UpdateDialog
import com.swayink.studio.ui.state.GallerySortOrder
import com.swayink.studio.ui.state.GalleryUiState
import com.swayink.studio.ui.theme.LanguagePickerDialog
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioBadge
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.ui.theme.TabularLabelStyle
import com.swayink.studio.ui.theme.ThemePickerDialog
import com.swayink.studio.update.InstallLaunchResult
import com.swayink.studio.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GalleryScreen(
    state: GalleryUiState,
    collabState: CollabSessionSnapshot,
    onOpenProject: (String) -> Unit,
    onCreateProject: (String, Int, Int, Int, Boolean) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (GallerySortOrder) -> Unit,
    onUpdateSPenSettings: (SPenSettings) -> Unit,
    onUpdateTheme: (StudioThemePreset, Boolean) -> Unit,
    onUpdateLanguage: (AppLanguage) -> Unit,
    onCheckUpdates: (String) -> Unit,
    onDownloadUpdate: (UpdateUiState.Available) -> Unit,
    onInstallReadyApk: (UpdateUiState.ReadyToInstall) -> InstallLaunchResult,
    onCollabDiscoveryActive: (Boolean) -> Unit,
    onStartInternetCollabHost: (displayName: String, roomName: String, maxParticipants: Int, pin: String, isPublic: Boolean) -> Unit,
    onJoinInternetCollabRoom: (displayName: String, roomCode: String, pin: String) -> Unit,
    onStartLanCollabHost: (displayName: String, roomName: String, maxParticipants: Int, port: Int, pin: String) -> Unit,
    onJoinLanCollabRoom: (displayName: String, hostAddress: String, port: Int, pin: String) -> Unit,
    onImportCommunityRemix: (ProjectDocument) -> Unit,
    onCreateFromTemplate: (title: String, pngBytes: ByteArray, width: Int, height: Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current

    var showNewCanvasDialog by remember { mutableStateOf(false) }
    var showSPenDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showCollabDialog by remember { mutableStateOf(false) }
    var showCommunityDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    val sortLabel = when (state.sortOrder) {
        GallerySortOrder.UPDATED -> s.sortUpdated
        GallerySortOrder.NAME -> s.sortName
        GallerySortOrder.CREATED -> s.sortCreated
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            when {
                layout.isCompactWidth -> {
                    Surface(
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GalleryBrandHeader(
                                    title = s.appTitle,
                                    worksText = s.worksCount(state.projects.size),
                                    compact = true
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                StudioSurfaceButton(
                                    onClick = { showCollabDialog = true },
                                    icon = Icons.Outlined.Groups,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showTemplatesDialog = true },
                                    icon = Icons.Outlined.GridView,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showCommunityDialog = true },
                                    icon = Icons.Outlined.Public,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showLanguageDialog = true },
                                    icon = Icons.Outlined.Language,
                                    label = state.spenSettings.language.code.uppercase(),
                                    height = 36.dp,
                                    contentPaddingHorizontal = 8.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showThemeDialog = true },
                                    icon = Icons.Outlined.Palette,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showUpdateDialog = true },
                                    selected = state.updateState is UpdateUiState.Available,
                                    icon = Icons.Outlined.SystemUpdate,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showSPenDialog = true },
                                    icon = Icons.Outlined.Tune,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GallerySearchField(
                                    query = state.searchQuery,
                                    onSearchChange = onSearchChange,
                                    hint = s.searchHint,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                )
                                GallerySortButton(
                                    sortOrder = state.sortOrder,
                                    onSortChange = onSortChange,
                                    label = null,
                                    height = 38.dp,
                                    contentPaddingHorizontal = 10.dp
                                )
                            }
                        }
                    }
                }

                layout.isPhoneLandscape -> {
                    Surface(
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GalleryBrandHeader(
                                title = s.appTitle,
                                worksText = null,
                                compact = true
                            )
                            GallerySearchField(
                                query = state.searchQuery,
                                onSearchChange = onSearchChange,
                                hint = s.searchHint,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                            )
                            GallerySortButton(
                                sortOrder = state.sortOrder,
                                onSortChange = onSortChange,
                                label = null,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showCollabDialog = true },
                                icon = Icons.Outlined.Groups,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showTemplatesDialog = true },
                                icon = Icons.Outlined.GridView,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showCommunityDialog = true },
                                icon = Icons.Outlined.Public,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showLanguageDialog = true },
                                icon = Icons.Outlined.Language,
                                label = state.spenSettings.language.code.uppercase(),
                                height = 36.dp,
                                contentPaddingHorizontal = 8.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showThemeDialog = true },
                                icon = Icons.Outlined.Palette,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showUpdateDialog = true },
                                selected = state.updateState is UpdateUiState.Available,
                                icon = Icons.Outlined.SystemUpdate,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            StudioSurfaceButton(
                                onClick = { showSPenDialog = true },
                                icon = Icons.Outlined.Tune,
                                height = 36.dp,
                                contentPaddingHorizontal = 9.dp
                            )
                            Button(
                                onClick = { showNewCanvasDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cs.primary,
                                    contentColor = cs.onPrimary
                                ),
                                shape = RoundedCornerShape(18.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    s.newDrawing,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                layout.isNarrowHeader -> {
                    Surface(
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GalleryBrandHeader(
                                    title = s.appTitle,
                                    worksText = s.worksCount(state.projects.size),
                                    compact = false
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                StudioSurfaceButton(
                                    onClick = { showCollabDialog = true },
                                    icon = Icons.Outlined.Groups,
                                    height = 36.dp,
                                    contentPaddingHorizontal = 9.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showTemplatesDialog = true },
                                    icon = Icons.Outlined.GridView,
                                    height = 40.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showCommunityDialog = true },
                                    icon = Icons.Outlined.Public,
                                    height = 40.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showLanguageDialog = true },
                                    icon = Icons.Outlined.Language,
                                    label = state.spenSettings.language.code.uppercase(),
                                    height = 40.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showThemeDialog = true },
                                    icon = Icons.Outlined.Palette,
                                    height = 40.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showUpdateDialog = true },
                                    selected = state.updateState is UpdateUiState.Available,
                                    icon = Icons.Outlined.SystemUpdate,
                                    height = 40.dp
                                )
                                StudioSurfaceButton(
                                    onClick = { showSPenDialog = true },
                                    icon = Icons.Outlined.Tune,
                                    height = 40.dp
                                )
                                Button(
                                    onClick = { showNewCanvasDialog = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = cs.primary,
                                        contentColor = cs.onPrimary
                                    ),
                                    shape = RoundedCornerShape(20.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.newDrawing, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GallerySearchField(
                                    query = state.searchQuery,
                                    onSearchChange = onSearchChange,
                                    hint = s.searchHint,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                )
                                GallerySortButton(
                                    sortOrder = state.sortOrder,
                                    onSortChange = onSortChange,
                                    label = sortLabel,
                                    height = 42.dp,
                                    contentPaddingHorizontal = 12.dp
                                )
                            }
                        }
                    }
                }

                else -> {
                    Surface(
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GalleryBrandHeader(
                                title = s.appTitle,
                                worksText = s.worksCount(state.projects.size),
                                compact = false
                            )

                            Spacer(modifier = Modifier.weight(0.12f))

                            GallerySearchField(
                                query = state.searchQuery,
                                onSearchChange = onSearchChange,
                                hint = s.searchHint,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            )

                            GallerySortButton(
                                sortOrder = state.sortOrder,
                                onSortChange = onSortChange,
                                label = sortLabel,
                                height = 42.dp,
                                contentPaddingHorizontal = 12.dp
                            )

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
                                onClick = { showLanguageDialog = true },
                                icon = Icons.Outlined.Language,
                                label = state.spenSettings.language.code.uppercase(),
                                height = 42.dp
                            )

                            StudioSurfaceButton(
                                onClick = { showThemeDialog = true },
                                icon = Icons.Outlined.Palette,
                                label = s.themeName(state.spenSettings.themePreset),
                                height = 42.dp
                            )

                            StudioSurfaceButton(
                                onClick = { showUpdateDialog = true },
                                selected = state.updateState is UpdateUiState.Available,
                                icon = Icons.Outlined.SystemUpdate,
                                height = 42.dp
                            )

                            StudioSurfaceButton(
                                onClick = { showSPenDialog = true },
                                icon = Icons.Outlined.Tune,
                                height = 42.dp
                            )

                            Button(
                                onClick = { showNewCanvasDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cs.primary,
                                    contentColor = cs.onPrimary
                                ),
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier.height(42.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(s.newDrawing, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = cs.primary)
                }
            } else if (state.projects.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Text(
                            text = if (state.searchQuery.isNotBlank()) s.noSearchMatch else s.noProjectsYet,
                            color = cs.onSurfaceVariant,
                            fontSize = 15.sp
                        )
                        if (state.searchQuery.isBlank()) {
                            Button(
                                onClick = { showNewCanvasDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Text(s.openFirstCanvas)
                            }
                        }
                    }
                }
            } else {
                val gridColumns = when {
                    layout.isCompactWidth -> GridCells.Fixed(2)
                    layout.isPhoneLandscape -> GridCells.Adaptive(minSize = 190.dp)
                    else -> GridCells.Adaptive(minSize = 250.dp)
                }
                val gridPadding = when {
                    layout.isCompactWidth -> PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 84.dp)
                    layout.isPhoneLandscape -> PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    else -> PaddingValues(horizontal = 20.dp, vertical = 6.dp)
                }
                val gridSpacing = if (layout.isPhone) 10.dp else 16.dp
                LazyVerticalGrid(
                    columns = gridColumns,
                    contentPadding = gridPadding,
                    horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                    verticalArrangement = Arrangement.spacedBy(gridSpacing),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.projects, key = { it.id }) { summary ->
                        ProjectGalleryCard(
                            summary = summary,
                            languageCode = state.spenSettings.language.code,
                            compact = layout.isPhone,
                            onOpen = { onOpenProject(summary.id) },
                            onRename = { renameTarget = summary },
                            onDuplicate = { onDuplicateProject(summary.id) },
                            onDelete = { deleteTarget = summary }
                        )
                    }
                }
            }
        }

        if (layout.isCompactWidth) {
            Button(
                onClick = { showNewCanvasDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary
                ),
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(s.newDrawing, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showNewCanvasDialog) {
        NewCanvasDialog(
            onDismiss = { showNewCanvasDialog = false },
            onCreate = { name, w, h, bg, transparent ->
                showNewCanvasDialog = false
                onCreateProject(name, w, h, bg, transparent)
            }
        )
    }

    renameTarget?.let { target ->
        RenameProjectDialog(
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                onRenameProject(target.id, newName)
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = cs.surfaceContainerHigh,
            shape = RoundedCornerShape(26.dp),
            title = {
                Text(s.deleteDrawingTitle, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    s.deleteDrawingBody(target.name),
                    color = cs.onSurfaceVariant,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget = null
                        onDeleteProject(target.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError)
                ) {
                    Text(s.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(s.cancel, color = cs.onSurfaceVariant)
                }
            }
        )
    }

    if (showSPenDialog) {
        SPenSettingsDialog(
            settings = state.spenSettings,
            onUpdate = onUpdateSPenSettings,
            onOpenLanguagePicker = { showLanguageDialog = true },
            onDismiss = { showSPenDialog = false }
        )
    }

    if (showThemeDialog) {
        ThemePickerDialog(
            currentPreset = state.spenSettings.themePreset,
            darkTheme = state.spenSettings.darkTheme,
            onSelectTheme = onUpdateTheme,
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguage = state.spenSettings.language,
            onSelectLanguage = onUpdateLanguage,
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showUpdateDialog) {
        UpdateDialog(
            currentVersion = BuildConfig.VERSION_NAME,
            repoSlug = state.spenSettings.updateRepoSlug,
            updateState = state.updateState,
            onSaveAndCheck = onCheckUpdates,
            onDownloadAndInstall = onDownloadUpdate,
            onInstallReadyApk = onInstallReadyApk,
            onDismiss = { showUpdateDialog = false }
        )
    }

    if (showCollabDialog) {
        DisposableEffect(Unit) {
            onCollabDiscoveryActive(true)
            onDispose { onCollabDiscoveryActive(false) }
        }
        CollabDialog(
            collabState = collabState,
            defaultDisplayName = state.spenSettings.collabDisplayName,
            defaultRoomName = s.defaultSketchName,
            onStartInternetHost = { displayName, roomName, maxParticipants, pin, isPublic ->
                showCollabDialog = false
                onStartInternetCollabHost(displayName, roomName, maxParticipants, pin, isPublic)
            },
            onJoinInternetRoom = { displayName, roomCode, pin ->
                showCollabDialog = false
                onJoinInternetCollabRoom(displayName, roomCode, pin)
            },
            onStartLanHost = { displayName, roomName, maxParticipants, port, pin ->
                showCollabDialog = false
                onStartLanCollabHost(displayName, roomName, maxParticipants, port, pin)
            },
            onJoinLanRoom = { displayName, hostAddress, port, pin ->
                showCollabDialog = false
                onJoinLanCollabRoom(displayName, hostAddress, port, pin)
            },
            onUpdateMaxParticipants = {},
            onLeaveOrStop = {},
            onDismiss = { showCollabDialog = false }
        )
    }

    if (showCommunityDialog) {
        CommunityDialog(
            settings = state.spenSettings,
            onUpdateSettings = onUpdateSPenSettings,
            onImportRemix = { doc ->
                showCommunityDialog = false
                onImportCommunityRemix(doc)
            },
            onDismiss = { showCommunityDialog = false }
        )
    }

    if (showTemplatesDialog) {
        TemplateBrowserDialog(
            settings = state.spenSettings,
            onUpdateCatalogUrl = { url ->
                onUpdateSPenSettings(state.spenSettings.copy(templateCatalogUrl = url))
            },
            onOpenTemplate = { title, pngBytes, w, h ->
                showTemplatesDialog = false
                onCreateFromTemplate(title, pngBytes, w, h)
            },
            onDismiss = { showTemplatesDialog = false }
        )
    }
}

@Composable
private fun GalleryBrandHeader(
    title: String,
    worksText: String?,
    compact: Boolean
) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 32.dp else 38.dp)
                .clip(RoundedCornerShape(if (compact) 11.dp else 14.dp))
                .background(cs.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Draw,
                contentDescription = title,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(if (compact) 17.dp else 20.dp)
            )
        }
        Column {
            Text(
                text = title,
                color = cs.onSurface,
                fontSize = if (compact) 14.sp else 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (worksText != null) {
                Text(
                    text = worksText,
                    style = TabularLabelStyle.copy(fontSize = if (compact) 10.sp else 11.sp)
                )
            }
        }
    }
}

@Composable
private fun GallerySearchField(
    query: String,
    onSearchChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = query,
        onValueChange = onSearchChange,
        singleLine = true,
        placeholder = {
            Text(
                text = hint,
                color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = cs.surfaceContainerHigh,
            unfocusedContainerColor = cs.surfaceContainerHigh,
            focusedTextColor = cs.onSurface,
            unfocusedTextColor = cs.onSurface,
            cursorColor = cs.primary
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
    )
}

@Composable
private fun GallerySortButton(
    sortOrder: GallerySortOrder,
    onSortChange: (GallerySortOrder) -> Unit,
    label: String?,
    height: Dp,
    contentPaddingHorizontal: Dp
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    Box {
        StudioSurfaceButton(
            onClick = { sortMenuExpanded = true },
            icon = Icons.AutoMirrored.Outlined.Sort,
            label = label,
            height = height,
            contentPaddingHorizontal = contentPaddingHorizontal
        )
        DropdownMenu(
            expanded = sortMenuExpanded,
            onDismissRequest = { sortMenuExpanded = false },
            containerColor = cs.surfaceContainerHighest
        ) {
            GallerySortOrder.entries.forEach { order ->
                val itemLabel = when (order) {
                    GallerySortOrder.UPDATED -> s.sortUpdated
                    GallerySortOrder.NAME -> s.sortName
                    GallerySortOrder.CREATED -> s.sortCreated
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            itemLabel,
                            color = if (order == sortOrder) cs.primary else cs.onSurface,
                            fontSize = 13.sp
                        )
                    },
                    onClick = {
                        sortMenuExpanded = false
                        onSortChange(order)
                    }
                )
            }
        }
    }
}

@Composable
private fun ProjectGalleryCard(
    summary: ProjectSummary,
    languageCode: String,
    compact: Boolean = false,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    val bitmapState by produceState<ImageBitmap?>(initialValue = null, summary.thumbnailPath, summary.updatedAt) {
        value = withContext(Dispatchers.IO) {
            val path = summary.thumbnailPath ?: return@withContext null
            val file = File(path)
            if (!file.exists()) return@withContext null
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        }
    }

    val cardRadius = if (compact) 18.dp else 22.dp
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(cardRadius),
        color = cs.surfaceContainer
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .padding(if (compact) 6.dp else 8.dp)
                    .clip(RoundedCornerShape(if (compact) 13.dp else 16.dp))
                    .background(cs.surfaceContainerHighest)
            ) {
                val img = bitmapState
                if (img != null) {
                    Image(
                        bitmap = img,
                        contentDescription = summary.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Draw,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(if (compact) 26.dp else 32.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (compact) 6.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (summary.hasMotion) {
                        StudioBadge(text = s.badgeAnimated)
                    }
                    if (summary.frameCount > 1) {
                        StudioBadge(text = s.badgeFrames(summary.frameCount), color = semantic.success)
                    }
                }

                if (summary.hasMotion) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(if (compact) 6.dp else 8.dp)
                            .size(if (compact) 26.dp else 30.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainer.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayCircleOutline,
                            contentDescription = null,
                            tint = cs.onSurface,
                            modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (compact) 10.dp else 14.dp,
                        end = if (compact) 2.dp else 6.dp,
                        top = if (compact) 2.dp else 4.dp,
                        bottom = if (compact) 8.dp else 10.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.name,
                        color = cs.onSurface,
                        fontSize = if (compact) 12.5.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${summary.canvasWidth}×${summary.canvasHeight} • ${s.layerCountFmt(summary.layerCount)} • ${formatRelativeTime(summary.updatedAt, s, languageCode)}",
                        style = TabularLabelStyle.copy(fontSize = if (compact) 10.sp else 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = if (compact) Modifier.size(32.dp) else Modifier
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = if (compact) Modifier.size(18.dp) else Modifier
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = cs.surfaceContainerHighest
                    ) {
                        DropdownMenuItem(
                            text = { Text(s.edit, color = cs.onSurface, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.Draw, null, tint = cs.onSurfaceVariant) },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(s.rename, color = cs.onSurface, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = cs.onSurfaceVariant) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(s.duplicate, color = cs.onSurface, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = cs.onSurfaceVariant) },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(s.delete, color = cs.error, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = cs.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

private data class CanvasPreset(val label: String, val width: Int, val height: Int)

@Composable
private fun NewCanvasDialog(
    onDismiss: () -> Unit,
    onCreate: (String, Int, Int, Int, Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    val presets = remember(s) {
        listOf(
            CanvasPreset(s.presetTabS10, 1920, 1200),
            CanvasPreset(s.presetSquare, 1080, 1080),
            CanvasPreset(s.presetReels, 1080, 1920),
            CanvasPreset(s.presetFhd, 1920, 1080),
            CanvasPreset(s.presetHigh, 2560, 1600)
        )
    }
    val bgSwatches = remember {
        listOf(
            0xFFF7F4EE.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF0E0E10.toInt(),
            0xFF1D1E22.toInt(),
            0xFFE9E2D0.toInt()
        )
    }

    var name by remember { mutableStateOf(s.defaultSketchName) }
    var selectedPresetIdx by remember(layout.isCompactWidth) {
        mutableIntStateOf(if (layout.isCompactWidth) 2 else 0)
    }
    var selectedBg by remember { mutableIntStateOf(bgSwatches[0]) }
    var transparent by remember { mutableStateOf(false) }
    var customWidthText by remember { mutableStateOf("1920") }
    var customHeightText by remember { mutableStateOf("1080") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerLow,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(s.newCanvasTitle, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = (layout.heightDp * 0.65f).dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.drawingNameLabel, color = cs.onSurfaceVariant) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.surfaceContainerHighest,
                        focusedTextColor = cs.onSurface,
                        unfocusedTextColor = cs.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(s.canvasSizeLabel, color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEachIndexed { idx, preset ->
                        val selected = idx == selectedPresetIdx
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedPresetIdx = idx },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                        ) {
                            Text(
                                text = preset.label,
                                color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    val customIdx = presets.size
                    val customSelected = selectedPresetIdx == customIdx
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedPresetIdx = customIdx },
                        shape = RoundedCornerShape(12.dp),
                        color = if (customSelected) cs.primaryContainer else cs.surfaceContainerHigh
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                                    fontWeight = FontWeight.Medium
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.transparentBgLabel, color = cs.onSurface, fontSize = 13.sp)
                    Switch(
                        checked = transparent,
                        onCheckedChange = { transparent = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = cs.onPrimary, checkedTrackColor = cs.primary)
                    )
                }

                if (!transparent) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        bgSwatches.forEach { swatch ->
                            val isSelected = swatch == selectedBg
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(swatch))
                                    .then(
                                        if (isSelected) Modifier.border(2.5.dp, cs.primary, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { selectedBg = swatch }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (w, h) = if (selectedPresetIdx >= presets.size) {
                        val parsedW = (customWidthText.toIntOrNull() ?: 1920).coerceIn(320, 4096)
                        val parsedH = (customHeightText.toIntOrNull() ?: 1080).coerceIn(320, 4096)
                        parsedW to parsedH
                    } else {
                        val preset = presets[selectedPresetIdx]
                        preset.width to preset.height
                    }
                    onCreate(name, w, h, selectedBg, transparent)
                },
                colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
            ) {
                Text(s.openCanvasBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel, color = cs.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun RenameProjectDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerHigh,
        shape = RoundedCornerShape(26.dp),
        title = {
            Text(s.editNameTitle, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.surfaceContainerHighest,
                    focusedTextColor = cs.onSurface,
                    unfocusedTextColor = cs.onSurface
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
            ) {
                Text(s.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel, color = cs.onSurfaceVariant)
            }
        }
    )
}

private fun formatRelativeTime(timestampMs: Long, s: StudioStrings, langCode: String): String {
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    return when {
        mins < 1 -> s.justNow
        mins < 60 -> s.minsAgo(mins)
        mins < 1440 -> s.hoursAgo(mins / 60)
        mins < 10080 -> s.daysAgo(mins / 1440)
        else -> SimpleDateFormat("dd MMM", Locale(langCode)).format(Date(timestampMs))
    }
}
