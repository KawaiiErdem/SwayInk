package com.swayink.studio.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushCategory
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.ColorMath
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerBlendMode
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.i18n.LocalStrings
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Surface as SkiaSurface
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun DesktopBrushPanel(
    selectedBrush: BrushType,
    brushSize: Float,
    brushOpacity: Float,
    wiggleIntensity: Float,
    animSpeed: Float,
    stabilization: Float,
    activeColorArgb: Int,
    onSelectBrush: (BrushType) -> Unit,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onWiggleChange: (Float) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onStabilizationChange: (Float) -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val spec = BrushCatalog.spec(selectedBrush)
    var tab by remember { mutableStateOf(0) }

    val previewCache = remember { HashMap<BrushType, ImageBitmap>() }
    val previewStrokeRenderer = remember { DesktopBrushStrokeRenderer() }

    fun previewFor(type: BrushType, swatchArgb: Int): ImageBitmap {
        if (type == selectedBrush) {
            return renderBrushPreviewBitmap(previewStrokeRenderer, type, swatchArgb)
        }
        return previewCache.getOrPut(type) {
            renderBrushPreviewBitmap(previewStrokeRenderer, type, 0xFFECEAE6.toInt())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = s.brushLibraryTitle,
                    color = cs.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                StudioBadge(text = s.brushCountBadge(BrushCatalog.all.size))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = s.close, tint = cs.onSurfaceVariant)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioSurfaceButton(
                onClick = { tab = 0 },
                selected = tab == 0,
                label = s.brushListTab,
                modifier = Modifier.weight(1f)
            )
            StudioSurfaceButton(
                onClick = { tab = 1 },
                selected = tab == 1,
                label = s.brushTuningTab,
                modifier = Modifier.weight(1f)
            )
        }

        if (tab == 0) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (category in BrushCategory.entries) {
                    StudioSectionHeader(title = s.brushCategory(category))
                    val brushes = BrushCatalog.byCategory(category)
                    for (brush in brushes) {
                        val selected = brush.type == selectedBrush
                        val preview = remember(brush.type, if (selected) activeColorArgb else 0) {
                            previewFor(brush.type, if (brush.isEraser) 0xFFECEAE6.toInt() else activeColorArgb)
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectBrush(brush.type) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = s.brushName(brush.type),
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (brush.isAnimated) {
                                        StudioBadge(text = s.badgeLive, color = cs.tertiary)
                                    } else if (brush.isEraser) {
                                        StudioBadge(text = s.badgeEraser, color = cs.secondary)
                                    }
                                }
                                Image(
                                    bitmap = preview,
                                    contentDescription = s.brushName(brush.type),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(cs.surfaceContainerLowest)
                                )
                                Text(
                                    text = s.brushDesc(brush.type),
                                    color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = s.brushName(selectedBrush),
                            color = cs.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.brushDesc(selectedBrush),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }

                StudioSliderRow(
                    label = s.sizeLabel,
                    valueText = "${brushSize.roundToInt()} px",
                    value = brushSize,
                    valueRange = spec.minSize..spec.maxSize,
                    onValueChange = onSizeChange
                )
                StudioSliderRow(
                    label = s.opacityLabel,
                    valueText = "${(brushOpacity * 100f).roundToInt()}%",
                    value = brushOpacity,
                    valueRange = 0.05f..1f,
                    onValueChange = onOpacityChange
                )
                StudioSliderRow(
                    label = s.stabilizerLabel,
                    valueText = "${(stabilization * 100f).roundToInt()}%",
                    value = stabilization,
                    valueRange = 0f..0.9f,
                    onValueChange = onStabilizationChange
                )
                if (spec.isAnimated || spec.baseBoilPx > 0f) {
                    StudioSliderRow(
                        label = s.wiggleAmountLabel,
                        valueText = String.format("%.2fx", wiggleIntensity),
                        value = wiggleIntensity,
                        valueRange = 0f..2.5f,
                        onValueChange = onWiggleChange
                    )
                    StudioSliderRow(
                        label = s.brushSpeedLabel,
                        valueText = String.format("%.2fx", animSpeed),
                        value = animSpeed,
                        valueRange = 0.25f..2.5f,
                        onValueChange = onSpeedChange
                    )
                }
            }
        }
    }
}

