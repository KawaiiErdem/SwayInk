package com.swayink.studio.export

import kotlin.math.roundToInt

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val isAnimated: Boolean
) {
    MP4("Video (MP4)", "mp4", "video/mp4", isAnimated = true),
    GIF("Hareketli GIF", "gif", "image/gif", isAnimated = true),
    PNG("Şeffaf / PNG Görsel", "png", "image/png", isAnimated = false),
    JPG("JPEG Görsel", "jpg", "image/jpeg", isAnimated = false),
    TIMELAPSE_MP4("Canlı Çizim (Timelapse MP4)", "mp4", "video/mp4", isAnimated = true)
}

data class ExportConfig(
    val format: ExportFormat = ExportFormat.MP4,
    val scalePercent: Int = 100,
    val fps: Int = 24,
    val loopCount: Int = 1,
    val timelapseDurationSec: Float = 5.0f,
    val includeTransparency: Boolean = true
)

private const val MAX_GIF_EXPORT_EDGE = 1280
private const val MAX_VIDEO_EXPORT_EDGE = 1920

fun resolveExportDimensions(
    canvasWidth: Int,
    canvasHeight: Int,
    config: ExportConfig
): Pair<Int, Int> {
    val scale = config.scalePercent.coerceIn(25, 200) / 100f
    val scaledW = (canvasWidth.coerceAtLeast(16) * scale).roundToInt().coerceAtLeast(64)
    val scaledH = (canvasHeight.coerceAtLeast(16) * scale).roundToInt().coerceAtLeast(64)

    return when (config.format) {
        ExportFormat.GIF -> {
            val maxEdge = maxOf(scaledW, scaledH)
            if (maxEdge > MAX_GIF_EXPORT_EDGE) {
                val factor = MAX_GIF_EXPORT_EDGE.toFloat() / maxEdge.toFloat()
                val outW = (scaledW * factor).roundToInt().coerceAtLeast(64)
                val outH = (scaledH * factor).roundToInt().coerceAtLeast(64)
                outW to outH
            } else {
                scaledW to scaledH
            }
        }

        ExportFormat.MP4, ExportFormat.TIMELAPSE_MP4 -> {
            val videoW = (((scaledW + 15) / 16) * 16).coerceAtMost(MAX_VIDEO_EXPORT_EDGE)
            val videoH = (((scaledH + 15) / 16) * 16).coerceAtMost(MAX_VIDEO_EXPORT_EDGE)
            videoW to videoH
        }

        ExportFormat.PNG, ExportFormat.JPG -> scaledW to scaledH
    }
}
