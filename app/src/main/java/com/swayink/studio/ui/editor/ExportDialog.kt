package com.swayink.studio.ui.editor

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import com.swayink.studio.export.ExportState
import com.swayink.studio.export.resolveExportDimensions
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioHairlineDivider
import com.swayink.studio.ui.theme.StudioSliderRow
import com.swayink.studio.ui.theme.TabularLabelStyle
import kotlin.math.roundToInt

@Composable
fun ExportDialog(
    projectName: String,
    canvasWidth: Int,
    canvasHeight: Int,
    transparentCanvas: Boolean,
    config: ExportConfig,
    exportState: ExportState,
    onUpdateConfig: (ExportConfig) -> Unit,
    onStartExport: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    val layout = LocalStudioLayout.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp)
                .heightIn(max = (layout.heightDp * 0.92f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(if (layout.isPhone) 16.dp else 22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = s.exportTitle,
                            color = cs.onSurface,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.exportSubtitle(projectName),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                    }
                }

                StudioHairlineDivider()

                Text(s.exportFormatLabel, color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        val selected = config.format == fmt
                        val fmtLabel = when (fmt) {
                            ExportFormat.MP4 -> s.exportMp4
                            ExportFormat.GIF -> s.exportGif
                            ExportFormat.PNG -> s.exportPng
                            ExportFormat.JPG -> s.exportJpg
                            ExportFormat.TIMELAPSE_MP4 -> s.exportTimelapse
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = exportState !is ExportState.Running) {
                                    val nextFps = if (fmt == ExportFormat.GIF && config.fps > 18) 15 else config.fps
                                    onUpdateConfig(config.copy(format = fmt, fps = nextFps))
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    fmtLabel,
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    ".${fmt.extension.uppercase()}",
                                    style = TabularLabelStyle.copy(
                                        fontSize = 11.sp,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }

                val (outW, outH) = resolveExportDimensions(canvasWidth, canvasHeight, config)
                val scaleChipsRow: @Composable () -> Unit = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(50, 100, 150).forEach { pct ->
                            val sel = config.scalePercent == pct
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) cs.primaryContainer else cs.surfaceContainerHigh)
                                    .clickable(enabled = exportState !is ExportState.Running) {
                                        onUpdateConfig(config.copy(scalePercent = pct))
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    "%$pct",
                                    color = if (sel) cs.onPrimaryContainer else cs.onSurface,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                if (layout.isCompactWidth) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.resolutionLabel(outW, outH), style = TabularLabelStyle.copy(color = cs.onSurfaceVariant))
                        scaleChipsRow()
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.resolutionLabel(outW, outH), style = TabularLabelStyle.copy(color = cs.onSurfaceVariant))
                        scaleChipsRow()
                    }
                }

                if (config.format.isAnimated) {
                    val maxFps = if (config.format == ExportFormat.GIF) 24f else 60f
                    StudioSliderRow(
                        label = s.fpsLabel,
                        valueText = "${config.fps} FPS",
                        value = config.fps.toFloat().coerceIn(8f, maxFps),
                        valueRange = 8f..maxFps,
                        onValueChange = { onUpdateConfig(config.copy(fps = it.roundToInt())) }
                    )
                }

                if (config.format == ExportFormat.MP4) {
                    StudioSliderRow(
                        label = s.loopRepeatLabel,
                        valueText = "${config.loopCount}×",
                        value = config.loopCount.toFloat(),
                        valueRange = 1f..8f,
                        onValueChange = { onUpdateConfig(config.copy(loopCount = it.roundToInt().coerceIn(1, 8))) }
                    )
                }

                if (config.format == ExportFormat.TIMELAPSE_MP4) {
                    StudioSliderRow(
                        label = s.timelapseDurationLabel,
                        valueText = "${String.format("%.1f", config.timelapseDurationSec)} s",
                        value = config.timelapseDurationSec,
                        valueRange = 3f..20f,
                        onValueChange = { onUpdateConfig(config.copy(timelapseDurationSec = it)) }
                    )
                }

                if (transparentCanvas && (config.format == ExportFormat.PNG || config.format == ExportFormat.GIF)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.keepTransparencyLabel, color = cs.onSurface, fontSize = 13.sp)
                        Switch(
                            checked = config.includeTransparency,
                            onCheckedChange = { onUpdateConfig(config.copy(includeTransparency = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = cs.onPrimary, checkedTrackColor = cs.primary)
                        )
                    }
                }

                when (exportState) {
                    is ExportState.Running -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { exportState.progress.coerceIn(0f, 1f) },
                                color = cs.primary,
                                trackColor = cs.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Text(exportState.statusText, color = cs.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }

                    is ExportState.Completed -> {
                        val shareAction = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = exportState.format.mimeType
                                putExtra(Intent.EXTRA_STREAM, exportState.shareUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, s.shareChooserTitle))
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = semantic.success.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (layout.isCompactWidth) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Outlined.CheckCircleOutline, null, tint = semantic.success, modifier = Modifier.size(22.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (exportState.savedToGallery) s.savedToGallery else s.fileReady,
                                                color = cs.onSurface,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(exportState.fileName, color = cs.onSurfaceVariant, fontSize = 11.sp)
                                        }
                                    }
                                    Button(
                                        onClick = shareAction,
                                        colors = ButtonDefaults.buttonColors(containerColor = cs.surfaceContainerHighest, contentColor = cs.onSurface),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(s.shareBtn, fontSize = 12.sp)
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.CheckCircleOutline, null, tint = semantic.success, modifier = Modifier.size(22.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (exportState.savedToGallery) s.savedToGallery else s.fileReady,
                                            color = cs.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(exportState.fileName, color = cs.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Button(
                                        onClick = shareAction,
                                        colors = ButtonDefaults.buttonColors(containerColor = cs.surfaceContainerHighest, contentColor = cs.onSurface)
                                    ) {
                                        Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(s.shareBtn, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    is ExportState.Failed -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.error.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.ErrorOutline, null, tint = cs.error)
                                Text(exportState.errorMessage, color = cs.onSurface, fontSize = 12.sp)
                            }
                        }
                    }

                    ExportState.Idle -> Unit
                }

                Button(
                    onClick = onStartExport,
                    enabled = exportState !is ExportState.Running,
                    colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = if (exportState is ExportState.Running) s.processingBtn else s.exportAndSaveBtn,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
