package com.swayink.studio.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.MotionMath
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioBadge
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSectionHeader
import com.swayink.studio.ui.theme.StudioSliderRow
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.ui.theme.TabularLabelStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayerMotionPanel(
    layer: DrawingLayer?,
    canvasWidth: Int,
    canvasHeight: Int,
    loopDurationSec: Float,
    isPlaying: Boolean,
    isPivotEditMode: Boolean,
    onTogglePlayback: () -> Unit,
    onTogglePivotEditMode: () -> Unit,
    onSetPivotMode: (PivotMode) -> Unit,
    onUpdateMotion: (Boolean, (LayerMotion) -> LayerMotion) -> Unit,
    onToggleEffect: (MotionEffectType) -> Unit,
    onUpdateEffect: (String, Boolean, (LayerTransformEffect) -> LayerTransformEffect) -> Unit,
    onLoopDurationChange: (Float) -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current

    Surface(
        modifier = if (layout.isTablet) {
            modifier
                .width(334.dp)
                .fillMaxHeight()
        } else {
            modifier
                .fillMaxWidth()
                .fillMaxHeight()
        },
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow
    ) {
        if (layer == null) {
            Box(modifier = Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                Text(s.noLayerSelected, color = cs.onSurfaceVariant)
            }
            return@Surface
        }

        val motion = layer.motion
        val (resolvedPx, resolvedPy) = MotionMath.resolvePivot(layer, canvasWidth, canvasHeight)

        Column(
            modifier = Modifier
                .padding(if (layout.isPhone) 12.dp else 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudioSectionHeader(
                title = s.layerMotionTitle,
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StudioSurfaceButton(
                            onClick = onTogglePlayback,
                            selected = isPlaying,
                            accent = semantic.success,
                            icon = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            label = if (isPlaying) s.stopBtn else s.previewBtn,
                            height = 32.dp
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
                    }
                }
            )
            Text(
                text = s.selectedLayerFmt(layer.name),
                color = cs.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )

            StudioHairlineDivider()

            StudioSectionHeader(
                title = s.pivotSectionTitle,
                trailing = {
                    Text(
                        text = "${resolvedPx.roundToInt()}, ${resolvedPy.roundToInt()}",
                        style = TabularLabelStyle.copy(fontSize = 11.sp)
                    )
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceContainer)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PivotMode.entries.forEach { mode ->
                    val selected = motion.pivotMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) cs.primaryContainer else cs.surfaceContainer)
                            .clickable { onSetPivotMode(mode) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = s.pivotMode(mode),
                            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            StudioSurfaceButton(
                onClick = onTogglePivotEditMode,
                selected = isPivotEditMode,
                icon = Icons.Outlined.MyLocation,
                label = if (isPivotEditMode) s.pivotEditActive else s.pivotEditStart,
                modifier = Modifier.fillMaxWidth(),
                height = 40.dp
            )

            StudioHairlineDivider()

            StudioSectionHeader(
                title = s.motionEffectsTitle,
                trailing = {
                    StudioBadge(text = s.activeEffectsBadge(motion.effects.count { it.enabled }))
                }
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                MotionEffectType.entries.forEach { effectType ->
                    val active = motion.effects.any { it.type == effectType }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleEffect(effectType) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) cs.primaryContainer else cs.surfaceContainerHigh
                    ) {
                        Text(
                            text = s.motionEffect(effectType),
                            color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            motion.effects.forEach { effect ->
                MotionEffectCard(
                    effect = effect,
                    onUpdate = { recordUndo, updater -> onUpdateEffect(effect.id, recordUndo, updater) },
                    onRemove = { onToggleEffect(effect.type) }
                )
            }

            StudioHairlineDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.boilTitle, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(s.boilSubtitle, color = cs.onSurfaceVariant, fontSize = 11.sp)
                }
                Switch(
                    checked = motion.boilEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateMotion(true) { it.copy(boilEnabled = enabled) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = cs.onPrimary,
                        checkedTrackColor = cs.primary
                    )
                )
            }

            if (motion.boilEnabled) {
                StudioSliderRow(
                    label = s.boilIntensityLabel,
                    valueText = "${String.format("%.1f", motion.boilAmplitude)} px",
                    value = motion.boilAmplitude,
                    valueRange = 0.5f..12f,
                    onValueChange = { amp ->
                        onUpdateMotion(false) { it.copy(boilAmplitude = amp) }
                    },
                    accent = cs.tertiary
                )
                StudioSliderRow(
                    label = s.boilSpeedLabel,
                    valueText = "${motion.boilFps} FPS",
                    value = motion.boilFps.toFloat(),
                    valueRange = 2f..24f,
                    onValueChange = { fps ->
                        onUpdateMotion(false) { it.copy(boilFps = fps.roundToInt()) }
                    },
                    accent = cs.tertiary
                )
                StudioSliderRow(
                    label = s.boilFramesLabel,
                    valueText = s.boilFramesUnit(motion.boilLoopFrames),
                    value = motion.boilLoopFrames.toFloat(),
                    valueRange = 2f..8f,
                    onValueChange = { cnt ->
                        onUpdateMotion(false) { it.copy(boilLoopFrames = cnt.roundToInt()) }
                    },
                    accent = cs.tertiary
                )
            }

            StudioHairlineDivider()

            StudioSliderRow(
                label = s.loopDurationLabel,
                valueText = "${String.format("%.1f", loopDurationSec)} s",
                value = loopDurationSec,
                valueRange = 0.5f..6.0f,
                onValueChange = onLoopDurationChange
            )
        }
    }
}

@Composable
private fun MotionEffectCard(
    effect: LayerTransformEffect,
    onUpdate: (Boolean, (LayerTransformEffect) -> LayerTransformEffect) -> Unit,
    onRemove: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.motionEffect(effect.type),
                    color = cs.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = s.remove,
                    color = cs.error,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRemove)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            if (effect.type != MotionEffectType.SPIN) {
                val intensityDisplay = if (effect.type == MotionEffectType.ZOOM_PULSE) {
                    "%${(effect.intensity * 100f).roundToInt()}"
                } else {
                    "${effect.intensity.roundToInt()} ${effect.type.unitSuffix}"
                }
                StudioSliderRow(
                    label = when (effect.type) {
                        MotionEffectType.SWING -> s.swingAngleLabel
                        MotionEffectType.BOUNCE -> s.bounceHeightLabel
                        MotionEffectType.ZOOM_PULSE -> s.zoomScaleLabel
                        MotionEffectType.ORBIT -> s.orbitRadiusLabel
                        else -> s.intensityLabel
                    },
                    valueText = intensityDisplay,
                    value = effect.intensity,
                    valueRange = effect.type.minIntensity..effect.type.maxIntensity,
                    onValueChange = { v -> onUpdate(false) { it.copy(intensity = v) } }
                )
            }

            StudioSliderRow(
                label = s.loopCyclesLabel,
                valueText = "${effect.cyclesPerLoop}×",
                value = effect.cyclesPerLoop.toFloat(),
                valueRange = 1f..6f,
                onValueChange = { v -> onUpdate(false) { it.copy(cyclesPerLoop = v.roundToInt().coerceIn(1, 6)) } }
            )

            StudioSliderRow(
                label = s.phaseOffsetLabel,
                valueText = "${effect.phaseDeg.roundToInt()}°",
                value = effect.phaseDeg,
                valueRange = 0f..360f,
                onValueChange = { v -> onUpdate(false) { it.copy(phaseDeg = v) } }
            )

            if (effect.type == MotionEffectType.BOUNCE) {
                StudioSliderRow(
                    label = s.squashStretchLabel,
                    valueText = "%${(effect.squashStretch * 100f).roundToInt()}",
                    value = effect.squashStretch,
                    valueRange = 0f..1f,
                    onValueChange = { v -> onUpdate(false) { it.copy(squashStretch = v) } }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MotionEasing.entries.forEach { ease ->
                    val sel = effect.easing == ease
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) cs.primaryContainer else cs.surfaceContainer)
                            .clickable { onUpdate(true) { it.copy(easing = ease) } }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = s.motionEasing(ease),
                            color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                StudioSurfaceButton(
                    onClick = { onUpdate(true) { it.copy(reverseDirection = !it.reverseDirection) } },
                    selected = effect.reverseDirection,
                    icon = Icons.Outlined.SwapHoriz,
                    height = 30.dp,
                    contentPaddingHorizontal = 6.dp
                )
            }
        }
    }
}
