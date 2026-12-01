package com.swayink.studio.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.renderer.CanvasSceneRenderer
import com.swayink.studio.renderer.ProjectImageCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

class MediaExportManager(private val context: Context) {

    private val renderer = CanvasSceneRenderer(ProjectImageCache(context))

    suspend fun exportProject(
        document: ProjectDocument,
        config: ExportConfig,
        currentTimeSec: Float,
        onProgress: (Float, String) -> Unit
    ): ExportState.Completed = withContext(Dispatchers.IO) {
        val (targetW, targetH) = resolveExportDimensions(document.canvasWidth, document.canvasHeight, config)

        val safeName = document.name
            .replace(Regex("[^a-zA-Z0-9çğıöşüÇĞİÖŞÜ_-]+"), "_")
            .trim('_')
            .ifEmpty { "swayink_cizim" }
        val fileName = "${safeName}_${System.currentTimeMillis()}.${config.format.extension}"

        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cacheFile = File(exportsDir, fileName)

        when (config.format) {
            ExportFormat.PNG -> {
                onProgress(0.3f, "PNG karesi oluşturuluyor...")
                val renderDoc = if (config.includeTransparency) {
                    document
                } else {
                    document.copy(transparentBackground = false)
                }
                val bmp = renderer.renderFrameToBitmap(
                    document = renderDoc,
                    frameIndex = document.activeFrameIndex,
                    timeSec = currentTimeSec,
                    targetWidth = targetW,
                    targetHeight = targetH,
                    showCheckerboard = false
                )
                try {
                    FileOutputStream(cacheFile).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    }
                } finally {
                    bmp.recycle()
                }
            }

            ExportFormat.JPG -> {
                onProgress(0.3f, "JPEG görseli hazırlanıyor...")
                val renderDoc = document.copy(transparentBackground = false)
                val bmp = renderer.renderFrameToBitmap(
                    document = renderDoc,
                    frameIndex = document.activeFrameIndex,
                    timeSec = currentTimeSec,
                    targetWidth = targetW,
                    targetHeight = targetH,
                    showCheckerboard = false
                )
                val opaqueBmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                    Canvas(opaqueBmp).apply {
                        drawColor(document.backgroundColor)
                        drawBitmap(bmp, 0f, 0f, null)
                    }
                    FileOutputStream(cacheFile).use { fos ->
                        opaqueBmp.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                    }
                } finally {
                    bmp.recycle()
                    opaqueBmp.recycle()
                }
            }

            ExportFormat.GIF -> {
                val fps = config.fps.coerceIn(6, 24)
                val duration = document.loopDurationSec.coerceAtLeast(0.5f)
                val totalFrames = (duration * fps).roundToInt().coerceAtLeast(1)
                val delayMs = (1000f / fps).roundToInt().coerceAtLeast(40)
                val transparent = document.transparentBackground && config.includeTransparency
                val pixels = IntArray(targetW * targetH)
                val renderDoc = if (transparent) document else document.copy(transparentBackground = false)

                BufferedOutputStream(FileOutputStream(cacheFile), 32768).use { bos ->
                    val encoder = GifEncoder(
                        width = targetW,
                        height = targetH,
                        transparentEnabled = transparent,
                        streamTarget = bos
                    )
                    encoder.writeHeader()
                    for (f in 0 until totalFrames) {
                        coroutineContext.ensureActive()
                        val timeSec = (f.toFloat() / totalFrames.toFloat()) * duration
                        val frameIdx = if (document.frames.size > 1) {
                            ((timeSec / duration) * document.frames.size).toInt() % document.frames.size
                        } else {
                            document.activeFrameIndex
                        }
                        val bmp = renderer.renderFrameToBitmap(
                            document = renderDoc,
                            frameIndex = frameIdx,
                            timeSec = timeSec,
                            targetWidth = targetW,
                            targetHeight = targetH,
                            showCheckerboard = false
                        )
                        try {
                            bmp.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                            encoder.addFrame(pixels, delayMs)
                        } finally {
                            bmp.recycle()
                        }
                        onProgress((f + 1f) / totalFrames, "GIF karesi kodlanıyor (${f + 1}/$totalFrames)")
                    }
                    encoder.finish()
                }
                check(cacheFile.exists() && cacheFile.length() > 0L) { "GIF file was empty" }
            }

