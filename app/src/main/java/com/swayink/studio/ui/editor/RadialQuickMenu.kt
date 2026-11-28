package com.swayink.studio.ui.editor

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.RadialMenuSlotAction
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RadialQuickMenu(
    visible: Boolean,
    anchorX: Float,
    anchorY: Float,
    hoveredSlotIndex: Int,
    slots: List<RadialMenuSlotAction>,
    activeColorArgb: Int,
    isPlaying: Boolean,
    hapticsEnabled: Boolean,
    onSelectSlot: (RadialMenuSlotAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(hoveredSlotIndex) {
        if (hoveredSlotIndex >= 0 && hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    var appeared by remember(anchorX, anchorY) { mutableStateOf(false) }
    LaunchedEffect(anchorX, anchorY) { appeared = true }

    val animProgress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.15f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "radialSpring"
    )

    val density = LocalDensity.current
    val outerRadiusPx = with(density) { layout.radialOuterRadiusDp.dp.toPx() }
    val innerRadiusPx = with(density) { layout.radialInnerRadiusDp.dp.toPx() }
    val itemOrbitPx = with(density) { layout.radialItemOrbitDp.dp.toPx() }
    val wheelSizeDp = layout.radialWheelSizeDp.dp
    val slotSize = if (layout.isPhone) 52.dp else 62.dp
    val centerSize = if (layout.isPhone) 58.dp else 72.dp
    val iconSize = if (layout.isPhone) 19.dp else 22.dp
    val labelSize = if (layout.isPhone) 9.sp else 10.sp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val marginPx = outerRadiusPx + with(density) { 16.dp.toPx() }
        val clampedCx = anchorX.coerceIn(marginPx, (maxW - marginPx).coerceAtLeast(marginPx))
        val clampedCy = anchorY.coerceIn(marginPx, (maxH - marginPx).coerceAtLeast(marginPx))

        val halfWheelPx = with(density) { (wheelSizeDp / 2).toPx() }

        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (clampedCx - halfWheelPx).roundToInt(),
                        (clampedCy - halfWheelPx).roundToInt()
                    )
                }
                .size(wheelSizeDp)
                .scale(animProgress)
                .alpha(animProgress.coerceIn(0f, 1f))
        ) {
            val count = slots.size.coerceAtLeast(1)
            val stepDeg = 360f / count

            val discColor = cs.surfaceContainerHigh
            val hoveredWedgeColor = cs.primaryContainer
            val subtleSepColor = cs.surfaceContainerLowest.copy(alpha = 0.45f)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val ringMid = (outerRadiusPx + innerRadiusPx) * 0.5f
                val ringThickness = outerRadiusPx - innerRadiusPx

                drawCircle(
                    color = Color.Black.copy(alpha = 0.28f),
                    radius = outerRadiusPx + 6f,
                    center = c
                )

                drawCircle(
                    color = discColor,
                    radius = ringMid,
                    center = c,
                    style = Stroke(width = ringThickness)
                )

                if (hoveredSlotIndex in 0 until count) {
                    val startAngle = -90f + hoveredSlotIndex * stepDeg - stepDeg * 0.5f
                    drawArc(
                        color = hoveredWedgeColor,
                        startAngle = startAngle,
                        sweepAngle = stepDeg,
                        useCenter = false,
                        topLeft = Offset(c.x - ringMid, c.y - ringMid),
                        size = Size(ringMid * 2f, ringMid * 2f),
                        style = Stroke(width = ringThickness)
                    )
                }

                for (i in 0 until count) {
                    val divAngleRad = ((-90f + i * stepDeg - stepDeg * 0.5f) * PI / 180.0).toFloat()
                    val x1 = c.x + cos(divAngleRad) * (innerRadiusPx + 8f)
                    val y1 = c.y + sin(divAngleRad) * (innerRadiusPx + 8f)
                    val x2 = c.x + cos(divAngleRad) * (outerRadiusPx - 8f)
                    val y2 = c.y + sin(divAngleRad) * (outerRadiusPx - 8f)
                    drawLine(
                        color = subtleSepColor,
                        start = Offset(x1, y1),
                        end = Offset(x2, y2),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(centerSize)
                    .clip(CircleShape)
                    .background(cs.surfaceContainerHighest)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(if (layout.isPhone) 18.dp else 22.dp)
                            .clip(CircleShape)
                            .background(Color(activeColorArgb))
                    )
                    Text(
                        text = s.close,
                        color = cs.onSurfaceVariant,
                        fontSize = if (layout.isPhone) 8.sp else 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            slots.forEachIndexed { idx, slot ->
                val angleRad = ((-90f + idx * stepDeg) * PI / 180.0).toFloat()
                val slotX = halfWheelPx + cos(angleRad) * itemOrbitPx
                val slotY = halfWheelPx + sin(angleRad) * itemOrbitPx
                val slotHalfPx = with(density) { (slotSize / 2).toPx() }
                val isHovered = idx == hoveredSlotIndex

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (slotX - slotHalfPx).roundToInt(),
                                (slotY - slotHalfPx).roundToInt()
                            )
                        }
                        .size(slotSize)
                        .clip(CircleShape)
                        .clickable {
                            if (hapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            onSelectSlot(slot)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = slotIcon(slot, isPlaying),
                            contentDescription = s.radialSlot(slot),
                            tint = if (isHovered) cs.onPrimaryContainer else cs.onSurface,
                            modifier = Modifier.size(iconSize)
                        )
                        Text(
                            text = if (slot == RadialMenuSlotAction.PLAY_PAUSE && isPlaying) s.stopBtn else s.radialSlotShort(slot),
                            color = if (isHovered) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            fontSize = labelSize,
                            fontWeight = if (isHovered) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun slotIcon(slot: RadialMenuSlotAction, isPlaying: Boolean): ImageVector = when (slot) {
    RadialMenuSlotAction.BRUSH -> Icons.Outlined.Brush
    RadialMenuSlotAction.ERASER -> Icons.Outlined.AutoFixHigh
    RadialMenuSlotAction.EYEDROPPER -> Icons.Outlined.Colorize
    RadialMenuSlotAction.COLOR_WHEEL -> Icons.Outlined.ColorLens
    RadialMenuSlotAction.UNDO -> Icons.AutoMirrored.Outlined.Undo
    RadialMenuSlotAction.REDO -> Icons.AutoMirrored.Outlined.Redo
    RadialMenuSlotAction.LAYER_MOTION -> Icons.Outlined.Animation
    RadialMenuSlotAction.PLAY_PAUSE -> if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow
    RadialMenuSlotAction.LAYERS -> Icons.Outlined.Layers
    RadialMenuSlotAction.PIVOT_EDIT -> Icons.Outlined.MyLocation
    RadialMenuSlotAction.TOGGLE_GRID -> Icons.Outlined.GridOn
    RadialMenuSlotAction.ONION_SKIN -> Icons.Outlined.Layers
    RadialMenuSlotAction.FIT_CANVAS -> Icons.Outlined.FitScreen
    RadialMenuSlotAction.CLEAR_LAYER -> Icons.Outlined.CleaningServices
    RadialMenuSlotAction.ADD_PHOTO -> Icons.Outlined.AddPhotoAlternate
}
