package com.swayink.studio.export

import android.net.Uri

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

sealed class ExportState {
    data object Idle : ExportState()
    data class Running(val progress: Float, val statusText: String) : ExportState()
    data class Completed(
        val format: ExportFormat,
        val fileName: String,
        val shareUri: Uri,
        val savedToGallery: Boolean
    ) : ExportState()

    data class Failed(val errorMessage: String) : ExportState()
}
