package com.swayink.studio.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushCategory
import com.swayink.studio.core.engine.BrushSpec
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.renderer.BrushStrokeRenderer
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.StudioBadge
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSectionHeader
import com.swayink.studio.ui.theme.StudioSliderRow
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val previewBrushRenderer = BrushStrokeRenderer()
private val staticPreviewMotion = LayerMotion(boilEnabled = false)

@Composable
fun BrushPanel(
    activeBrushType: BrushType,
    activeColorArgb: Int,
    brushSize: Float,
    brushOpacity: Float,
    wiggleIntensity: Float,
    animSpeed: Float,
    stabilization: Float,
    onSelectBrush: (BrushType) -> Unit,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onWiggleChange: (Float) -> Unit,
    onAnimSpeedChange: (Float) -> Unit,
    onStabilizationChange: (Float) -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    val activeSpec = remember(activeBrushType) { BrushCatalog.spec(activeBrushType) }
    var selectedCategory by remember(activeBrushType) { mutableStateOf(activeSpec.category) }
    var showTuningTab by remember { mutableStateOf(false) }
    val brushesInCategory = remember(selectedCategory) { BrushCatalog.byCategory(selectedCategory) }

    val previewTimeState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(selectedCategory, showTuningTab) {
        if (selectedCategory == BrushCategory.ANIMASYONLU && (!layout.isPhone || !showTuningTab)) {
            while (true) {
                delay(33L)
                previewTimeState.floatValue = (previewTimeState.floatValue + 0.033f) % 2.0f
            }
        }
    }

    Surface(
        modifier = if (layout.isTablet) {
            modifier
                .width(326.dp)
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
                title = s.brushLibraryTitle,
                trailing = {
                    if (layout.isPhone) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cs.surfaceContainer)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                listOf(false to s.brushListTab, true to s.brushTuningTab).forEach { (isTune, label) ->
                                    val selected = showTuningTab == isTune
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (selected) cs.primaryContainer else cs.surfaceContainer)
                                            .clickable { showTuningTab = isTune }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                            fontSize = 10.5.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1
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
                    } else {
                        StudioBadge(text = s.brushCountBadge(BrushCatalog.all.size))
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (layout.isPhone && showTuningTab) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StudioSectionHeader(title = s.brushName(activeSpec.type))
                    BrushSlidersBlock(
                        activeSpec = activeSpec,
                        brushSize = brushSize,
                        brushOpacity = brushOpacity,
                        wiggleIntensity = wiggleIntensity,
                        animSpeed = animSpeed,
                        stabilization = stabilization,
                        onSizeChange = onSizeChange,
                        onOpacityChange = onOpacityChange,
                        onWiggleChange = onWiggleChange,
                        onAnimSpeedChange = onAnimSpeedChange,
                        onStabilizationChange = onStabilizationChange
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.surfaceContainer)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BrushCategory.entries.forEach { category ->
                        val selected = category == selectedCategory
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) cs.primaryContainer else cs.surfaceContainer)
                                .clickable { selectedCategory = category }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = s.brushCategory(category),
                                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(brushesInCategory, key = { it.type.name }) { spec ->
                        BrushListItem(
                            spec = spec,
                            selected = spec.type == activeBrushType,
                            previewColor = activeColorArgb,
                            previewTimeState = previewTimeState,
                            previewHeight = if (layout.isPhone) 38.dp else 48.dp,
                            onClick = { onSelectBrush(spec.type) }
                        )
                    }
                }

                if (!layout.isPhone) {
                    Spacer(modifier = Modifier.height(8.dp))
                    StudioHairlineDivider()
                    Spacer(modifier = Modifier.height(6.dp))

                    StudioSectionHeader(title = s.brushName(activeSpec.type))
                    Spacer(modifier = Modifier.height(4.dp))

                    BrushSlidersBlock(
                        activeSpec = activeSpec,
                        brushSize = brushSize,
                        brushOpacity = brushOpacity,
                        wiggleIntensity = wiggleIntensity,
                        animSpeed = animSpeed,
                        stabilization = stabilization,
                        onSizeChange = onSizeChange,
                        onOpacityChange = onOpacityChange,
                        onWiggleChange = onWiggleChange,
                        onAnimSpeedChange = onAnimSpeedChange,
                        onStabilizationChange = onStabilizationChange
                    )
                }
            }
        }
    }
}

