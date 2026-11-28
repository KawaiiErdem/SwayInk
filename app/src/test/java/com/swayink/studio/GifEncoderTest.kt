package com.swayink.studio

import com.swayink.studio.export.GifEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GifEncoderTest {

    @Test
    fun encodesValidGif89aHeaderNetscapeLoopAndTrailer() {
        val width = 48
        val height = 48
        val encoder = GifEncoder(width = width, height = height, transparentEnabled = true, loopForever = true)
        encoder.writeHeader()

        // Generate 2 multi-color frames with transparent regions and >512 unique patterns to exercise LZW bit expansion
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
        val header = String(bytes, 0, 6, Charsets.US_ASCII)
        assertEquals("GIF89a", header)

        val ascii = String(bytes, Charsets.ISO_8859_1)
        assertTrue("Missing NETSCAPE2.0 loop block", ascii.contains("NETSCAPE2.0"))

        // Verify Graphic Control Extension transparent flag (0x21 0xF9 0x04)
        var gceCount = 0
        for (i in 0 until bytes.size - 4) {
            if (bytes[i] == 0x21.toByte() && bytes[i + 1] == 0xF9.toByte() && bytes[i + 2] == 0x04.toByte()) {
                gceCount++
                assertTrue("Expected transparency bit set", (bytes[i + 3].toInt() and 0x01) == 1)
            }
        }
        assertEquals("Expected 2 GCE blocks for 2 frames", 2, gceCount)

        // Verify GIF Trailer byte 0x3B
        assertEquals(0x3B.toByte(), bytes.last())
    }
}
