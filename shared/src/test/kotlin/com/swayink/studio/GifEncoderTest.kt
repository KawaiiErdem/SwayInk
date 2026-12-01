package com.swayink.studio

import com.swayink.studio.export.ExportConfig
import com.swayink.studio.export.ExportFormat
import com.swayink.studio.export.GifEncoder
import com.swayink.studio.export.resolveExportDimensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs

class GifEncoderTest {

    @Test
    fun encodesValidGif89aHeaderNetscapeLoopAndDecodesTransparentFramesCleanly() {
        val width = 48
        val height = 48
        val encoder = GifEncoder(width = width, height = height, transparentEnabled = true, loopForever = true)
        encoder.writeHeader()

        // Generate 2 multi-color frames with transparent regions and >512 unique LZW codes
        val frame1 = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if (x < 6 && y < 6) {
                0x00000000
            } else {
                val r = (x * 5) and 0xFF
                val g = (y * 5) and 0xFF
                val b = ((x + y) * 3) and 0xFF
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val frame2 = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if (x > width - 6 && y > height - 6) {
                0x00000000
            } else {
                val r = ((width - x) * 5) and 0xFF
                val g = (y * 5) and 0xFF
                val b = (x * 4) and 0xFF
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        encoder.addFrame(frame1, delayMs = 80)
        encoder.addFrame(frame2, delayMs = 80)
        val bytes = encoder.toByteArray()

        assertTrue("GIF output too short", bytes.size > 600)
        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        assertTrue("Missing NETSCAPE2.0 loop block", String(bytes, Charsets.ISO_8859_1).contains("NETSCAPE2.0"))

        var gceCount = 0
        for (i in 0 until bytes.size - 4) {
            if (bytes[i] == 0x21.toByte() && bytes[i + 1] == 0xF9.toByte() && bytes[i + 2] == 0x04.toByte()) {
                gceCount++
                assertTrue("Expected transparency bit set", (bytes[i + 3].toInt() and 0x01) == 1)
            }
        }
        assertEquals("Expected 2 GCE blocks for 2 frames", 2, gceCount)
        assertEquals(0x3B.toByte(), bytes.last())

        // Real decode verification with JDK GIF ImageReader
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
            assertEquals(2, reader.getNumImages(true))

            val decoded1 = reader.read(0)
            assertEquals(width, decoded1.width)
            assertEquals(height, decoded1.height)
            val transArgb = decoded1.getRGB(2, 2)
            assertEquals(0, (transArgb ushr 24) and 0xFF)
            val opaque1 = decoded1.getRGB(30, 20)
            assertTrue("Expected opaque alpha", ((opaque1 ushr 24) and 0xFF) > 200)
            assertChannelClose(150, (opaque1 ushr 16) and 0xFF, 28)
            assertChannelClose(100, (opaque1 ushr 8) and 0xFF, 28)
            assertChannelClose(150, opaque1 and 0xFF, 28)

            val decoded2 = reader.read(1)
            assertEquals(width, decoded2.width)
            assertEquals(height, decoded2.height)
            val trans2Argb = decoded2.getRGB(width - 2, height - 2)
            assertEquals(0, (trans2Argb ushr 24) and 0xFF)
        } finally {
            reader.dispose()
        }
    }

    @Test
    fun streamsHighEntropyGifCrossing4096LzwClearCodeBoundaryAndDecodesCleanly() {
        val width = 160
        val height = 120
        val out = ByteArrayOutputStream()
        val encoder = GifEncoder(
            width = width,
            height = height,
            transparentEnabled = false,
            loopForever = true,
            streamTarget = out
        )
        encoder.writeHeader()

        for (f in 0 until 3) {
            val pixels = IntArray(width * height) { idx ->
                val x = idx % width
                val y = idx / width
                when {
                    x < 30 && y < 30 -> 0xFFE85A34.toInt()
                    x > width - 30 && y > height - 30 -> 0xFF3E7CB1.toInt()
                    else -> {
                        val hash = (x * 73856093 xor y * 19349663 xor (f + 1) * 83492791)
                        val r = ((x * 2 + (hash and 0x3F)) % 256)
                        val g = ((y * 2 + ((hash ushr 8) and 0x3F)) % 256)
                        val b = (((x + y + f * 37) + ((hash ushr 16) and 0x3F)) % 256)
                        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            encoder.addFrame(pixels, delayMs = 67)
        }
        encoder.finish()

        val bytes = out.toByteArray()
        assertEquals(0x3B.toByte(), bytes.last())

        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
            assertEquals(3, reader.getNumImages(true))
            for (f in 0 until 3) {
                val img = reader.read(f)
                assertEquals(width, img.width)
                assertEquals(height, img.height)

                val c1 = img.getRGB(10, 10)
                assertChannelClose(0xE8, (c1 ushr 16) and 0xFF, 24)
                assertChannelClose(0x5A, (c1 ushr 8) and 0xFF, 24)
                assertChannelClose(0x34, c1 and 0xFF, 24)

                val c2 = img.getRGB(width - 10, height - 10)
                assertChannelClose(0x3E, (c2 ushr 16) and 0xFF, 24)
                assertChannelClose(0x7C, (c2 ushr 8) and 0xFF, 24)
                assertChannelClose(0xB1, c2 and 0xFF, 24)
            }
        } finally {
            reader.dispose()
        }
    }

    @Test
    fun resolveExportDimensionsCapsGifWhilePreservingAspect() {
        val (w, h) = resolveExportDimensions(
            canvasWidth = 1920,
            canvasHeight = 1200,
            config = ExportConfig(format = ExportFormat.GIF, scalePercent = 100)
        )
        assertEquals(1280, w)
        assertEquals(800, h)
    }

    private fun assertChannelClose(expected: Int, actual: Int, tolerance: Int) {
        val diff = abs(expected - actual)
        assertTrue("Expected $expected +/- $tolerance, got $actual", diff <= tolerance)
    }
}