@Composable
private fun BrushSlidersBlock(
    activeSpec: BrushSpec,
    brushSize: Float,
    brushOpacity: Float,
    wiggleIntensity: Float,
    animSpeed: Float,
    stabilization: Float,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onWiggleChange: (Float) -> Unit,
    onAnimSpeedChange: (Float) -> Unit,
    onStabilizationChange: (Float) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    StudioSliderRow(
        label = s.sizeLabel,
        valueText = "${brushSize.roundToInt()} px",
        value = brushSize,
        valueRange = activeSpec.minSize..activeSpec.maxSize,
        onValueChange = onSizeChange
    )
    StudioSliderRow(
        label = s.opacityLabel,
        valueText = "%${(brushOpacity * 100).roundToInt()}",
        value = brushOpacity,
        valueRange = 0.05f..1f,
        onValueChange = onOpacityChange
    )
    if (!activeSpec.isEraser && (activeSpec.isAnimated || activeSpec.baseBoilPx > 0f)) {
        StudioSliderRow(
            label = s.wiggleAmountLabel,
            valueText = "%${(wiggleIntensity * 100).roundToInt()}",
            value = wiggleIntensity,
            valueRange = 0f..2.5f,
            onValueChange = onWiggleChange,
            accent = cs.tertiary
        )
        StudioSliderRow(
            label = s.brushSpeedLabel,
            valueText = "${String.format("%.1f", animSpeed)}x",
            value = animSpeed,
            valueRange = 0.25f..3f,
            onValueChange = onAnimSpeedChange,
            accent = cs.tertiary
        )
    }
    StudioSliderRow(
        label = s.stabilizerLabel,
        valueText = "%${(stabilization * 100).roundToInt()}",
        value = stabilization,
        valueRange = 0f..0.88f,
        onValueChange = onStabilizationChange
    )
}

@Composable
private fun BrushListItem(
    spec: BrushSpec,
    selected: Boolean,
    previewColor: Int,
    previewTimeState: FloatState,
    previewHeight: Dp = 48.dp,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val surfaceBg = cs.surfaceContainerLowest
    val fallbackPreviewColor = cs.onSurface.toArgb()
    val eraserPreviewColor = cs.onSurfaceVariant.toArgb()

    val previewStroke = remember(spec.type, previewColor, fallbackPreviewColor) {
        buildSamplePreviewStroke(
            spec = spec,
            activeColor = previewColor,
            surfaceBgArgb = surfaceBg.toArgb(),
            fallbackColor = fallbackPreviewColor,
            eraserColor = eraserPreviewColor
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.brushName(spec.type),
                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (spec.isAnimated) {
                    StudioBadge(text = s.badgeLive)
                } else if (spec.isEraser) {
                    StudioBadge(text = s.badgeEraser, color = cs.onSurfaceVariant)
                }
            }
            Text(
                text = s.brushDesc(spec.type),
                color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(7.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .background(surfaceBg)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val t = if (spec.isAnimated) previewTimeState.floatValue else 0f
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        nc.save()
                        nc.clipRect(0f, 0f, size.width, size.height)
                        nc.scale(size.width / 280f, size.height / 54f)
                        previewBrushRenderer.drawStroke(
                            canvas = nc,
                            stroke = previewStroke,
                            layerMotion = staticPreviewMotion,
                            timeSec = t,
                            loopDurationSec = 2.0f
                        )
                        nc.restore()
                    }
                }
            }
        }
    }
}

private val previewCurvePoints = listOf(
    StrokePoint(20f, 34f, 0.35f, 0.08f, 0f),
    StrokePoint(48f, 18f, 0.65f, 0.22f, 0.15f),
    StrokePoint(82f, 20f, 0.88f, 0.35f, 0.35f),
    StrokePoint(116f, 36f, 0.96f, 0.42f, 0.45f),
    StrokePoint(150f, 35f, 0.88f, 0.35f, 0.35f),
    StrokePoint(186f, 17f, 0.72f, 0.25f, 0.20f),
    StrokePoint(224f, 22f, 0.55f, 0.15f, 0.10f),
    StrokePoint(258f, 32f, 0.32f, 0.05f, 0f)
)

private fun buildSamplePreviewStroke(
    spec: BrushSpec,
    activeColor: Int,
    surfaceBgArgb: Int,
    fallbackColor: Int,
    eraserColor: Int
): Stroke {
    val drawColor = if (spec.isEraser) {
        eraserColor
    } else if (!hasReadableContrast(activeColor, surfaceBgArgb)) {
        fallbackColor
    } else {
        activeColor
    }
    return Stroke(
        seed = spec.type.ordinal * 919 + 17,
        brushType = if (spec.isEraser) BrushType.INK_GPEN else spec.type,
        colorArgb = drawColor,
        baseSize = spec.defaultSize.coerceIn(8f, 16f),
        opacity = spec.defaultOpacity,
        isEraser = false,
        wiggleIntensity = 1.0f,
        animSpeed = 1.0f,
        points = previewCurvePoints
    )
}

private fun hasReadableContrast(fg: Int, bg: Int): Boolean {
    val l1 = relativeLuminance(fg)
    val l2 = relativeLuminance(bg)
    return kotlin.math.abs(l1 - l2) > 0.16
}

private fun relativeLuminance(argb: Int): Double {
    val r = ((argb ushr 16) and 0xFF) / 255.0
    val g = ((argb ushr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    return 0.299 * r + 0.587 * g + 0.114 * b
}
