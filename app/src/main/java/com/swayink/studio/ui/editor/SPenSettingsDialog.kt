package com.swayink.studio.ui.editor

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.core.engine.InputDrawMode
import com.swayink.studio.core.engine.RadialMenuSlotAction
import com.swayink.studio.core.engine.RadialMenuTriggerMode
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.StylusButtonAction
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSectionHeader
import com.swayink.studio.ui.theme.StudioSliderRow
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.ui.theme.TabularLabelStyle
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SPenSettingsDialog(
    settings: SPenSettings,
    onUpdate: (SPenSettings) -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onOpenStylusGuide: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    var showLocalGuide by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .heightIn(max = (layout.heightDp * 0.92f).coerceAtMost(760f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(modifier = Modifier.padding(if (layout.isPhone) 16.dp else 22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.spenSettingsTitle,
                            color = cs.onSurface,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.spenSettingsSubtitle,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StudioSurfaceButton(
                            onClick = {
                                onUpdate(
                                    SPenSettings(
                                        themePreset = settings.themePreset,
                                        darkTheme = settings.darkTheme,
                                        language = settings.language,
                                        updateRepoSlug = settings.updateRepoSlug,
                                        lastSelectedBrush = settings.lastSelectedBrush,
                                        lastDrawBrush = settings.lastDrawBrush,
                                        brushPresets = settings.brushPresets,
                                        savedRecentColors = settings.savedRecentColors,
                                        savedActiveColorArgb = settings.savedActiveColorArgb,
                                        hasSeenBrandStylusGuide = settings.hasSeenBrandStylusGuide,
                                        collabDisplayName = settings.collabDisplayName
                                    )
                                )
                            },
                            icon = Icons.Outlined.RestartAlt,
                            label = if (layout.isCompactWidth) null else s.defaultReset,
                            height = 36.dp
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Brand Stylus & System Guide shortcut
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (onOpenStylusGuide != null) onOpenStylusGuide() else showLocalGuide = true
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = cs.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.stylusGuideTitle, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(s.stylusGuideSubtitle, color = cs.onSurfaceVariant, fontSize = 11.sp)
                            }
                            StudioSurfaceButton(
                                onClick = {
                                    if (onOpenStylusGuide != null) onOpenStylusGuide() else showLocalGuide = true
                                },
                                selected = true,
                                icon = Icons.Outlined.Devices,
                                label = s.stylusGuideOpenBtn,
                                height = 34.dp
                            )
                        }
                    }

                    // Language shortcut
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenLanguagePicker),
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.appLanguageRowTitle, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(s.appLanguageRowSub, color = cs.onSurfaceVariant, fontSize = 11.sp)
                            }
                            StudioSurfaceButton(
                                onClick = onOpenLanguagePicker,
                                selected = true,
                                icon = Icons.Outlined.Language,
                                label = settings.language.nativeName,
                                height = 34.dp
                            )
                        }
                    }

                    StudioHairlineDivider()

                    // Drawing Input Mode (Smart Auto / Touch+Pen / Pen Only)
                    StudioSectionHeader(title = s.inputModeSection)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InputDrawMode.entries.forEach { mode ->
                            val selected = settings.inputDrawMode == mode
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        onUpdate(
                                            settings.copy(
                                                inputDrawMode = mode,
                                                stylusOnlyDrawing = mode == InputDrawMode.STYLUS_ONLY
                                            )
                                        )
                                    },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        s.inputMode(mode),
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        s.inputModeDesc(mode),
                                        color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.82f) else cs.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }

                    StudioHairlineDivider()

                    StudioSectionHeader(title = s.buttonBindingsSection)
                    ButtonActionPickerRow(
                        title = s.hoverButtonTitle,
                        subtitle = s.hoverButtonSub,
                        selected = settings.hoverButtonAction,
                        onSelect = { onUpdate(settings.copy(hoverButtonAction = it)) }
                    )
                    ButtonActionPickerRow(
                        title = s.touchHoldTitle,
                        subtitle = s.touchHoldSub,
                        selected = settings.touchHoldButtonAction,
                        onSelect = { onUpdate(settings.copy(touchHoldButtonAction = it)) }
                    )
                    ButtonActionPickerRow(
                        title = s.hoverDoubleTitle,
                        subtitle = s.hoverDoubleSub,
                        selected = settings.hoverDoubleClickAction,
                        onSelect = { onUpdate(settings.copy(hoverDoubleClickAction = it)) }
                    )
                    SPenToggleRow(
                        title = s.smartButtonTapTitle,
                        subtitle = s.smartButtonTapSub,
                        checked = settings.smartButtonTapRadialMenu,
                        onCheckedChange = { onUpdate(settings.copy(smartButtonTapRadialMenu = it)) }
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = s.oemHoverConflictTip,
                            color = cs.onSecondaryContainer,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        )
                    }

                    StudioHairlineDivider()

                    StudioSectionHeader(title = s.radialMenuSection)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RadialMenuTriggerMode.entries.forEach { mode ->
                            val selected = settings.radialMenuMode == mode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onUpdate(settings.copy(radialMenuMode = mode)) },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        s.radialMode(mode),
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        s.radialModeDesc(mode),
                                        color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }

                    Text(s.radialSlotsTitle, color = cs.onSurfaceVariant, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        settings.radialMenuSlots.forEachIndexed { idx, slot ->
                            RadialSlotEditorChip(
                                index = idx,
                                current = slot,
                                onSelect = { chosen ->
                                    val updated = settings.radialMenuSlots.toMutableList()
                                    updated[idx] = chosen
                                    onUpdate(settings.copy(radialMenuSlots = updated))
                                }
                            )
                        }
                    }

                    StudioHairlineDivider()

                    StudioSectionHeader(title = s.pressureTiltSection)
                    SPenToggleRow(
                        title = s.pressureSizeTitle,
                        subtitle = s.pressureSizeSub,
                        checked = settings.pressureToSize,
                        onCheckedChange = { onUpdate(settings.copy(pressureToSize = it)) }
                    )
                    SPenToggleRow(
                        title = s.pressureOpacityTitle,
                        subtitle = s.pressureOpacitySub,
                        checked = settings.pressureToOpacity,
                        onCheckedChange = { onUpdate(settings.copy(pressureToOpacity = it)) }
                    )
                    StudioSliderRow(
                        label = s.pressureGammaLabel,
                        valueText = String.format("%.2f", settings.pressureGamma),
                        value = settings.pressureGamma,
                        valueRange = 0.4f..2.2f,
                        onValueChange = { onUpdate(settings.copy(pressureGamma = it)) }
                    )
                    SPenToggleRow(
                        title = s.tiltEnabledTitle,
                        subtitle = s.tiltEnabledSub,
                        checked = settings.tiltEnabled,
                        onCheckedChange = { onUpdate(settings.copy(tiltEnabled = it)) }
                    )
                    if (settings.tiltEnabled) {
                        StudioSliderRow(
                            label = s.tiltSensLabel,
                            valueText = "${(settings.tiltSensitivity * 100f).roundToInt()}%",
                            value = settings.tiltSensitivity,
                            valueRange = 0.3f..1.8f,
                            onValueChange = { onUpdate(settings.copy(tiltSensitivity = it)) }
                        )
                    }

                    LiveSPenTestPad(settings = settings)

                    StudioHairlineDivider()

                    StudioSectionHeader(title = s.ergonomicsSection)
                    SPenToggleRow(
                        title = s.autoFadeTitle,
                        subtitle = s.autoFadeSub,
                        checked = settings.autoFadeUiOnPen,
                        onCheckedChange = { onUpdate(settings.copy(autoFadeUiOnPen = it)) }
                    )
                    SPenToggleRow(
                        title = s.hoverPreviewTitle,
                        subtitle = s.hoverPreviewSub,
                        checked = settings.hoverPreviewEnabled,
                        onCheckedChange = { onUpdate(settings.copy(hoverPreviewEnabled = it)) }
                    )
                    SPenToggleRow(
                        title = s.motionPredictTitle,
                        subtitle = s.motionPredictSub,
                        checked = settings.motionPredictionEnabled,
                        onCheckedChange = { onUpdate(settings.copy(motionPredictionEnabled = it)) }
                    )
                    SPenToggleRow(
                        title = s.twoFingerUndoTitle,
                        subtitle = s.twoFingerUndoSub,
                        checked = settings.twoFingerTapUndo,
                        onCheckedChange = { onUpdate(settings.copy(twoFingerTapUndo = it)) }
                    )
                    SPenToggleRow(
                        title = s.threeFingerRedoTitle,
                        subtitle = s.threeFingerRedoSub,
                        checked = settings.threeFingerTapRedo,
                        onCheckedChange = { onUpdate(settings.copy(threeFingerTapRedo = it)) }
                    )
                    SPenToggleRow(
                        title = s.leftHandedTitle,
                        subtitle = s.leftHandedSub,
                        checked = settings.leftHandedMode,
                        onCheckedChange = { onUpdate(settings.copy(leftHandedMode = it)) }
                    )
                    SPenToggleRow(
                        title = s.hapticsTitle,
                        subtitle = s.hapticsSub,
                        checked = settings.hapticFeedbackEnabled,
                        onCheckedChange = { onUpdate(settings.copy(hapticFeedbackEnabled = it)) }
                    )
                    SPenToggleRow(
                        title = s.fingerLongPressMenuTitle,
                        subtitle = s.fingerLongPressMenuSub,
                        checked = settings.fingerLongPressRadialMenu,
                        onCheckedChange = { onUpdate(settings.copy(fingerLongPressRadialMenu = it)) }
                    )
                }
            }
        }
    }

    if (showLocalGuide) {
        StylusBrandGuideDialog(onDismiss = { showLocalGuide = false })
    }
}

