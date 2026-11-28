package com.swayink.studio.ui.editor

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.StudioLayoutMode
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSectionHeader
import com.swayink.studio.ui.theme.TabularLabelStyle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class DragTarget {
    NONE,
    HUE_RING,
    SV_BOX
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPanel(
    activeColorArgb: Int,
    canvasBackgroundColor: Int,
    transparentBackground: Boolean,
    recentColors: List<Int>,
    onSelectColor: (Int, Boolean) -> Unit,
    onSelectCanvasBackground: (Int, Boolean, Boolean) -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    var targetMode by remember { mutableIntStateOf(0) }
    val isCanvasMode = targetMode == 1
    val editingColor = if (isCanvasMode) canvasBackgroundColor else activeColorArgb

    val initialHsv = remember {
        FloatArray(3).also { AndroidColor.colorToHSV(editingColor, it) }
    }
    var hue by remember { mutableFloatStateOf(if (initialHsv[1] > 0.01f) initialHsv[0] else 0f) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var lastEmittedArgb by remember { mutableIntStateOf(editingColor) }

    LaunchedEffect(editingColor) {
        if (editingColor != lastEmittedArgb) {
            lastEmittedArgb = editingColor
            val hsvTmp = FloatArray(3)
            AndroidColor.colorToHSV(editingColor, hsvTmp)
            if (hsvTmp[1] > 0.01f) {
                hue = hsvTmp[0]
            }
            sat = hsvTmp[1]
            value = hsvTmp[2]
        }
    }

    val canvasQuickPresets = remember(s) {
        listOf(
            s.colorBlack to 0xFF0E0E10.toInt(),
            s.colorCharcoal to 0xFF1D1E22.toInt(),
            s.colorCream to 0xFFF7F4EE.toInt(),
            s.colorWhite to 0xFFFFFFFF.toInt()
        )
    }

    val curatedPalettes = remember(s) {
        listOf(
            s.paletteWarm to listOf(
                0xFF1A1A1D.toInt(), 0xFFF3F1EC.toInt(), 0xFFE85A34.toInt(),
                0xFFE0A443.toInt(), 0xFF5BB583.toInt(), 0xFF3E7CB1.toInt()
            ),
            s.palettePastel to listOf(
                0xFFF4A29E.toInt(), 0xFFF7D08A.toInt(), 0xFFA3D9B1.toInt(),
                0xFF9AC6E8.toInt(), 0xFFC5AEEB.toInt(), 0xFF6B6570.toInt()
            ),
            s.paletteNeon to listOf(
                0xFFFF3366.toInt(), 0xFFFFAA00.toInt(), 0xFF38F28B.toInt(),
                0xFF28C8FF.toInt(), 0xFFB84DFF.toInt(), 0xFFFFFFFF.toInt()
            )
        )
    }

    val wheelSize = when (layout.mode) {
        StudioLayoutMode.PHONE_PORTRAIT -> 200.dp
        StudioLayoutMode.PHONE_LANDSCAPE -> 180.dp
        StudioLayoutMode.TABLET -> 236.dp
    }

    Surface(
        modifier = if (layout.isTablet) {
            modifier
                .width(316.dp)
                .fillMaxHeight()
        } else {
            modifier
                .fillMaxWidth()
                .fillMaxHeight()
        },
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .padding(if (layout.isPhone) 12.dp else 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceContainer)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(s.tabBrushColor, s.tabCanvasColor).forEachIndexed { idx, label ->
                        val sel = targetMode == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) cs.primaryContainer else Color.Transparent)
                                .clickable { targetMode = idx }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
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

            StudioSectionHeader(
                title = if (isCanvasMode) s.canvasBgTitle else s.brushColorTitle,
                trailing = {
                    Text(
                        text = if (isCanvasMode && transparentBackground) {
                            s.transparentTag
                        } else {
                            String.format("#%06X", editingColor and 0xFFFFFF)
                        },
                        style = TabularLabelStyle.copy(color = cs.onSurface)
                    )
                }
            )

            if (isCanvasMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.transparentBgLabel, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Switch(
                        checked = transparentBackground,
                        onCheckedChange = { onSelectCanvasBackground(canvasBackgroundColor, it, true) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = cs.onPrimary,
                            checkedTrackColor = cs.primary
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    canvasQuickPresets.forEach { (label, swatch) ->
                        val selected = !transparentBackground && canvasBackgroundColor == swatch
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) cs.primaryContainer else cs.surfaceContainerHigh)
                                .clickable { onSelectCanvasBackground(swatch, false, true) }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(swatch))
                            )
                            Text(
                                text = label,
                                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(activeColorArgb))
                    )
                    Column {
                        Text(s.activePigment, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "H:${hue.toInt()}°  S:%${(sat * 100).toInt()}  V:%${(value * 100).toInt()}",
                            style = TabularLabelStyle.copy(fontSize = 11.sp)
                        )
                    }
                }
            }

            HueRingSvPicker(
                hue = hue,
                saturation = sat,
                value = value,
                wheelSize = wheelSize,
                onColorChanged = { h, satVal, vVal, isFinal ->
                    val safeH = (((h % 360f) + 360f) % 360f).coerceIn(0f, 359.999f)
                    val safeS = satVal.coerceIn(0f, 1f)
                    val safeV = vVal.coerceIn(0f, 1f)
                    hue = safeH
                    sat = safeS
                    value = safeV
                    val argb = AndroidColor.HSVToColor(floatArrayOf(safeH, safeS, safeV))
                    lastEmittedArgb = argb
                    if (isCanvasMode) {
                        onSelectCanvasBackground(argb, false, isFinal)
                    } else {
                        onSelectColor(argb, isFinal)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(wheelSize + 6.dp)
            )

            if (!isCanvasMode) {
                StudioHairlineDivider()

                StudioSectionHeader(title = s.recentColors)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recentColors.forEach { swatch ->
                        val selected = swatch == activeColorArgb
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(swatch))
                                .then(
                                    if (selected) Modifier.border(2.5.dp, cs.primary, CircleShape)
                                    else Modifier
                                )
                                .clickable { onSelectColor(swatch, false) }
                        )
                    }
                }

                StudioHairlineDivider()

                curatedPalettes.forEach { (title, swatches) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            swatches.forEach { swatch ->
                                val selected = swatch == activeColorArgb
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color(swatch))
                                        .then(
                                            if (selected) Modifier.border(2.dp, cs.primary, RoundedCornerShape(9.dp))
                                            else Modifier
                                        )
                                        .clickable { onSelectColor(swatch, true) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HueRingSvPicker(
    hue: Float,
    saturation: Float,
    value: Float,
    wheelSize: Dp = 236.dp,
    onColorChanged: (Float, Float, Float, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueColors = remember {
        listOf(
            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
            Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)
        )
    }
    val latestHue by rememberUpdatedState(hue)
    val latestSat by rememberUpdatedState(saturation)
    val latestVal by rememberUpdatedState(value)
    val latestOnColorChanged by rememberUpdatedState(onColorChanged)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .size(wheelSize)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()

                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val outerR = minOf(size.width, size.height) * 0.48f
                            val ringWidth = outerR * 0.19f
                            val innerR = outerR - ringWidth
                            val halfBox = innerR * 0.65f
                            val boxPad = 8.dp.toPx()

                            val inBox = down.position.x in (cx - halfBox - boxPad)..(cx + halfBox + boxPad) &&
                                down.position.y in (cy - halfBox - boxPad)..(cy + halfBox + boxPad)
                            val dist = hypot((down.position.x - cx).toDouble(), (down.position.y - cy).toDouble()).toFloat()
                            val target = if (!inBox && dist >= innerR - 6.dp.toPx()) {
                                DragTarget.HUE_RING
                            } else {
                                DragTarget.SV_BOX
                            }

                            var currentH = latestHue
                            var currentS = latestSat
                            var currentV = latestVal

                            fun emitFromPos(pos: Offset, isFinal: Boolean) {
                                if (target == DragTarget.HUE_RING) {
                                    val rawDeg = Math.toDegrees(
                                        atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble())
                                    ).toFloat()
                                    currentH = (((rawDeg % 360f) + 360f) % 360f).coerceIn(0f, 359.999f)
                                } else {
                                    currentS = ((pos.x - (cx - halfBox)) / (halfBox * 2f)).coerceIn(0f, 1f)
                                    currentV = (1f - (pos.y - (cy - halfBox)) / (halfBox * 2f)).coerceIn(0f, 1f)
                                }
                                latestOnColorChanged(currentH, currentS, currentV, isFinal)
                            }

                            emitFromPos(down.position, isFinal = false)

                            var lastPos = down.position
                            var wasCancelled = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val active = event.changes.firstOrNull { it.id == down.id }
                                if (active == null || !active.pressed) {
                                    if (active != null && !active.isConsumed) {
                                        active.consume()
                                    }
                                    break
                                }
                                if (active.isConsumed) {
                                    wasCancelled = true
                                    break
                                }
                                active.consume()
                                lastPos = active.position
                                emitFromPos(lastPos, isFinal = false)
                            }
                            if (!wasCancelled) {
                                emitFromPos(lastPos, isFinal = true)
                            }
                        }
                    }
                }
        ) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = minOf(size.width, size.height) * 0.48f
            val ringWidth = outerR * 0.19f
            val midRingR = outerR - ringWidth * 0.5f
            val innerR = outerR - ringWidth
            val halfBox = innerR * 0.65f

            drawCircle(
                brush = Brush.sweepGradient(hueColors, center = Offset(cx, cy)),
                radius = midRingR,
                center = Offset(cx, cy),
                style = Stroke(width = ringWidth)
            )

            val hueRad = hue * (PI / 180.0).toFloat()
            val hx = cx + cos(hueRad) * midRingR
            val hy = cy + sin(hueRad) * midRingR
            drawCircle(Color(0xFF111113), radius = ringWidth * 0.45f, center = Offset(hx, hy))
            drawCircle(Color.White, radius = ringWidth * 0.36f, center = Offset(hx, hy), style = Stroke(2.5.dp.toPx()))

            val pureHueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
            val boxTopLeft = Offset(cx - halfBox, cy - halfBox)
            val boxSize = Size(halfBox * 2f, halfBox * 2f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White, pureHueColor),
                    startX = boxTopLeft.x,
                    endX = boxTopLeft.x + boxSize.width
                ),
                topLeft = boxTopLeft,
                size = boxSize
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = boxTopLeft.y,
                    endY = boxTopLeft.y + boxSize.height
                ),
                topLeft = boxTopLeft,
                size = boxSize
            )

            val svX = boxTopLeft.x + saturation * boxSize.width
            val svY = boxTopLeft.y + (1f - value) * boxSize.height
            drawCircle(Color(0xFF111113), radius = 8.dp.toPx(), center = Offset(svX, svY), style = Stroke(3.dp.toPx()))
            drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(svX, svY), style = Stroke(2.dp.toPx()))
        }
    }
}
