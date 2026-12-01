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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
