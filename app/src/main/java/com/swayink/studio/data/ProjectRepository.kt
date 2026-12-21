package com.swayink.studio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import com.swayink.studio.core.collab.CollabAssetSanitizer
import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEasing
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.PivotMode
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.ProjectSummary
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.newStudioId
import com.swayink.studio.renderer.CanvasSceneRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import kotlin.math.roundToInt

data class ImportedImageResult(
    val assetFileName: String,
    val width: Int,
    val height: Int
)

object StudioJson {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }
}

class ProjectRepository(private val context: Context) {

    private val projectsRoot = File(context.filesDir, "projects").apply { mkdirs() }
    private val starterSeedMarker = File(projectsRoot, ".seeded_v1")

    private fun projectDir(id: String): File = File(projectsRoot, id)
    private fun projectFile(id: String): File = File(projectDir(id), "project.json")
    private fun thumbnailFile(id: String): File = File(projectDir(id), "thumbnail.png")
    private fun assetsDir(id: String): File = File(projectDir(id), "assets")

    fun imageAssetFile(projectId: String, assetFileName: String): File =
        File(assetsDir(projectId), assetFileName)

    private fun atomicWriteBytes(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    suspend fun listProjects(): List<ProjectSummary> = withContext(Dispatchers.IO) {
        val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: return@withContext emptyList()
        val summaries = ArrayList<ProjectSummary>(dirs.size)
        for (dir in dirs) {
            val jsonFile = File(dir, "project.json")
            if (!jsonFile.exists()) continue
            runCatching {
                val doc = StudioJson.codec.decodeFromString<ProjectDocument>(jsonFile.readText())
                val thumb = File(dir, "thumbnail.png")
                summaries.add(
                    ProjectSummary(
                        id = doc.id,
                        name = doc.name,
                        canvasWidth = doc.canvasWidth,
                        canvasHeight = doc.canvasHeight,
                        updatedAt = doc.updatedAt,
                        createdAt = doc.createdAt,
                        layerCount = doc.currentFrame().layers.size,
                        frameCount = doc.frames.size,
                        hasMotion = doc.hasAnyMotion,
                        transparentBackground = doc.transparentBackground,
                        thumbnailPath = if (thumb.exists()) thumb.absolutePath else null
                    )
                )
            }
        }
        summaries.sortedByDescending { it.updatedAt }
    }

    suspend fun loadProject(id: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val file = projectFile(id)
        if (!file.exists()) return@withContext null
        runCatching {
            StudioJson.codec.decodeFromString<ProjectDocument>(file.readText())
        }.getOrNull()
    }

    suspend fun saveProject(
        document: ProjectDocument,
        thumbnailBitmap: Bitmap? = null
    ): ProjectDocument = withContext(Dispatchers.IO) {
        val updatedDoc = document.copy(updatedAt = System.currentTimeMillis())
        val bytes = StudioJson.codec.encodeToString(updatedDoc).toByteArray(Charsets.UTF_8)
        atomicWriteBytes(projectFile(updatedDoc.id), bytes)

        if (thumbnailBitmap != null) {
            val baos = ByteArrayOutputStream()
            thumbnailBitmap.compress(Bitmap.CompressFormat.PNG, 92, baos)
            atomicWriteBytes(thumbnailFile(updatedDoc.id), baos.toByteArray())
        }
        updatedDoc
    }

    suspend fun createProject(
        name: String,
        canvasWidth: Int,
        canvasHeight: Int,
        backgroundColor: Int,
        transparentBackground: Boolean,
        renderer: CanvasSceneRenderer
    ): ProjectDocument = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val firstLayer = DrawingLayer(name = "Katman 1")
        val doc = ProjectDocument(
            id = newStudioId(),
            name = name.ifBlank { "İsimsiz Çizim" },
            createdAt = now,
            updatedAt = now,
            canvasWidth = canvasWidth.coerceIn(256, 4096),
            canvasHeight = canvasHeight.coerceIn(256, 4096),
            backgroundColor = backgroundColor,
            transparentBackground = transparentBackground,
            frames = listOf(AnimationFrame(layers = listOf(firstLayer))),
            activeFrameIndex = 0,
            activeLayerId = firstLayer.id
        )
        val thumb = renderer.renderThumbnail(doc)
        try {
            saveProject(doc, thumb)
        } finally {
            thumb.recycle()
        }
    }

