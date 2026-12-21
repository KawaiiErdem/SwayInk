package com.swayink.studio.desktop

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
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.core.engine.newStudioId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import kotlin.math.roundToInt

object DesktopJson {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }
}

data class DesktopImportedImage(
    val assetFileName: String,
    val width: Int,
    val height: Int
)

class DesktopStorage(
    rootOverride: File? = null
) {
    val rootDir: File = (rootOverride ?: resolvePlatformDataDir()).apply { mkdirs() }
    private val projectsRoot = File(rootDir, "projects").apply { mkdirs() }
    private val settingsFile = File(rootDir, "spen_settings.json")
    private val starterSeedMarker = File(projectsRoot, ".seeded_v1")

    private fun resolvePlatformDataDir(): File {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val home = System.getProperty("user.home").orEmpty()
        return when {
            "win" in os -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                if (appData != null) File(appData, "SwayInk") else File(home, "SwayInk")
            }
            "mac" in os -> File(home, "Library/Application Support/SwayInk")
            else -> {
                val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                if (xdg != null) File(xdg, "swayink") else File(home, ".local/share/swayink")
            }
        }
    }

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
            runCatching { fos.fd.sync() }
        }
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    suspend fun loadSettings(): SPenSettings = withContext(Dispatchers.IO) {
        if (!settingsFile.exists()) return@withContext SPenSettings()
        runCatching {
            DesktopJson.codec.decodeFromString<SPenSettings>(settingsFile.readText())
        }.getOrDefault(SPenSettings())
    }

    suspend fun saveSettings(settings: SPenSettings) = withContext(Dispatchers.IO) {
        val json = DesktopJson.codec.encodeToString(settings)
        atomicWriteBytes(settingsFile, json.toByteArray(Charsets.UTF_8))
    }

    suspend fun listProjects(): List<ProjectSummary> = withContext(Dispatchers.IO) {
        val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: return@withContext emptyList()
        val summaries = ArrayList<ProjectSummary>(dirs.size)
        for (dir in dirs) {
            val jsonFile = File(dir, "project.json")
            if (!jsonFile.exists()) continue
            runCatching {
                val doc = DesktopJson.codec.decodeFromString<ProjectDocument>(jsonFile.readText())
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
            DesktopJson.codec.decodeFromString<ProjectDocument>(file.readText())
        }.getOrNull()
    }

    suspend fun saveProject(document: ProjectDocument, thumbnailPng: ByteArray?): ProjectDocument =
        withContext(Dispatchers.IO) {
            val stamped = document.copy(updatedAt = System.currentTimeMillis())
            val dir = projectDir(stamped.id)
            dir.mkdirs()
            val json = DesktopJson.codec.encodeToString(stamped)
            atomicWriteBytes(projectFile(stamped.id), json.toByteArray(Charsets.UTF_8))
            if (thumbnailPng != null && thumbnailPng.isNotEmpty()) {
                atomicWriteBytes(thumbnailFile(stamped.id), thumbnailPng)
            }
            stamped
        }

    suspend fun importImageFromFile(projectId: String, sourceFile: File): DesktopImportedImage? =
        withContext(Dispatchers.IO) {
            if (!sourceFile.exists()) return@withContext null
            val raw = runCatching { Image.makeFromEncoded(sourceFile.readBytes()) }.getOrNull()
                ?: return@withContext null
            val outW: Int
            val outH: Int
            val outBytes = try {
                val maxDim = 2048
                val srcW = raw.width.coerceAtLeast(1)
                val srcH = raw.height.coerceAtLeast(1)
                val scale = minOf(maxDim.toFloat() / srcW.toFloat(), maxDim.toFloat() / srcH.toFloat(), 1f)
                outW = (srcW * scale).roundToInt().coerceAtLeast(1)
                outH = (srcH * scale).roundToInt().coerceAtLeast(1)

                val surface = Surface.makeRasterN32Premul(outW, outH)
                try {
                    val paint = Paint().apply { isAntiAlias = true }
                    surface.canvas.drawImageRect(raw, Rect.makeWH(outW.toFloat(), outH.toFloat()), paint)
                    val snapshot = surface.makeImageSnapshot()
                    try {
                        snapshot.encodeToData(EncodedImageFormat.PNG)?.bytes
                    } finally {
                        snapshot.close()
                    }
                } finally {
                    surface.close()
                }
            } finally {
                raw.close()
            } ?: return@withContext null

            val assetName = "img_${newStudioId()}.png"
            val dir = assetsDir(projectId).apply { mkdirs() }
            atomicWriteBytes(File(dir, assetName), outBytes)
            DesktopImportedImage(assetName, outW, outH)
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
            val dir = assetsDir(projectId).apply { mkdirs() }
            atomicWriteBytes(File(dir, assetFileName), bytes)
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
        val raw = runCatching { Image.makeFromEncoded(rawBytes) }.getOrNull() ?: return@withContext null
        try {
            val maxDim = 1280
            val srcW = raw.width.coerceAtLeast(1)
            val srcH = raw.height.coerceAtLeast(1)
            val scale = minOf(maxDim.toFloat() / srcW.toFloat(), maxDim.toFloat() / srcH.toFloat(), 1f)
            val outW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val outH = (srcH * scale).roundToInt().coerceAtLeast(1)
            val surface = Surface.makeRasterN32Premul(outW, outH)
            try {
                val paint = Paint().apply { isAntiAlias = true }
                surface.canvas.drawImageRect(raw, Rect.makeWH(outW.toFloat(), outH.toFloat()), paint)
                val snapshot = surface.makeImageSnapshot()
                try {
                    val pngBytes = snapshot.encodeToData(EncodedImageFormat.PNG)?.bytes
                    if (pngBytes != null && pngBytes.size <= 600_000) {
                        "image/png" to encoder.encodeToString(pngBytes)
                    } else {
                        val jpgBytes = snapshot.encodeToData(EncodedImageFormat.JPEG, 82)?.bytes
                            ?: return@withContext null
                        if (jpgBytes.size > 900_000) return@withContext null
                        "image/jpeg" to encoder.encodeToString(jpgBytes)
                    }
                } finally {
                    snapshot.close()
                }
            } finally {
                surface.close()
            }
        } finally {
            raw.close()
        }
    }

    suspend fun createProject(
        name: String,
        width: Int,
        height: Int,
        backgroundColor: Int,
        transparentBackground: Boolean,
        renderer: DesktopSceneRenderer
    ): ProjectDocument = withContext(Dispatchers.IO) {
        val baseLayer = DrawingLayer(name = "Katman 1")
        val doc = ProjectDocument(
            name = name.ifBlank { "Yeni Eskiz" },
            canvasWidth = width,
            canvasHeight = height,
            backgroundColor = backgroundColor,
            transparentBackground = transparentBackground,
            frames = listOf(AnimationFrame(layers = listOf(baseLayer))),
            activeFrameIndex = 0,
            activeLayerId = baseLayer.id
        )
        val thumb = renderer.renderThumbnailPngBytes(doc, maxDimension = 480)
        saveProject(doc, thumb)
    }

    suspend fun deleteProject(id: String) = withContext(Dispatchers.IO) {
        projectDir(id).deleteRecursively()
    }

    suspend fun duplicateProject(id: String, renderer: DesktopSceneRenderer): ProjectDocument? =
        withContext(Dispatchers.IO) {
            val orig = loadProject(id) ?: return@withContext null
            val now = System.currentTimeMillis()
            val copyDoc = orig.copy(
                id = newStudioId(),
                name = "${orig.name} (Kopya)",
                createdAt = now,
                updatedAt = now
            )
            val srcAssets = assetsDir(orig.id)
            if (srcAssets.exists() && srcAssets.isDirectory) {
                val dstAssets = assetsDir(copyDoc.id).apply { mkdirs() }
                srcAssets.listFiles()?.forEach { f ->
                    if (f.isFile) f.copyTo(File(dstAssets, f.name), overwrite = true)
                }
            }
            val thumb = renderer.renderThumbnailPngBytes(copyDoc, maxDimension = 480)
            saveProject(copyDoc, thumb)
        }

    suspend fun renameProject(id: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        val orig = loadProject(id) ?: return@withContext false
        val clean = newName.trim()
        if (clean.isEmpty()) return@withContext false
        saveProject(orig.copy(name = clean), null)
        true
    }

    suspend fun ensureStarterProjectIfFirstRun(renderer: DesktopSceneRenderer) = withContext(Dispatchers.IO) {
        if (starterSeedMarker.exists() || listProjects().isNotEmpty()) {
            starterSeedMarker.writeText("ok")
            return@withContext
        }
        val bodyLayer = DrawingLayer(
            name = "Gövde (Sallanan)",
            strokes = listOf(
                Stroke(
                    seed = 1042,
                    brushType = BrushType.WIGGLE_INK,
                    colorArgb = 0xFF232226.toInt(),
                    baseSize = 18f,
                    points = listOf(
                        StrokePoint(960f, 820f, 0.8f),
                        StrokePoint(920f, 700f, 0.9f),
                        StrokePoint(960f, 520f, 0.9f),
                        StrokePoint(1010f, 700f, 0.9f),
                        StrokePoint(960f, 820f, 0.7f)
                    )
                )
            ),
            motion = LayerMotion(
                pivotMode = PivotMode.AUTO_CENTER,
                boilEnabled = true,
                boilAmplitude = 2.6f,
                boilFps = 8,
                effects = listOf(
                    LayerTransformEffect(
                        type = MotionEffectType.SWING,
                        enabled = true,
                        intensity = 7.5f,
                        cyclesPerLoop = 1,
                        easing = MotionEasing.SINE
                    )
                )
            )
        )
        val haloLayer = DrawingLayer(
            name = "Canlı Parıltı",
            strokes = listOf(
                Stroke(
                    seed = 3391,
                    brushType = BrushType.ELECTRIC_NEON,
                    colorArgb = 0xFF42C8FF.toInt(),
                    baseSize = 10f,
                    points = listOf(
                        StrokePoint(760f, 430f, 0.7f),
                        StrokePoint(860f, 320f, 0.85f),
                        StrokePoint(980f, 300f, 0.95f),
                        StrokePoint(1100f, 350f, 0.85f),
                        StrokePoint(1180f, 460f, 0.7f)
                    )
                ),
                Stroke(
                    seed = 7711,
                    brushType = BrushType.SPARKLE_DUST,
                    colorArgb = 0xFFFFB44C.toInt(),
                    baseSize = 14f,
                    points = listOf(
                        StrokePoint(740f, 620f, 0.7f),
                        StrokePoint(880f, 520f, 0.85f),
                        StrokePoint(1040f, 520f, 0.85f),
                        StrokePoint(1190f, 620f, 0.7f)
                    )
                )
            ),
            motion = LayerMotion(
                pivotMode = PivotMode.CANVAS_CENTER,
                boilEnabled = true,
                boilAmplitude = 1.6f,
                effects = listOf(
                    LayerTransformEffect(
                        type = MotionEffectType.FLOAT,
                        enabled = true,
                        intensity = 16f,
                        cyclesPerLoop = 1,
                        easing = MotionEasing.SINE
                    )
                )
            )
        )
        val demoDoc = ProjectDocument(
            name = "Hoş Geldin Canlı Eskizi",
            canvasWidth = 1920,
            canvasHeight = 1200,
            backgroundColor = 0xFFF7F4EE.toInt(),
            frames = listOf(AnimationFrame(layers = listOf(bodyLayer, haloLayer))),
            activeFrameIndex = 0,
            activeLayerId = haloLayer.id
        )
        val thumb = renderer.renderThumbnailPngBytes(demoDoc, maxDimension = 480)
        saveProject(demoDoc, thumb)
        starterSeedMarker.writeText("ok")
    }
}