@Composable
private fun ButtonActionPickerRow(
    title: String,
    subtitle: String,
    selected: StylusButtonAction,
    onSelect: (StylusButtonAction) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        val selectorBox: @Composable (Modifier) -> Unit = { boxModifier ->
            Box(modifier = boxModifier) {
                StudioSurfaceButton(
                    onClick = { expanded = true },
                    label = s.stylusAction(selected),
                    selected = selected != StylusButtonAction.NONE,
                    height = 34.dp,
                    modifier = if (layout.isCompactWidth) Modifier.fillMaxWidth() else Modifier
                )
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    containerColor = cs.surfaceContainerHighest
                ) {
                    StylusButtonAction.entries.forEach { action ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        s.stylusAction(action),
                                        color = if (action == selected) cs.primary else cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(s.stylusActionDesc(action), color = cs.onSurfaceVariant, fontSize = 11.sp)
                                }
                            },
                            onClick = {
                                expanded = false
                                onSelect(action)
                            }
                        )
                    }
                }
            }
        }
        if (layout.isCompactWidth) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column {
                    Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.sp)
                }
                selectorBox(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.sp)
                }
                selectorBox(Modifier)
            }
        }
    }
}

@Composable
private fun RadialSlotEditorChip(
    index: Int,
    current: RadialMenuSlotAction,
    onSelect: (RadialMenuSlotAction) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = true },
            shape = RoundedCornerShape(12.dp),
            color = cs.surfaceContainerHigh
        ) {
            Text(
                text = "${index + 1}. ${s.radialSlot(current)}",
                color = cs.onSurface,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = cs.surfaceContainerHighest
        ) {
            RadialMenuSlotAction.entries.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            s.radialSlot(option),
                            color = if (option == current) cs.primary else cs.onSurface,
                            fontSize = 13.sp
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun SPenToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = cs.onPrimary,
                checkedTrackColor = cs.primary
            )
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LiveSPenTestPad(settings: SPenSettings) {
    val cs = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current
    var pressure by remember { mutableFloatStateOf(0f) }
    var tiltDeg by remember { mutableFloatStateOf(0f) }
    var toolLabel by remember { mutableStateOf(s.testPadWaiting) }
    val samples = remember { mutableStateListOf<Triple<Float, Float, Float>>() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainerHigh)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (layout.isCompactWidth) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = s.testPadHint,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.sp
                )
                Text(
                    text = s.testPadTelemetry(toolLabel, (pressure * 100f).roundToInt(), tiltDeg.roundToInt()),
                    style = TabularLabelStyle.copy(color = cs.primary, fontSize = 11.sp)
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.testPadHint,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = s.testPadTelemetry(toolLabel, (pressure * 100f).roundToInt(), tiltDeg.roundToInt()),
                    style = TabularLabelStyle.copy(color = cs.primary, fontSize = 11.sp)
                )
            }
        }
        val strokeColor = cs.primary
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(cs.surfaceContainerLowest)
                .pointerInteropFilter { event ->
                    val toolType = event.getToolType(0)
                    toolLabel = when (toolType) {
                        MotionEvent.TOOL_TYPE_STYLUS -> s.toolStylus
                        MotionEvent.TOOL_TYPE_ERASER -> s.toolEraserTip
                        MotionEvent.TOOL_TYPE_FINGER -> s.toolFinger
                        else -> s.toolPointer
                    }
                    val p = event.pressure.coerceIn(0.05f, 1f)
                    val shapedP = if (settings.pressureToSize) {
                        p.pow(settings.pressureGamma.coerceIn(0.35f, 2.5f))
                    } else 0.72f
                    val tRad = event.getAxisValue(MotionEvent.AXIS_TILT)
                    pressure = shapedP
                    tiltDeg = Math.toDegrees(tRad.toDouble()).toFloat()

                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            samples.clear()
                            samples.add(Triple(event.x, event.y, shapedP))
                        }
                        MotionEvent.ACTION_MOVE -> {
                            samples.add(Triple(event.x, event.y, shapedP))
                            if (samples.size > 160) samples.removeAt(0)
                        }
                    }
                    true
                }
        ) {
            for (i in 0 until samples.size - 1) {
                val (x1, y1, p1) = samples[i]
                val (x2, y2, p2) = samples[i + 1]
                val avgP = (p1 + p2) * 0.5f
                drawLine(
                    color = strokeColor.copy(
                        alpha = if (settings.pressureToOpacity) (0.3f + 0.7f * avgP) else 1f
                    ),
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = (3f + avgP * 22f),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
