package com.swayink.studio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerImage
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.StudioBadge
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSectionHeader
import com.swayink.studio.ui.theme.StudioSliderRow
import com.swayink.studio.ui.theme.StudioSurfaceButton
import kotlin.math.roundToInt

@Composable
fun LayersPanel(
    layers: List<DrawingLayer>,
    activeLayerId: String,
    isImageEditMode: Boolean,
    onSelectLayer: (String) -> Unit,
    onAddLayer: () -> Unit,
    onAddPhotoLayer: () -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onClearActiveLayer: () -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onRenameLayer: (String, String) -> Unit,
    onSetOpacity: (String, Float) -> Unit,
    onSetBlendMode: (String, LayerBlendMode) -> Unit,
    onMoveLayer: (String, Int) -> Unit,
    onOpenLayerMotion: (String) -> Unit,
    onToggleImageEditMode: () -> Unit,
    onUpdateLayerImage: (Boolean, (LayerImage) -> LayerImage) -> Unit,
    onFitLayerImage: () -> Unit,
    onRemoveLayerImage: () -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    val activeLayer = layers.firstOrNull { it.id == activeLayerId } ?: layers.lastOrNull()
    var renameTarget by remember { mutableStateOf<DrawingLayer?>(null) }

    Surface(
        modifier = if (layout.isTablet) {
            modifier
                .width(332.dp)
                .fillMaxHeight()
        } else {
            modifier
                .fillMaxWidth()
                .fillMaxHeight()
        },
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(if (layout.isPhone) 12.dp else 16.dp)) {
            StudioSectionHeader(
                title = s.layersTitle(layers.size),
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (layout.isPhone) 4.dp else 6.dp)
                    ) {
                        if (layout.isPhone) {
                            StudioSurfaceButton(
                                onClick = onAddPhotoLayer,
                                icon = Icons.Outlined.AddPhotoAlternate,
                                height = 30.dp,
                                contentPaddingHorizontal = 8.dp
                            )
                            StudioSurfaceButton(
                                onClick = onAddLayer,
                                icon = Icons.Outlined.Add,
                                height = 30.dp,
                                contentPaddingHorizontal = 8.dp
                            )
                            if (onClose != null) {
                                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = s.close,
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            StudioSurfaceButton(
                                onClick = onAddPhotoLayer,
                                icon = Icons.Outlined.AddPhotoAlternate,
                                label = s.photoBtn,
                                height = 32.dp,
                                contentPaddingHorizontal = 10.dp
                            )
                            StudioSurfaceButton(
                                onClick = onAddLayer,
                                icon = Icons.Outlined.Add,
                                label = s.addLayerBtn,
                                height = 32.dp,
                                contentPaddingHorizontal = 10.dp
                            )
                        }
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))

            val displayLayers = remember(layers) { layers.reversed() }
            if (layout.isPhone) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(displayLayers, key = { it.id }) { layer ->
                        val isSelected = layer.id == activeLayer?.id
                        LayerCard(
                            layer = layer,
                            selected = isSelected,
                            onSelect = { onSelectLayer(layer.id) },
                            onToggleVisibility = { onToggleVisibility(layer.id) },
                            onToggleLock = { onToggleLock(layer.id) },
                            onOpenMotion = {
                                onSelectLayer(layer.id)
                                onOpenLayerMotion(layer.id)
                            }
                        )
                    }
                    if (activeLayer != null) {
                        item(key = "active_inspector_${activeLayer.id}") {
                            Spacer(modifier = Modifier.height(4.dp))
                            StudioHairlineDivider()
                            ActiveLayerInspectorSection(
                                activeLayer = activeLayer,
                                layerCount = layers.size,
                                isImageEditMode = isImageEditMode,
                                onMoveLayer = onMoveLayer,
                                onRequestRename = { renameTarget = activeLayer },
                                onSetOpacity = onSetOpacity,
                                onSetBlendMode = onSetBlendMode,
                                onToggleImageEditMode = onToggleImageEditMode,
                                onUpdateLayerImage = onUpdateLayerImage,
                                onFitLayerImage = onFitLayerImage,
                                onRemoveLayerImage = onRemoveLayerImage,
                                onDuplicateLayer = onDuplicateLayer,
                                onClearActiveLayer = onClearActiveLayer,
                                onDeleteLayer = onDeleteLayer
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(displayLayers, key = { it.id }) { layer ->
                        val isSelected = layer.id == activeLayer?.id
                        LayerCard(
                            layer = layer,
                            selected = isSelected,
                            onSelect = { onSelectLayer(layer.id) },
                            onToggleVisibility = { onToggleVisibility(layer.id) },
                            onToggleLock = { onToggleLock(layer.id) },
                            onOpenMotion = {
                                onSelectLayer(layer.id)
                                onOpenLayerMotion(layer.id)
                            }
                        )
                    }
                }

                if (activeLayer != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    StudioHairlineDivider()
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ActiveLayerInspectorSection(
                            activeLayer = activeLayer,
                            layerCount = layers.size,
                            isImageEditMode = isImageEditMode,
                            onMoveLayer = onMoveLayer,
                            onRequestRename = { renameTarget = activeLayer },
                            onSetOpacity = onSetOpacity,
                            onSetBlendMode = onSetBlendMode,
                            onToggleImageEditMode = onToggleImageEditMode,
                            onUpdateLayerImage = onUpdateLayerImage,
                            onFitLayerImage = onFitLayerImage,
                            onRemoveLayerImage = onRemoveLayerImage,
                            onDuplicateLayer = onDuplicateLayer,
                            onClearActiveLayer = onClearActiveLayer,
                            onDeleteLayer = onDeleteLayer
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { layer ->
        var text by remember(layer.id) { mutableStateOf(layer.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = cs.surfaceContainerHigh,
            shape = RoundedCornerShape(26.dp),
            title = { Text(s.layerNameTitle, color = cs.onSurface, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.surfaceContainerHighest,
                        focusedTextColor = cs.onSurface,
                        unfocusedTextColor = cs.onSurface
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        renameTarget = null
                        onRenameLayer(layer.id, text)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
                ) {
                    Text(s.ok)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(s.cancel, color = cs.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
private fun ActiveLayerInspectorSection(
    activeLayer: DrawingLayer,
    layerCount: Int,
    isImageEditMode: Boolean,
    onMoveLayer: (String, Int) -> Unit,
    onRequestRename: () -> Unit,
    onSetOpacity: (String, Float) -> Unit,
    onSetBlendMode: (String, LayerBlendMode) -> Unit,
    onToggleImageEditMode: () -> Unit,
    onUpdateLayerImage: (Boolean, (LayerImage) -> LayerImage) -> Unit,
    onFitLayerImage: () -> Unit,
    onRemoveLayerImage: () -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onClearActiveLayer: () -> Unit,
    onDeleteLayer: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioSectionHeader(
            title = activeLayer.name,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onMoveLayer(activeLayer.id, +1) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.ArrowUpward, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { onMoveLayer(activeLayer.id, -1) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.ArrowDownward, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onRequestRename,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.Edit, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
        )

        StudioSliderRow(
            label = s.layerOpacityLabel,
            valueText = "%${(activeLayer.opacity * 100).roundToInt()}",
            value = activeLayer.opacity,
            valueRange = 0f..1f,
            onValueChange = { onSetOpacity(activeLayer.id, it) }
        )

        Text(s.blendModeLabel, color = cs.onSurfaceVariant, fontSize = 11.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LayerBlendMode.entries.forEach { mode ->
                val selected = mode == activeLayer.blendMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) cs.primaryContainer else cs.surfaceContainerHigh)
                        .clickable { onSetBlendMode(activeLayer.id, mode) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = s.blendMode(mode),
                        color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val activeImg = activeLayer.image
        if (activeImg != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioSectionHeader(title = s.photoSettingsHeader)
                    StudioSliderRow(
                        label = s.photoOpacityLabel,
                        valueText = "%${(activeImg.opacity * 100f).roundToInt()}",
                        value = activeImg.opacity,
                        valueRange = 0.05f..1f,
                        onValueChange = { op -> onUpdateLayerImage(false) { it.copy(opacity = op) } }
                    )
                    StudioSliderRow(
                        label = s.photoScaleLabel,
                        valueText = "%${(activeImg.scale * 100f).roundToInt()}",
                        value = activeImg.scale,
                        valueRange = 0.1f..4.0f,
                        onValueChange = { sc -> onUpdateLayerImage(false) { it.copy(scale = sc) } }
                    )
                    StudioSliderRow(
                        label = s.photoRotateLabel,
                        valueText = "${activeImg.rotationDeg.roundToInt()}°",
                        value = activeImg.rotationDeg,
                        valueRange = -180f..180f,
                        onValueChange = { deg -> onUpdateLayerImage(false) { it.copy(rotationDeg = deg) } }
                    )
                    StudioSurfaceButton(
                        onClick = onToggleImageEditMode,
                        selected = isImageEditMode,
                        icon = Icons.Outlined.OpenWith,
                        label = if (isImageEditMode) s.photoMovingOnCanvas else s.photoMoveOnCanvas,
                        modifier = Modifier.fillMaxWidth(),
                        height = 36.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StudioSurfaceButton(
                            onClick = onFitLayerImage,
                            icon = Icons.Outlined.FitScreen,
                            label = s.photoFitBtn,
                            modifier = Modifier.weight(1f),
                            height = 34.dp
                        )
                        StudioSurfaceButton(
                            onClick = onRemoveLayerImage,
                            icon = Icons.Outlined.DeleteOutline,
                            label = s.photoRemoveBtn,
                            accent = cs.error,
                            modifier = Modifier.weight(1f),
                            height = 34.dp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioSurfaceButton(
                onClick = { onDuplicateLayer(activeLayer.id) },
                icon = Icons.Outlined.ContentCopy,
                label = s.duplicate,
                modifier = Modifier.weight(1f)
            )
            StudioSurfaceButton(
                onClick = onClearActiveLayer,
                icon = Icons.Outlined.CleaningServices,
                label = s.clear,
                modifier = Modifier.weight(1f)
            )
            StudioSurfaceButton(
                onClick = { onDeleteLayer(activeLayer.id) },
                enabled = layerCount > 1,
                icon = Icons.Outlined.DeleteOutline,
                accent = cs.error,
                modifier = Modifier.width(42.dp)
            )
        }
    }
}

@Composable
private fun LayerCard(
    layer: DrawingLayer,
    selected: Boolean,
    onSelect: () -> Unit,
    onToggleVisibility: () -> Unit,
    onToggleLock: () -> Unit,
    onOpenMotion: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (layer.image != null) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    tint = if (selected) cs.onPrimaryContainer else cs.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = layer.name,
                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (layer.motion.hasAnyMotion) {
                        StudioBadge(text = s.badgeAnimated)
                    }
                }
                Text(
                    text = s.strokesCountFmt(layer.strokes.size, (layer.opacity * 100).roundToInt()),
                    color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }

            IconButton(onClick = onOpenMotion, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Animation,
                    contentDescription = s.layerMotionTitle,
                    tint = if (layer.motion.hasAnyMotion) cs.tertiary else cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onToggleLock, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = if (layer.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = null,
                    tint = if (layer.locked) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(onClick = onToggleVisibility, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = if (layer.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = null,
                    tint = if (layer.visible) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