private fun renderBrushPreviewBitmap(
    renderer: DesktopBrushStrokeRenderer,
    type: BrushType,
    colorArgb: Int
): ImageBitmap {
    val w = 260
    val h = 42
    val surface = SkiaSurface.makeRasterN32Premul(w, h)
    return try {
        val spec = BrushCatalog.spec(type)
        val previewSize = (spec.defaultSize * 0.55f).coerceIn(4f, 14f)
        val pts = listOf(
            StrokePoint(18f, 26f, 0.35f),
            StrokePoint(70f, 12f, 0.78f),
            StrokePoint(130f, 28f, 0.92f),
            StrokePoint(190f, 14f, 0.72f),
            StrokePoint(242f, 22f, 0.3f)
        )
        val stroke = Stroke(
            seed = 42 + type.ordinal * 31,
            brushType = type,
            colorArgb = if (spec.isEraser) 0xFF9EA2AA.toInt() else colorArgb,
            baseSize = previewSize,
            opacity = spec.defaultOpacity,
            isEraser = false,
            points = pts
        )
        renderer.drawStroke(
            canvas = surface.canvas,
            stroke = stroke,
            layerMotion = LayerMotion(),
            timeSec = 0.25f,
            loopDurationSec = 2f
        )
        val img = surface.makeImageSnapshot()
        try {
            Bitmap.makeFromImage(img).asComposeImageBitmap()
        } finally {
            img.close()
        }
    } finally {
        surface.close()
    }
}

@Composable
fun DesktopColorPanel(
    activeColorArgb: Int,
    recentColors: List<Int>,
    backgroundColorArgb: Int,
    transparentBackground: Boolean,
    onSelectColor: (Int) -> Unit,
    onSetBackground: (Int, Boolean) -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var tab by remember { mutableStateOf(0) }

    val hsvInit = remember(activeColorArgb) { ColorMath.argbToHsv(activeColorArgb) }
    var hue by remember(activeColorArgb) { mutableStateOf(hsvInit[0]) }
    var sat by remember(activeColorArgb) { mutableStateOf(hsvInit[1]) }
    var value by remember(activeColorArgb) { mutableStateOf(hsvInit[2]) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (tab == 0) s.brushColorTitle else s.canvasBgTitle,
                color = cs.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = s.close, tint = cs.onSurfaceVariant)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioSurfaceButton(
                onClick = { tab = 0 },
                selected = tab == 0,
                label = s.tabBrushColor,
                modifier = Modifier.weight(1f)
            )
            StudioSurfaceButton(
                onClick = { tab = 1 },
                selected = tab == 1,
                label = s.tabCanvasColor,
                modifier = Modifier.weight(1f)
            )
        }

        if (tab == 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceContainerHigh)
                    .padding(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(activeColorArgb))
                )
                Column {
                    Text(
                        text = s.activePigment,
                        color = cs.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    Text(
                        text = String.format("#%06X", activeColorArgb and 0x00FFFFFF),
                        style = TabularLabelStyle.copy(color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            DesktopColorWheel(
                hue = hue,
                sat = sat,
                value = value,
                onHueChange = { newHue ->
                    hue = newHue
                    onSelectColor(ColorMath.hsvToArgb(newHue, sat, value))
                },
                onSvChange = { newSat, newVal ->
                    sat = newSat
                    value = newVal
                    onSelectColor(ColorMath.hsvToArgb(hue, newSat, newVal))
                }
            )

            StudioSectionHeader(title = s.recentColors)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (c in recentColors) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .clickable { onSelectColor(c) }
                    )
                }
            }

            val warmPalette = listOf(0xFF1A1A1D, 0xFFE85A34, 0xFFF29F3D, 0xFFF2C14E, 0xFF9C4E3C, 0xFFFFFFFF).map { it.toInt() }
            val pastelPalette = listOf(0xFFFFB0C8, 0xFFA2C9FF, 0xFF9CD69E, 0xFFCFBDFE, 0xFFFFD8B0, 0xFF78D9C8).map { it.toInt() }
            val neonPalette = listOf(0xFFFF3366, 0xFF00E5FF, 0xFF66FF66, 0xFFFFFF33, 0xFFBF5AF2, 0xFFFF6D00).map { it.toInt() }

            SwatchSection(s.paletteWarm, warmPalette, onSelectColor)
            SwatchSection(s.palettePastel, pastelPalette, onSelectColor)
            SwatchSection(s.paletteNeon, neonPalette, onSelectColor)
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSetBackground(backgroundColorArgb, !transparentBackground) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.transparentTag, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Switch(
                        checked = transparentBackground,
                        onCheckedChange = { onSetBackground(backgroundColorArgb, it) }
                    )
                }
            }

            val bgSwatches = listOf(
                0xFFF7F4EE.toInt() to s.colorCream,
                0xFFFFFFFF.toInt() to s.colorWhite,
                0xFF1A1A1F.toInt() to s.colorCharcoal,
                0xFF0E0E11.toInt() to s.colorBlack,
                0xFFEAF2F8.toInt() to "Sky",
                0xFF211C28.toInt() to "Night"
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((argb, name) in bgSwatches) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSetBackground(argb, false) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (!transparentBackground && backgroundColorArgb == argb) cs.primaryContainer else cs.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                            )
                            Text(
                                text = name,
                                color = cs.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwatchSection(
    title: String,
    colors: List<Int>,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioSectionHeader(title = title)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in colors) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .clickable { onSelect(c) }
                )
            }
        }
    }
}