            ExportFormat.MP4 -> {
                val fps = config.fps.coerceIn(12, 60)
                val loops = config.loopCount.coerceIn(1, 10)
                val singleLoopFrames = (document.loopDurationSec * fps).roundToInt().coerceAtLeast(1)
                val totalFrames = singleLoopFrames * loops
                val renderDoc = document.copy(transparentBackground = false)
                val encoder = Mp4VideoEncoder(cacheFile, targetW, targetH, fps)
                try {
                    for (f in 0 until totalFrames) {
                        coroutineContext.ensureActive()
                        val loopFrame = f % singleLoopFrames
                        val timeSec = loopFrame.toFloat() / fps
                        val frameIdx = if (document.frames.size > 1) {
                            ((timeSec / document.loopDurationSec) * document.frames.size).toInt() % document.frames.size
                        } else {
                            document.activeFrameIndex
                        }
                        val bmp = renderer.renderFrameToBitmap(
                            document = renderDoc,
                            frameIndex = frameIdx,
                            timeSec = timeSec,
                            targetWidth = encoder.width,
                            targetHeight = encoder.height,
                            showCheckerboard = false
                        )
                        try {
                            encoder.encodeFrame(bmp)
                        } finally {
                            bmp.recycle()
                        }
                        onProgress((f + 1f) / totalFrames, "MP4 karesi işleniyor (${f + 1}/$totalFrames)")
                    }
                } finally {
                    encoder.finishAndRelease()
                }
            }

            ExportFormat.TIMELAPSE_MP4 -> {
                val fps = config.fps.coerceIn(15, 30)
                val duration = config.timelapseDurationSec.coerceIn(2f, 30f)
                val totalFrames = (duration * fps).roundToInt().coerceAtLeast(fps)
                val maxOrder = document.maxStrokeOrder().coerceAtLeast(1L)
                val holdFrames = fps
                val drawFrames = (totalFrames - holdFrames).coerceAtLeast(12)
                val renderDoc = document.copy(transparentBackground = false)

                val encoder = Mp4VideoEncoder(cacheFile, targetW, targetH, fps)
                try {
                    for (f in 0 until totalFrames) {
                        coroutineContext.ensureActive()
                        val timeSec = f.toFloat() / fps
                        val progressOrder = if (f >= drawFrames) {
                            maxOrder.toFloat()
                        } else {
                            (f.toFloat() / drawFrames.toFloat()) * maxOrder.toFloat()
                        }
                        val currentOrder = ceil(progressOrder.toDouble()).toLong().coerceIn(0L, maxOrder)
                        val frac = if (f >= drawFrames) 1f else {
                            val remainder = progressOrder - floor(progressOrder)
                            if (remainder <= 0.001f) 1f else remainder
                        }

                        val bmp = renderer.renderFrameToBitmap(
                            document = renderDoc,
                            frameIndex = document.activeFrameIndex,
                            timeSec = timeSec,
                            targetWidth = encoder.width,
                            targetHeight = encoder.height,
                            showCheckerboard = false,
                            maxStrokeOrder = currentOrder,
                            partialStrokeReveal = frac
                        )
                        try {
                            encoder.encodeFrame(bmp)
                        } finally {
                            bmp.recycle()
                        }
                        onProgress((f + 1f) / totalFrames, "Timelapse oluşturuluyor (${f + 1}/$totalFrames)")
                    }
                } finally {
                    encoder.finishAndRelease()
                }
            }
        }

        onProgress(0.96f, "Cihaz galerisine kaydediliyor...")
        val gallerySaved = saveFileToMediaStore(cacheFile, fileName, config.format)
        val shareUri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheFile
        )
        onProgress(1f, "Tamamlandı")
        ExportState.Completed(
            format = config.format,
            fileName = fileName,
            shareUri = shareUri,
            savedToGallery = gallerySaved
        )
    }

    private fun saveFileToMediaStore(file: File, displayName: String, format: ExportFormat): Boolean {
        return try {
            val resolver = context.contentResolver
            val isVideo = format == ExportFormat.MP4 || format == ExportFormat.TIMELAPSE_MP4
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
            } else {
                if (isVideo) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
            }
            val relativeDir = if (isVideo) {
                "${Environment.DIRECTORY_MOVIES}/SwayInk"
            } else {
                "${Environment.DIRECTORY_PICTURES}/SwayInk"
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }

            val uri = resolver.insert(collection, values) ?: return false
            try {
                val outStream = resolver.openOutputStream(uri)
                    ?: run {
                        runCatching { resolver.delete(uri, null, null) }
                        return false
                    }
                outStream.use { out ->
                    file.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                true
            } catch (_: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                false
            }
        } catch (_: Throwable) {
            false
        }
    }
}