    suspend fun renameProject(id: String, newName: String) = withContext(Dispatchers.IO) {
        val doc = loadProject(id) ?: return@withContext
        val cleanName = newName.trim().ifEmpty { return@withContext }
        saveProject(doc.copy(name = cleanName))
    }

    suspend fun duplicateProject(id: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val source = loadProject(id) ?: return@withContext null
        val now = System.currentTimeMillis()
        val copyId = newStudioId()
        val duplicated = source.copy(
            id = copyId,
            name = "${source.name} (Kopya)",
            createdAt = now,
            updatedAt = now
        )
        val bytes = StudioJson.codec.encodeToString(duplicated).toByteArray(Charsets.UTF_8)
        atomicWriteBytes(projectFile(copyId), bytes)

        val srcThumb = thumbnailFile(id)
        if (srcThumb.exists()) {
            atomicWriteBytes(thumbnailFile(copyId), srcThumb.readBytes())
        }
        val srcAssets = assetsDir(id)
        if (srcAssets.exists() && srcAssets.isDirectory) {
            val dstAssets = assetsDir(copyId).apply { mkdirs() }
            srcAssets.listFiles()?.forEach { file ->
                if (file.isFile) {
                    atomicWriteBytes(File(dstAssets, file.name), file.readBytes())
                }
            }
        }
        duplicated
    }

