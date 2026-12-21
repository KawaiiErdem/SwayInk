package com.swayink.studio.desktop

import com.swayink.studio.core.engine.AnimationFrame
import com.swayink.studio.core.engine.BrushCatalog
import com.swayink.studio.core.engine.BrushType
import com.swayink.studio.core.engine.DrawingLayer
import com.swayink.studio.core.engine.LayerMotion
import com.swayink.studio.core.engine.LayerTransformEffect
import com.swayink.studio.core.engine.MotionEffectType
import com.swayink.studio.core.engine.ProjectDocument
import com.swayink.studio.core.engine.SPenSettings
import com.swayink.studio.core.engine.Stroke
import com.swayink.studio.core.engine.StrokePoint
import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory

class DesktopRendererTest {

    @Test
    fun rendersAllTwentyBrushesAndExportsPngJpgAndAnimatedGif() {
        val strokes = BrushType.entries.mapIndexed { idx, brush ->
            val y = 40f + idx * 24f
            Stroke(
                seed = 100 + idx,
                brushType = brush,
                colorArgb = 0xFFE85A34.toInt(),
                baseSize = 10f,
                isEraser = BrushCatalog.spec(brush).isEraser,
                points = listOf(
                    StrokePoint(40f, y, 0.4f),
                    StrokePoint(160f, y + 8f, 0.85f),
                    StrokePoint(320f, y - 4f, 0.6f)
                )
            )
        }
        val layer = DrawingLayer(
            name = "All Brushes",
            strokes = strokes,
            motion = LayerMotion(
                boilEnabled = true,
                effects = listOf(LayerTransformEffect(type = MotionEffectType.SWING, intensity = 5f))
            )
        )
        val doc = ProjectDocument(
            id = "render-test",
            name = "Desktop Test",
            canvasWidth = 480,
            canvasHeight = 600,
            loopDurationSec = 1.0f,
            frames = listOf(AnimationFrame(layers = listOf(layer))),
            activeLayerId = layer.id
        )

        val renderer = DesktopSceneRenderer()
        val thumb = renderer.renderThumbnailPngBytes(doc, maxDimension = 240)
        assertTrue(thumb.size > 200)
        assertEquals(0x89.toByte(), thumb[0])
        assertEquals('P'.code.toByte(), thumb[1])
        assertEquals('N'.code.toByte(), thumb[2])
        assertEquals('G'.code.toByte(), thumb[3])

        val pngBytes = renderer.exportToBytes(
            doc,
            ExportConfig(format = ExportFormat.PNG, scalePercent = 50),
            currentTimeSec = 0.25f
        )
        assertTrue(pngBytes.size > 200)
        assertEquals(0x89.toByte(), pngBytes[0])

        val jpgBytes = renderer.exportToBytes(
            doc,
            ExportConfig(format = ExportFormat.JPG, scalePercent = 50),
            currentTimeSec = 0.25f
        )
        assertTrue(jpgBytes.size > 200)
        assertEquals(0xFF.toByte(), jpgBytes[0])
        assertEquals(0xD8.toByte(), jpgBytes[1])

        val gifBytes = renderer.exportToBytes(
            doc,
            ExportConfig(format = ExportFormat.GIF, scalePercent = 50, fps = 8),
            currentTimeSec = 0f
        )
        assertTrue(gifBytes.size > 200)
        val header = String(gifBytes, 0, 6, Charsets.US_ASCII)
        assertEquals("GIF89a", header)
    }