@Composable
private fun DesktopColorWheel(
    hue: Float,
    sat: Float,
    value: Float,
    onHueChange: (Float) -> Unit,
    onSvChange: (Float, Float) -> Unit
) {
    val wheelColors = remember {
        listOf(
            Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(196.dp)
                .pointerInput(Unit) {
                    fun pickHue(offset: Offset) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val angle = ((atan2(offset.y - cy, offset.x - cx) * 180f / PI.toFloat()) + 360f) % 360f
                        onHueChange(angle)
                    }
                    detectTapGestures { pickHue(it) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val angle = ((atan2(change.position.y - cy, change.position.x - cx) * 180f / PI.toFloat()) + 360f) % 360f
                        onHueChange(angle)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val outerR = size.minDimension * 0.5f
                val strokeW = outerR * 0.22f
                val ringR = outerR - strokeW * 0.5f
                drawCircle(
                    brush = Brush.sweepGradient(wheelColors),
                    radius = ringR,
                    style = ComposeStroke(width = strokeW)
                )
                val rad = (hue * PI / 180.0).toFloat()
                val hx = center.x + cos(rad) * ringR
                val hy = center.y + sin(rad) * ringR
                drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(hx, hy))
                drawCircle(Color.Black.copy(alpha = 0.65f), radius = 7.dp.toPx(), center = Offset(hx, hy), style = ComposeStroke(width = 1.8.dp.toPx()))
            }

            Box(
                modifier = Modifier
                    .size(106.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val s = (pos.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val v = (1f - pos.y / size.height.toFloat()).coerceIn(0f, 1f)
                            onSvChange(s, v)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val s = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val v = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                            onSvChange(s, v)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pureHueColor = Color(ColorMath.hsvToArgb(hue, 1f, 1f))
                    drawRoundRect(
                        brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)),
                        cornerRadius = CornerRadius(10.dp.toPx())
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                        cornerRadius = CornerRadius(10.dp.toPx())
                    )
                    val px = sat * size.width
                    val py = (1f - value) * size.height
                    drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(px, py), style = ComposeStroke(width = 2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
fun DesktopLayersPanel(
    layers: List<DrawingLayer>,
    activeLayerId: String,
    onSelectLayer: (String) -> Unit,
    onAddLayer: () -> Unit,
    onPickPhoto: () -> Unit,
    onDuplicateLayer: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onSetOpacity: (String, Float) -> Unit,
    onSetBlendMode: (String, LayerBlendMode) -> Unit,
    onRenameLayer: (String, String) -> Unit,
    onMoveLayer: (String, Int) -> Unit,
    onUpdateLayerImage: (String, (com.swayink.studio.core.engine.LayerImage) -> com.swayink.studio.core.engine.LayerImage) -> Unit,
    onRemoveLayerImage: (String) -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val active = layers.firstOrNull { it.id == activeLayerId } ?: layers.lastOrNull()
    var renameTarget by remember { mutableStateOf<DrawingLayer?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = s.layersTitle(layers.size),
                color = cs.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = s.close, tint = cs.onSurfaceVariant)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioSurfaceButton(
                onClick = onAddLayer,
                icon = Icons.Outlined.Add,
                label = s.addLayerBtn,
                modifier = Modifier.weight(1f)
            )
            StudioSurfaceButton(
                onClick = onPickPhoto,
                icon = Icons.Outlined.AddPhotoAlternate,
                label = s.photoBtn,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (layer in layers.asReversed()) {
                val isSelected = layer.id == active?.id
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectLayer(layer.id) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) cs.primaryContainer else cs.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(onClick = { onToggleVisibility(layer.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                if (layer.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                tint = if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { renameTarget = layer }
                        ) {
                            Text(
                                text = layer.name,
                                color = if (isSelected) cs.onPrimaryContainer else cs.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = s.strokesCountFmt(layer.strokes.size, if (layer.image != null) 1 else 0),
                                color = if (isSelected) cs.onPrimaryContainer.copy(alpha = 0.78f) else cs.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                        }
                        IconButton(onClick = { onToggleLock(layer.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                if (layer.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = null,
                                tint = if (layer.locked) cs.error else cs.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(onClick = { onMoveLayer(layer.id, 1) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = { onMoveLayer(layer.id, -1) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = { onDuplicateLayer(layer.id) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        if (layers.size > 1) {
                            IconButton(onClick = { onDeleteLayer(layer.id) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Outlined.Delete, contentDescription = null, tint = cs.error, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }

            if (active != null) {
                Spacer(modifier = Modifier.height(6.dp))
                StudioSliderRow(
                    label = s.layerOpacityLabel,
                    valueText = "${(active.opacity * 100f).roundToInt()}%",
                    value = active.opacity,
                    valueRange = 0f..1f,
                    onValueChange = { onSetOpacity(active.id, it) }
                )

                StudioSectionHeader(title = s.blendModeLabel)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (mode in LayerBlendMode.entries) {
                        StudioSurfaceButton(
                            onClick = { onSetBlendMode(active.id, mode) },
                            selected = active.blendMode == mode,
                            label = s.blendMode(mode),
                            height = 32.dp
                        )
                    }
                }

                val img = active.image
                if (img != null) {
                    StudioSectionHeader(title = s.photoSettingsHeader)
                    StudioSliderRow(
                        label = s.photoOpacityLabel,
                        valueText = "${(img.opacity * 100f).roundToInt()}%",
                        value = img.opacity,
                        valueRange = 0.05f..1f,
                        onValueChange = { op -> onUpdateLayerImage(active.id) { it.copy(opacity = op) } }
                    )
                    StudioSliderRow(
                        label = s.photoScaleLabel,
                        valueText = String.format("%.2fx", img.scale),
                        value = img.scale,
                        valueRange = 0.2f..3f,
                        onValueChange = { sc -> onUpdateLayerImage(active.id) { it.copy(scale = sc) } }
                    )
                    StudioSliderRow(
                        label = s.photoRotateLabel,
                        valueText = "${img.rotationDeg.roundToInt()}°",
                        value = img.rotationDeg,
                        valueRange = -180f..180f,
                        onValueChange = { deg -> onUpdateLayerImage(active.id) { it.copy(rotationDeg = deg) } }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioSurfaceButton(
                            onClick = { onUpdateLayerImage(active.id) { it.copy(scale = 1f, rotationDeg = 0f) } },
                            label = s.photoFitBtn,
                            modifier = Modifier.weight(1f)
                        )
                        StudioSurfaceButton(
                            onClick = { onRemoveLayerImage(active.id) },
                            label = s.photoRemoveBtn,
                            accent = cs.error,
                            selected = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = cs.surfaceContainerHigh,
            title = { Text(s.layerNameTitle, color = cs.onSurface) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameLayer(target.id, text)
                    renameTarget = null
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
fun DesktopMotionPanel(
    activeLayer: DrawingLayer?,
    loopDurationSec: Float,
    isPlaying: Boolean,
    isEditingPivot: Boolean,
    onTogglePlayback: () -> Unit,
    onToggleEditingPivot: () -> Unit,
    onUpdateMotion: ((LayerMotion) -> LayerMotion) -> Unit,
    onAddEffect: (MotionEffectType) -> Unit,
    onRemoveEffect: (String) -> Unit,
    onUpdateEffect: (String, (LayerTransformEffect) -> LayerTransformEffect) -> Unit,
    onSetLoopDuration: (Float) -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = s.layerMotionTitle,
                    color = cs.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = activeLayer?.let { s.selectedLayerFmt(it.name) } ?: s.noLayerSelected,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioSurfaceButton(
                    onClick = onTogglePlayback,
                    selected = isPlaying,
                    icon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    label = if (isPlaying) s.stopBtn else s.previewBtn,
                    height = 32.dp
                )
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = s.close, tint = cs.onSurfaceVariant)
                }
            }
        }

        if (activeLayer != null) {
            val motion = activeLayer.motion
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StudioSliderRow(
                    label = s.loopDurationLabel,
                    valueText = String.format("%.1fs", loopDurationSec),
                    value = loopDurationSec,
                    valueRange = 0.5f..6.0f,
                    onValueChange = onSetLoopDuration
                )

                StudioSectionHeader(title = s.pivotSectionTitle)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (pm in PivotMode.entries) {
                        StudioSurfaceButton(
                            onClick = { onUpdateMotion { it.copy(pivotMode = pm) } },
                            selected = motion.pivotMode == pm,
                            label = s.pivotMode(pm),
                            height = 32.dp
                        )
                    }
                }
                StudioSurfaceButton(
                    onClick = onToggleEditingPivot,
                    selected = isEditingPivot,
                    accent = cs.tertiary,
                    icon = Icons.Outlined.MyLocation,
                    label = if (isEditingPivot) s.pivotEditActive else s.pivotEditStart,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.boilTitle, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(s.boilSubtitle, color = cs.onSurfaceVariant, fontSize = 11.sp)
                            }
                            Switch(
                                checked = motion.boilEnabled,
                                onCheckedChange = { enabled -> onUpdateMotion { it.copy(boilEnabled = enabled) } }
                            )
                        }
                        if (motion.boilEnabled) {
                            StudioSliderRow(
                                label = s.boilIntensityLabel,
                                valueText = String.format("%.1f px", motion.boilAmplitude),
                                value = motion.boilAmplitude,
                                valueRange = 0.4f..8.0f,
                                onValueChange = { amp -> onUpdateMotion { it.copy(boilAmplitude = amp) } }
                            )
                            StudioSliderRow(
                                label = s.boilSpeedLabel,
                                valueText = "${motion.boilFps} FPS",
                                value = motion.boilFps.toFloat(),
                                valueRange = 3f..24f,
                                onValueChange = { fps -> onUpdateMotion { it.copy(boilFps = fps.roundToInt()) } }
                            )
                            StudioSliderRow(
                                label = s.boilFramesLabel,
                                valueText = s.boilFramesUnit(motion.boilLoopFrames),
                                value = motion.boilLoopFrames.toFloat(),
                                valueRange = 2f..8f,
                                onValueChange = { f -> onUpdateMotion { it.copy(boilLoopFrames = f.roundToInt()) } }
                            )
                        }
                    }
                }

                StudioSectionHeader(
                    title = s.motionEffectsTitle,
                    trailing = { StudioBadge(text = s.activeEffectsBadge(motion.effects.size)) }
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (t in MotionEffectType.entries) {
                        StudioSurfaceButton(
                            onClick = { onAddEffect(t) },
                            icon = Icons.Outlined.Add,
                            label = s.motionEffect(t),
                            height = 32.dp
                        )
                    }
                }

                for (eff in motion.effects) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainerHigh
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = s.motionEffect(eff.type),
                                    color = cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            onUpdateEffect(eff.id) { it.copy(reverseDirection = !it.reverseDirection) }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.SwapVert,
                                            contentDescription = null,
                                            tint = if (eff.reverseDirection) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Switch(
                                        checked = eff.enabled,
                                        onCheckedChange = { en -> onUpdateEffect(eff.id) { it.copy(enabled = en) } }
                                    )
                                    IconButton(onClick = { onRemoveEffect(eff.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.Delete, contentDescription = null, tint = cs.error, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            if (eff.type != MotionEffectType.SPIN) {
                                val label = when (eff.type) {
                                    MotionEffectType.SWING -> s.swingAngleLabel
                                    MotionEffectType.BOUNCE -> s.bounceHeightLabel
                                    MotionEffectType.ZOOM_PULSE -> s.zoomScaleLabel
                                    MotionEffectType.ORBIT -> s.orbitRadiusLabel
                                    else -> s.intensityLabel
                                }
                                val valTxt = if (eff.type == MotionEffectType.ZOOM_PULSE) {
                                    String.format("%.2fx", eff.intensity)
                                } else {
                                    "${eff.intensity.roundToInt()} ${eff.type.unitSuffix}"
                                }
                                StudioSliderRow(
                                    label = label,
                                    valueText = valTxt,
                                    value = eff.intensity,
                                    valueRange = eff.type.minIntensity..eff.type.maxIntensity,
                                    onValueChange = { v -> onUpdateEffect(eff.id) { it.copy(intensity = v) } }
                                )
                            }

                            StudioSliderRow(
                                label = s.loopCyclesLabel,
                                valueText = "${eff.cyclesPerLoop}x",
                                value = eff.cyclesPerLoop.toFloat(),
                                valueRange = 1f..6f,
                                onValueChange = { c -> onUpdateEffect(eff.id) { it.copy(cyclesPerLoop = c.roundToInt().coerceAtLeast(1)) } }
                            )

                            StudioSliderRow(
                                label = s.phaseOffsetLabel,
                                valueText = "${eff.phaseDeg.roundToInt()}°",
                                value = eff.phaseDeg,
                                valueRange = 0f..360f,
                                onValueChange = { p -> onUpdateEffect(eff.id) { it.copy(phaseDeg = p) } }
                            )

                            if (eff.type == MotionEffectType.BOUNCE) {
                                StudioSliderRow(
                                    label = s.squashStretchLabel,
                                    valueText = "${(eff.squashStretch * 100f).roundToInt()}%",
                                    value = eff.squashStretch,
                                    valueRange = 0f..1f,
                                    onValueChange = { ss -> onUpdateEffect(eff.id) { it.copy(squashStretch = ss) } }
                                )
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (ease in MotionEasing.entries) {
                                    StudioSurfaceButton(
                                        onClick = { onUpdateEffect(eff.id) { it.copy(easing = ease) } },
                                        selected = eff.easing == ease,
                                        label = s.motionEasing(ease),
                                        height = 28.dp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopFrameStripBar(
    frames: List<AnimationFrame>,
    activeFrameIndex: Int,
    onionSkinEnabled: Boolean,
    isPlaying: Boolean,
    onSelectFrame: (Int) -> Unit,
    onAddFrame: () -> Unit,
    onDuplicateFrame: (Int) -> Unit,
    onDeleteFrame: (Int) -> Unit,
    onToggleOnionSkin: () -> Unit,
    onTogglePlayback: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        color = cs.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudioSurfaceButton(
                onClick = onTogglePlayback,
                selected = isPlaying,
                icon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                label = s.playBtn,
                height = 38.dp
            )
            StudioSurfaceButton(
                onClick = onToggleOnionSkin,
                selected = onionSkinEnabled,
                accent = cs.tertiary,
                icon = Icons.Outlined.Layers,
                label = s.onionSkinBtn,
                height = 38.dp
            )

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                itemsIndexed(frames) { idx, frame ->
                    val selected = idx == activeFrameIndex
                    val strokeCount = frame.layers.sumOf { it.strokes.size }
                    Surface(
                        modifier = Modifier
                            .height(68.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectFrame(idx) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column {
                                Text(
                                    text = s.frameLabel(idx + 1),
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = s.frameShortStrokes(strokeCount),
                                    color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.78f) else cs.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                            if (selected) {
                                IconButton(
                                    onClick = { onDuplicateFrame(idx) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                                if (frames.size > 1) {
                                    IconButton(
                                        onClick = { onDeleteFrame(idx) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = null, tint = cs.error, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            StudioSurfaceButton(
                onClick = onAddFrame,
                icon = Icons.Outlined.Add,
                label = s.addFrameBtn,
                height = 38.dp
            )
        }
    }
}
