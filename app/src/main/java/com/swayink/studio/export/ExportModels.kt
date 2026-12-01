package com.swayink.studio.export

import android.net.Uri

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