    @Test
    fun desktopStorageSavesProjectsAndSettingsCleanly() = runBlocking {
        val tempDir = createTempDirectory("swayink-desktop-test").toFile()
        try {
            val storage = DesktopStorage(rootOverride = tempDir)
            val renderer = DesktopSceneRenderer()

            val settings = SPenSettings(
                collabDisplayName = "LinuxArtist",
                hasSeenBrandStylusGuide = true
            )
            storage.saveSettings(settings)
            assertEquals(settings, storage.loadSettings())

            val created = storage.createProject(
                name = "Sketch One",
                width = 800,
                height = 600,
                backgroundColor = 0xFFF7F4EE.toInt(),
                transparentBackground = false,
                renderer = renderer
            )
            val list = storage.listProjects()
            assertEquals(1, list.size)
            assertEquals("Sketch One", list.first().name)
            assertTrue(storage.renameProject(created.id, "Renamed Sketch"))
            assertEquals("Renamed Sketch", storage.loadProject(created.id)?.name)

            val dup = storage.duplicateProject(created.id, renderer)
            assertTrue(dup != null && dup.id != created.id)
            assertEquals(2, storage.listProjects().size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun concurrentRenderingAndThumbnailGenerationIsThreadSafe() {
        val brushes = listOf(
            BrushType.WIGGLE_INK,
            BrushType.INK_GPEN,
            BrushType.CHISEL_MARKER,
            BrushType.ELECTRIC_NEON,
            BrushType.WATERCOLOR
        )
        val strokes = brushes.mapIndexed { sIdx, brush ->
            val pts = (0 until 80).map { pIdx ->
                StrokePoint(
                    x = 30f + pIdx * 5f,
                    y = 60f + sIdx * 65f + (pIdx % 7) * 2.5f,
                    pressure = 0.35f + (pIdx % 10) * 0.06f
                )
            }
            Stroke(
                seed = 700 + sIdx,
                brushType = brush,
                colorArgb = 0xFF1A1A1D.toInt(),
                baseSize = 14f,
                points = pts
            )
        }
        val layer = DrawingLayer(name = "Concurrent Layer", strokes = strokes)
        val doc = ProjectDocument(
            id = "concurrent-render-test",
            name = "Concurrent Test",
            canvasWidth = 640,
            canvasHeight = 480,
            frames = listOf(AnimationFrame(layers = listOf(layer))),
            activeLayerId = layer.id
        )

        val sharedRenderer = DesktopSceneRenderer()
        val firstFailure = AtomicReference<Throwable?>(null)

        val uiThreads = (0 until 2).map { threadIdx ->
            thread(name = "render-ui-$threadIdx") {
                runCatching {
                    val surface = Surface.makeRasterN32Premul(doc.canvasWidth, doc.canvasHeight)
                    try {
                        for (iter in 0 until 25) {
                            sharedRenderer.renderScene(
                                canvas = surface.canvas,
                                document = doc,
                                timeSec = (iter % 10) * 0.1f,
                                options = DesktopSceneRenderOptions(
                                    showDraftingGrid = iter % 2 == 0,
                                    liveStroke = strokes[iter % strokes.size],
                                    liveStrokeLayerId = layer.id
                                )
                            )
                        }
                    } finally {
                        surface.close()
                    }
                }.onFailure { err ->
                    firstFailure.compareAndSet(null, err)
                }
            }
        }

        val thumbThreads = (0 until 2).map { threadIdx ->
            thread(name = "render-thumb-$threadIdx") {
                runCatching {
                    for (iter in 0 until 25) {
                        val png = sharedRenderer.renderThumbnailPngBytes(doc, maxDimension = 320)
                        assertTrue("Thumbnail PNG too small", png.size > 120)
                        assertEquals(0x89.toByte(), png[0])
                        assertEquals('P'.code.toByte(), png[1])
                        assertEquals('N'.code.toByte(), png[2])
                        assertEquals('G'.code.toByte(), png[3])
                    }
                }.onFailure { err ->
                    firstFailure.compareAndSet(null, err)
                }
            }
        }

        (uiThreads + thumbThreads).forEach { it.join() }
        assertNull("Concurrent render failure: ${firstFailure.get()}", firstFailure.get())
    }

    @Test
    fun layerCacheClassificationAndCachedRenderWorkCleanly() {
        val staticStroke = Stroke(
            seed = 1,
            brushType = BrushType.INK_GPEN,
            colorArgb = 0xFF1A1A1D.toInt(),
            baseSize = 10f,
            points = listOf(StrokePoint(20f, 20f, 0.7f), StrokePoint(120f, 90f, 0.8f))
        )
        val staticLayer = DrawingLayer(name = "Static", strokes = listOf(staticStroke))
        assertEquals(
            com.swayink.studio.core.engine.LayerAnimationKind.STATIC,
            com.swayink.studio.core.engine.LayerRenderCacheSupport.classifyLayerAnimation(staticLayer)
        )
        assertEquals(
            0,
            com.swayink.studio.core.engine.LayerRenderCacheSupport.quantizeLayerTime(
                staticLayer,
                2.73f,
                4.0f
            ).first
        )

        val swingMotion = LayerMotion(
            effects = listOf(LayerTransformEffect(type = MotionEffectType.SWING, enabled = true, intensity = 12f))
        )
        val swingStaticLayer = staticLayer.copy(motion = swingMotion)
        assertEquals(
            com.swayink.studio.core.engine.LayerAnimationKind.STATIC,
            com.swayink.studio.core.engine.LayerRenderCacheSupport.classifyLayerAnimation(swingStaticLayer)
        )

        val wiggleStroke = staticStroke.copy(brushType = BrushType.WIGGLE_INK)
        val boilLayer = DrawingLayer(name = "Boil", strokes = listOf(wiggleStroke))
        assertEquals(
            com.swayink.studio.core.engine.LayerAnimationKind.BOIL_ONLY,
            com.swayink.studio.core.engine.LayerRenderCacheSupport.classifyLayerAnimation(boilLayer)
        )
        val distinctBoilBuckets = (0 until 40).map { i ->
            com.swayink.studio.core.engine.LayerRenderCacheSupport.quantizeLayerTime(
                boilLayer,
                i * 0.05f,
                4.0f
            ).first
        }.toSet()
        assertTrue("Expected <= 4 boil buckets for WIGGLE_INK, got $distinctBoilBuckets", distinctBoilBuckets.size <= 4)

        val neonLayer = DrawingLayer(name = "Neon", strokes = listOf(staticStroke.copy(brushType = BrushType.ELECTRIC_NEON)))
        assertEquals(
            com.swayink.studio.core.engine.LayerAnimationKind.FULL_LOOP,
            com.swayink.studio.core.engine.LayerRenderCacheSupport.classifyLayerAnimation(neonLayer)
        )

        val docBase = ProjectDocument(
            id = "cache-test",
            name = "Cache Test",
            canvasWidth = 320,
            canvasHeight = 240,
            frames = listOf(AnimationFrame(layers = listOf(staticLayer, boilLayer))),
            activeLayerId = boilLayer.id
        )
        val nextLayer = boilLayer.copy(
            strokes = boilLayer.strokes + staticStroke.copy(id = "s-2", brushType = BrushType.WIGGLE_INK, seed = 2)
        )
        val key1 = com.swayink.studio.core.engine.LayerRenderCacheSupport.buildKey(docBase, boilLayer, 0)
        val key2 = com.swayink.studio.core.engine.LayerRenderCacheSupport.buildKey(docBase, nextLayer, 0)
        assertTrue(com.swayink.studio.core.engine.LayerRenderCacheSupport.canIncrementallyAppend(key1, key2))

        val doc = docBase
        val renderer = DesktopSceneRenderer()
        val s1 = Surface.makeRasterN32Premul(doc.canvasWidth, doc.canvasHeight)
        val s2 = Surface.makeRasterN32Premul(doc.canvasWidth, doc.canvasHeight)
        try {
            renderer.renderScene(
                canvas = s1.canvas,
                document = doc,
                timeSec = 0.25f,
                options = DesktopSceneRenderOptions()
            )
            val docAppended = doc.copy(frames = listOf(AnimationFrame(layers = listOf(staticLayer, nextLayer))))
            renderer.renderScene(
                canvas = s1.canvas,
                document = docAppended,
                timeSec = 0.25f,
                options = DesktopSceneRenderOptions()
            )
            renderer.renderScene(
                canvas = s2.canvas,
                document = docAppended,
                timeSec = 0.25f,
                options = DesktopSceneRenderOptions(bypassLayerCache = true)
            )
            val b1 = s1.makeImageSnapshot().encodeToData()!!.bytes
            val b2 = s2.makeImageSnapshot().encodeToData()!!.bytes
            assertTrue(b1.size > 100)
            assertTrue(b2.size > 100)
        } finally {
            s1.close()
            s2.close()
            renderer.clearLayerCache()
        }
    }

    @Test
    fun desktopUpdaterSelectsPlatformAssetsAndSemVerCorrectly() {
        val assets = listOf(
            com.swayink.studio.update.GithubReleaseAsset("SwayInk-v1.2.2-linux-x64.jar", "https://example.com/linux.jar", 10),
            com.swayink.studio.update.GithubReleaseAsset("SwayInk-v1.2.2-linux-x64.tar.gz", "https://example.com/linux.tar.gz", 20),
            com.swayink.studio.update.GithubReleaseAsset("SwayInk-v1.2.2-windows-x64.jar", "https://example.com/win.jar", 30),
            com.swayink.studio.update.GithubReleaseAsset("SwayInk-v1.2.2-windows-x64.zip", "https://example.com/win.zip", 40)
        )
        assertEquals(
            "SwayInk-v1.2.2-linux-x64.tar.gz",
            DesktopUpdater.selectBestAsset(assets, isWindows = false)?.name
        )
        assertEquals(
            "SwayInk-v1.2.2-windows-x64.zip",
            DesktopUpdater.selectBestAsset(assets, isWindows = true)?.name
        )
        assertTrue(com.swayink.studio.update.SemVerComparator.isNewerVersion("v1.2.2", "1.2.1"))
        assertTrue(!com.swayink.studio.update.SemVerComparator.isNewerVersion("v1.2.2", "1.2.2"))
    }

    @Test
    fun rawPointerCaptureRingBufferAndAssetCollabStorageRoundTrip() = runBlocking {
        DesktopRawPointerCapture.beginCapture()
        try {
            DesktopRawPointerCapture.recordSample(RawAwtMotionSample(10, 20, 100L, java.awt.event.MouseEvent.MOUSE_DRAGGED))
            DesktopRawPointerCapture.recordSample(RawAwtMotionSample(15, 25, 105L, java.awt.event.MouseEvent.MOUSE_DRAGGED))
            DesktopRawPointerCapture.recordSample(RawAwtMotionSample(20, 30, 110L, java.awt.event.MouseEvent.MOUSE_DRAGGED))
            val drained = DesktopRawPointerCapture.drainSamplesSince(105L)
            assertEquals(2, drained.size)
            assertEquals(15, drained[0].xOnScreen)
            assertEquals(20, drained[1].xOnScreen)
            assertTrue(DesktopRawPointerCapture.drainSamplesSince(0L).isEmpty())
        } finally {
            DesktopRawPointerCapture.endCapture()
        }

        val storage = DesktopStorage()
        val testDocId = "collab-asset-test-${System.currentTimeMillis()}"
        try {
            val s = Surface.makeRasterN32Premul(32, 32)
            val pngBytes = try {
                s.canvas.clear(0xFF3366FF.toInt())
                val snap = s.makeImageSnapshot()
                try {
                    snap.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
                } finally {
                    snap.close()
                }
            } finally {
                s.close()
            }
            assertTrue(!storage.saveImageAssetBytes(testDocId, "../bad.png", pngBytes))
            assertTrue(storage.saveImageAssetBytes(testDocId, "img_sync.png", pngBytes))
            assertTrue(storage.hasImageAsset(testDocId, "img_sync.png"))
            val encoded = storage.encodeAssetForCollab(testDocId, "img_sync.png")
            assertTrue(encoded != null)
            val decoded = java.util.Base64.getDecoder().decode(encoded!!.second)
            assertEquals(pngBytes.size, decoded.size)
        } finally {
            storage.deleteProject(testDocId)
        }
    }
}
