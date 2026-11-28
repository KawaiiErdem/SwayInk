package com.swayink.studio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.i18n.LocalStrings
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

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "-",
                    color = cs.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onChangeFps((playbackFps - 2).coerceAtLeast(6)) }
                        .padding(horizontal = 6.dp)
                )
                Text(
                    text = "$playbackFps FPS",
                    style = TabularLabelStyle.copy(color = cs.onSurface)
                )
                Text(
                    text = "+",
                    color = cs.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onChangeFps((playbackFps + 2).coerceAtMost(60)) }
                        .padding(horizontal = 6.dp)
                )
            }

            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(frames, key = { _, frame -> frame.id }) { index, frame ->
                    val selected = index == activeFrameIndex
                    val strokeCount = frame.layers.sumOf { it.strokes.size }
                    Surface(
                        modifier = Modifier
                            .width(78.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectFrame(index) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = s.frameLabel(index + 1),
                                color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = s.frameShortStrokes(strokeCount),
                                color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.78f) else cs.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                        }
                    }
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