    suspend fun importImageFromUri(projectId: String, uri: Uri): ImportedImageResult? = withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val origW = info.size.width.coerceAtLeast(1)
                val origH = info.size.height.coerceAtLeast(1)
                val maxDim = maxOf(origW, origH)
                if (maxDim > 2048) {
                    val ratio = 2048f / maxDim.toFloat()
                    decoder.setTargetSize(
                        (origW * ratio).roundToInt().coerceAtLeast(1),
                        (origH * ratio).roundToInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val assetName = "img_${newStudioId()}.png"
            val targetFile = imageAssetFile(projectId, assetName)
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, baos)
            val w = bitmap.width
            val h = bitmap.height
            bitmap.recycle()
            atomicWriteBytes(targetFile, baos.toByteArray())
            ImportedImageResult(assetFileName = assetName, width = w, height = h)
        }.getOrNull()
    }

    fun hasImageAsset(projectId: String, assetFileName: String): Boolean {
        return CollabAssetSanitizer.isValidAssetFileName(assetFileName) &&
            imageAssetFile(projectId, assetFileName).exists()
    }

    suspend fun saveImageAssetBytes(
        projectId: String,
        assetFileName: String,
        bytes: ByteArray
    ): Boolean = withContext(Dispatchers.IO) {
        if (!CollabAssetSanitizer.isValidAssetFileName(assetFileName)) return@withContext false
        if (bytes.isEmpty() || bytes.size > 4_000_000) return@withContext false
        runCatching {
            val targetFile = imageAssetFile(projectId, assetFileName)
            targetFile.parentFile?.mkdirs()
            atomicWriteBytes(targetFile, bytes)
            true
        }.getOrDefault(false)
    }

    suspend fun encodeAssetForCollab(
        projectId: String,
        assetFileName: String
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (!CollabAssetSanitizer.isValidAssetFileName(assetFileName)) return@withContext null
        val file = imageAssetFile(projectId, assetFileName)
        if (!file.exists()) return@withContext null
        val rawBytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
        if (rawBytes.isEmpty()) return@withContext null
        val encoder = Base64.getEncoder()
        if (rawBytes.size <= 450_000) {
            val mime = if (assetFileName.endsWith(".jpg", ignoreCase = true) ||
                assetFileName.endsWith(".jpeg", ignoreCase = true)
            ) {
                "image/jpeg"
            } else {
                "image/png"
            }
            return@withContext mime to encoder.encodeToString(rawBytes)
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
        try {
            val maxDim = 1280
            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val scale = minOf(maxDim.toFloat() / srcW.toFloat(), maxDim.toFloat() / srcH.toFloat(), 1f)
            val outW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val outH = (srcH * scale).roundToInt().coerceAtLeast(1)
            val scaled = if (scale < 0.999f) {
                Bitmap.createScaledBitmap(decoded, outW, outH, true)
            } else {
                decoded
            }
            try {
                val pngOut = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.PNG, 90, pngOut)
                val pngBytes = pngOut.toByteArray()
                if (pngBytes.size <= 600_000) {
                    "image/png" to encoder.encodeToString(pngBytes)
                } else {
                    val jpgOut = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, jpgOut)
                    val jpgBytes = jpgOut.toByteArray()
                    if (jpgBytes.size > 900_000) return@withContext null
                    "image/jpeg" to encoder.encodeToString(jpgBytes)
                }
            } finally {
                if (scaled !== decoded) scaled.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    suspend fun deleteProject(id: String) = withContext(Dispatchers.IO) {
        projectDir(id).deleteRecursively()
    }

    suspend fun ensureStarterProjectIfFirstRun(renderer: CanvasSceneRenderer) = withContext(Dispatchers.IO) {
        if (starterSeedMarker.exists()) return@withContext
        starterSeedMarker.parentFile?.mkdirs()
        starterSeedMarker.writeText("1")

        val existing = projectsRoot.listFiles()?.any { it.isDirectory && File(it, "project.json").exists() } == true
        if (existing) return@withContext

        val starterDoc = buildStarterWavingCharacterDoc()
        val thumb = renderer.renderThumbnail(starterDoc)
        try {
            saveProject(starterDoc, thumb)
        } finally {
            thumb.recycle()
        }
    }

    private fun buildStarterWavingCharacterDoc(): ProjectDocument {
        val bodyLayerId = newStudioId()
        val armLayerId = newStudioId()

        // Cute minimalist character head and torso (wiggle ink)
        val bodyStroke = Stroke(
            seed = 4021,
            brushType = BrushType.WIGGLE_INK,
            colorArgb = 0xFF1E1E24.toInt(),
            baseSize = 16f,
            opacity = 1f,
            wiggleIntensity = 0.85f,
            points = listOf(
                StrokePoint(760f, 520f, 0.7f),
                StrokePoint(790f, 410f, 0.8f),
                StrokePoint(910f, 360f, 0.85f),
                StrokePoint(1030f, 410f, 0.8f),
                StrokePoint(1055f, 525f, 0.75f),
                StrokePoint(1015f, 640f, 0.8f),
                StrokePoint(910f, 675f, 0.85f),
                StrokePoint(805f, 640f, 0.8f),
                StrokePoint(760f, 520f, 0.7f)
            ),
            createdOrder = 1L
        )
        val eyeLeft = Stroke(
            seed = 4022,
            brushType = BrushType.INK_GPEN,
            colorArgb = 0xFF1E1E24.toInt(),
            baseSize = 18f,
            points = listOf(StrokePoint(860f, 505f, 0.9f), StrokePoint(862f, 520f, 0.9f)),
            createdOrder = 2L
        )
        val eyeRight = Stroke(
            seed = 4023,
            brushType = BrushType.INK_GPEN,
            colorArgb = 0xFF1E1E24.toInt(),
            baseSize = 18f,
            points = listOf(StrokePoint(960f, 505f, 0.9f), StrokePoint(962f, 520f, 0.9f)),
            createdOrder = 3L
        )
        val smile = Stroke(
            seed = 4024,
            brushType = BrushType.WIGGLE_INK,
            colorArgb = 0xFFE85A34.toInt(),
            baseSize = 13f,
            points = listOf(
                StrokePoint(878f, 568f, 0.65f),
                StrokePoint(912f, 588f, 0.85f),
                StrokePoint(946f, 566f, 0.65f)
            ),
            createdOrder = 4L
        )
        val torso = Stroke(
            seed = 4025,
            brushType = BrushType.WIGGLE_INK,
            colorArgb = 0xFF1E1E24.toInt(),
            baseSize = 16f,
            points = listOf(
                StrokePoint(835f, 665f, 0.75f),
                StrokePoint(810f, 890f, 0.85f),
                StrokePoint(1010f, 890f, 0.85f),
                StrokePoint(985f, 665f, 0.75f)
            ),
            createdOrder = 5L
        )

        // Arm pivoted cleanly at the elbow (1095, 725)
        val forearm = Stroke(
            seed = 4026,
            brushType = BrushType.WIGGLE_INK,
            colorArgb = 0xFFE85A34.toInt(),
            baseSize = 17f,
            points = listOf(
                StrokePoint(995f, 715f, 0.75f),
                StrokePoint(1095f, 725f, 0.85f),
                StrokePoint(1165f, 625f, 0.85f),
                StrokePoint(1210f, 535f, 0.8f)
            ),
            createdOrder = 6L
        )
        val fingers = Stroke(
            seed = 4027,
            brushType = BrushType.WIGGLE_INK,
            colorArgb = 0xFFE85A34.toInt(),
            baseSize = 14f,
            points = listOf(
                StrokePoint(1188f, 505f, 0.75f),
                StrokePoint(1210f, 535f, 0.85f),
                StrokePoint(1245f, 500f, 0.75f),
                StrokePoint(1210f, 535f, 0.8f),
                StrokePoint(1258f, 548f, 0.75f)
            ),
            createdOrder = 7L
        )

        val bodyLayer = DrawingLayer(
            id = bodyLayerId,
            name = "Gövde (Titrek)",
            strokes = listOf(bodyStroke, eyeLeft, eyeRight, smile, torso),
            motion = LayerMotion(
                boilEnabled = true,
                boilAmplitude = 2.0f,
                boilFps = 8,
                boilLoopFrames = 4,
                effects = listOf(
                    LayerTransformEffect(
                        type = MotionEffectType.ZOOM_PULSE,
                        intensity = 0.03f,
                        cyclesPerLoop = 1,
                        easing = MotionEasing.SINE
                    )
                )
            )
        )

        val armLayer = DrawingLayer(
            id = armLayerId,
            name = "El (Dirsek Pivot)",
            strokes = listOf(forearm, fingers),
            motion = LayerMotion(
                boilEnabled = true,
                boilAmplitude = 2.2f,
                boilFps = 8,
                boilLoopFrames = 4,
                pivotMode = PivotMode.CUSTOM,
                pivotX = 1095f,
                pivotY = 725f,
                effects = listOf(
                    LayerTransformEffect(
                        type = MotionEffectType.SWING,
                        intensity = 20f,
                        cyclesPerLoop = 2,
                        easing = MotionEasing.SPRING
                    )
                )
            )
        )

        return ProjectDocument(
            id = newStudioId(),
            name = "El Sallayan Eskiz",
            canvasWidth = 1920,
            canvasHeight = 1200,
            backgroundColor = 0xFFF7F4EE.toInt(),
            transparentBackground = false,
            loopDurationSec = 2.0f,
            playbackFps = 24,
            frames = listOf(AnimationFrame(layers = listOf(bodyLayer, armLayer))),
            activeFrameIndex = 0,
            activeLayerId = armLayerId
        )
    }
}
