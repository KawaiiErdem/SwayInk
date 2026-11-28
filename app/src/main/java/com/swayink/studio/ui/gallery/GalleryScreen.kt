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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.BuildConfig
import com.swayink.studio.core.engine.AppLanguage
import com.swayink.studio.core.engine.ProjectSummary
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.StudioThemePreset
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.i18n.StudioStrings
import com.swayink.studio.ui.editor.SPenSettingsDialog
import com.swayink.studio.ui.editor.UpdateDialog
import com.swayink.studio.ui.state.GallerySortOrder
import com.swayink.studio.ui.state.GalleryUiState
import com.swayink.studio.ui.theme.LanguagePickerDialog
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
    onInstallReadyApk: (UpdateUiState.ReadyToInstall) -> InstallLaunchResult
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current

    var showNewCanvasDialog by remember { mutableStateOf(false) }
    var showSPenDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val sortLabel = when (state.sortOrder) {
        GallerySortOrder.UPDATED -> s.sortUpdated
        GallerySortOrder.NAME -> s.sortName
        GallerySortOrder.CREATED -> s.sortCreated
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Draw,
                            contentDescription = s.appTitle,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = s.appTitle,
                            color = cs.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.worksCount(state.projects.size),
                            style = TabularLabelStyle.copy(fontSize = 11.sp)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(0.12f))

                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    placeholder = {
                        Text(s.searchHint, color = cs.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 13.sp)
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
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )

                Box {
                    StudioSurfaceButton(
                        onClick = { sortMenuExpanded = true },
                        icon = Icons.AutoMirrored.Outlined.Sort,
                        label = sortLabel,
                        height = 42.dp
                    )
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        containerColor = cs.surfaceContainerHighest
                    ) {
                        GallerySortOrder.entries.forEach { order ->
                            val label = when (order) {
                                GallerySortOrder.UPDATED -> s.sortUpdated
                                GallerySortOrder.NAME -> s.sortName
                                GallerySortOrder.CREATED -> s.sortCreated
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        label,
                                        color = if (order == state.sortOrder) cs.primary else cs.onSurface,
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

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = cs.primary)
            }
        } else if (state.projects.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 250.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.projects, key = { it.id }) { summary ->
                    ProjectGalleryCard(
                        summary = summary,
                        languageCode = state.spenSettings.language.code,
                        onOpen = { onOpenProject(summary.id) },
                        onRename = { renameTarget = summary },
                        onDuplicate = { onDuplicateProject(summary.id) },
                        onDelete = { deleteTarget = summary }
                    )
                }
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
}

@Composable
private fun ProjectGalleryCard(
    summary: ProjectSummary,
    languageCode: String,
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

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainer
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(16.dp))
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
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                            .padding(8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainer.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayCircleOutline,
                            contentDescription = null,
                            tint = cs.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.name,
                        color = cs.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${summary.canvasWidth}×${summary.canvasHeight} • ${s.layerCountFmt(summary.layerCount)} • ${formatRelativeTime(summary.updatedAt, s, languageCode)}",
                        style = TabularLabelStyle.copy(fontSize = 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant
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
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    var selectedBg by remember { mutableIntStateOf(bgSwatches[0]) }
    var transparent by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerLow,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(s.newCanvasTitle, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    val preset = presets[selectedPresetIdx]
                    onCreate(name, preset.width, preset.height, selectedBg, transparent)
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
