package com.swayink.studio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.ui.theme.TabularLabelStyle

@Composable
fun FrameStripBar(
    frames: List<AnimationFrame>,
    activeFrameIndex: Int,
    onionSkinEnabled: Boolean,
    playbackFps: Int,
    isPlaying: Boolean,
    onSelectFrame: (Int) -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onToggleOnionSkin: () -> Unit,
    onTogglePlayback: () -> Unit,
    onChangeFps: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (layout.isPhone) 18.dp else 22.dp),
        color = cs.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
        when {
            layout.isCompactWidth -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StudioSurfaceButton(
                            onClick = onTogglePlayback,
                            selected = isPlaying,
                            accent = semantic.success,
                            icon = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            height = 32.dp,
                            contentPaddingHorizontal = 8.dp
                        )
                        StudioSurfaceButton(
                            onClick = onToggleOnionSkin,
                            selected = onionSkinEnabled,
                            accent = cs.tertiary,
                            icon = Icons.Outlined.Layers,
                            height = 32.dp,
                            contentPaddingHorizontal = 8.dp
                        )
                        FrameFpsPill(
                            playbackFps = playbackFps,
                            compact = true,
                            onChangeFps = onChangeFps
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        StudioSurfaceButton(
                            onClick = onAddFrame,
                            icon = Icons.Outlined.Add,
                            height = 32.dp,
                            contentPaddingHorizontal = 8.dp
                        )
                        StudioSurfaceButton(
                            onClick = onDuplicateFrame,
                            icon = Icons.Outlined.ContentCopy,
                            height = 32.dp,
                            contentPaddingHorizontal = 8.dp
                        )
                        StudioSurfaceButton(
                            onClick = onDeleteFrame,
                            enabled = frames.size > 1,
                            icon = Icons.Outlined.DeleteOutline,
                            accent = cs.error,
                            height = 32.dp,
                            contentPaddingHorizontal = 8.dp
                        )
                    }
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(frames, key = { _, frame -> frame.id }) { index, frame ->
                            FramePillItem(
                                index = index,
                                strokeCount = frame.layers.sumOf { it.strokes.size },
                                selected = index == activeFrameIndex,
                                width = 68.dp,
                                height = 40.dp,
                                onSelect = { onSelectFrame(index) }
                            )
                        }
                    }
                }
            }

            layout.isPhoneLandscape -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioSurfaceButton(
                        onClick = onTogglePlayback,
                        selected = isPlaying,
                        accent = semantic.success,
                        icon = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        height = 32.dp,
                        contentPaddingHorizontal = 8.dp
                    )
                    StudioSurfaceButton(
                        onClick = onToggleOnionSkin,
                        selected = onionSkinEnabled,
                        accent = cs.tertiary,
                        icon = Icons.Outlined.Layers,
                        height = 32.dp,
                        contentPaddingHorizontal = 8.dp
                    )
                    FrameFpsPill(
                        playbackFps = playbackFps,
                        compact = true,
                        onChangeFps = onChangeFps
                    )
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(frames, key = { _, frame -> frame.id }) { index, frame ->
                            FramePillItem(
                                index = index,
                                strokeCount = frame.layers.sumOf { it.strokes.size },
                                selected = index == activeFrameIndex,
                                width = 68.dp,
                                height = 38.dp,
                                onSelect = { onSelectFrame(index) }
                            )
                        }
                    }
                    StudioSurfaceButton(
                        onClick = onAddFrame,
                        icon = Icons.Outlined.Add,
                        height = 32.dp,
                        contentPaddingHorizontal = 8.dp
                    )
                    StudioSurfaceButton(
                        onClick = onDuplicateFrame,
                        icon = Icons.Outlined.ContentCopy,
                        height = 32.dp,
                        contentPaddingHorizontal = 8.dp
                    )
                    StudioSurfaceButton(
                        onClick = onDeleteFrame,
                        enabled = frames.size > 1,
                        icon = Icons.Outlined.DeleteOutline,
                        accent = cs.error,
                        height = 32.dp,
                        contentPaddingHorizontal = 8.dp
                    )
                }
            }

            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioSurfaceButton(
                        onClick = onTogglePlayback,
                        selected = isPlaying,
                        accent = semantic.success,
                        icon = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        label = if (isPlaying) s.stopBtn else s.playBtn,
                        height = 36.dp
                    )

                    StudioSurfaceButton(
                        onClick = onToggleOnionSkin,
                        selected = onionSkinEnabled,
                        accent = cs.tertiary,
                        icon = Icons.Outlined.Layers,
                        label = s.onionSkinBtn,
                        height = 36.dp
                    )

                    FrameFpsPill(
                        playbackFps = playbackFps,
                        compact = false,
                        onChangeFps = onChangeFps
                    )

                    LazyRow(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(frames, key = { _, frame -> frame.id }) { index, frame ->
                            FramePillItem(
                                index = index,
                                strokeCount = frame.layers.sumOf { it.strokes.size },
                                selected = index == activeFrameIndex,
                                width = 78.dp,
                                height = 44.dp,
                                onSelect = { onSelectFrame(index) }
                            )
                        }
                    }

                    StudioSurfaceButton(
                        onClick = onAddFrame,
                        icon = Icons.Outlined.Add,
                        label = s.addFrameBtn,
                        height = 36.dp
                    )
                    StudioSurfaceButton(
                        onClick = onDuplicateFrame,
                        icon = Icons.Outlined.ContentCopy,
                        height = 36.dp
                    )
                    StudioSurfaceButton(
                        onClick = onDeleteFrame,
                        enabled = frames.size > 1,
                        icon = Icons.Outlined.DeleteOutline,
                        accent = cs.error,
                        height = 36.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun FrameFpsPill(
    playbackFps: Int,
    compact: Boolean,
    onChangeFps: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainerHigh)
            .padding(horizontal = if (compact) 7.dp else 10.dp, vertical = if (compact) 5.dp else 7.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        Text(
            text = "-",
            color = cs.onSurface,
            fontSize = if (compact) 11.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { onChangeFps((playbackFps - 2).coerceAtLeast(6)) }
                .padding(horizontal = if (compact) 4.dp else 6.dp)
        )
        Text(
            text = "$playbackFps FPS",
            style = TabularLabelStyle.copy(
                color = cs.onSurface,
                fontSize = if (compact) 10.sp else 12.sp
            )
        )
        Text(
            text = "+",
            color = cs.onSurface,
            fontSize = if (compact) 11.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { onChangeFps((playbackFps + 2).coerceAtMost(60)) }
                .padding(horizontal = if (compact) 4.dp else 6.dp)
        )
    }
}

@Composable
private fun FramePillItem(
    index: Int,
    strokeCount: Int,
    selected: Boolean,
    width: Dp,
    height: Dp,
    onSelect: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    Surface(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = s.frameLabel(index + 1),
                color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = s.frameShortStrokes(strokeCount),
                color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.78f) else cs.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}
