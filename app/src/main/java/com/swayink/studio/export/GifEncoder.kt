package com.swayink.studio.export

import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Pure Kotlin GIF89a animated encoder with per-frame adaptive 256-color palette quantization,
 * transparency support, and full LZW compression.
 */
class GifEncoder(
    private val width: Int,
    private val height: Int,
    private val transparentEnabled: Boolean,
    private val loopForever: Boolean = true
) {
    private val outBytes = ArrayList<Byte>(65536)
    private var headerWritten = false
    private var finished = false

    fun writeHeader() {
        if (headerWritten) return
        headerWritten = true

        // Signature + Version: GIF89a
        writeAscii("GIF89a")

        // Logical Screen Descriptor (no global color table; each frame brings an optimal local table)
        writeShortLE(width)
        writeShortLE(height)
        writeByte(0x70) // 8-bit color resolution, no global color table
        writeByte(0)    // background color index
        writeByte(0)    // pixel aspect ratio

        if (loopForever) {
            // Netscape 2.0 Application Extension for infinite looping
            writeByte(0x21)
            writeByte(0xFF)
            writeByte(11)
            writeAscii("NETSCAPE2.0")
            writeByte(3)
            writeByte(1)
            writeShortLE(0) // 0 = loop indefinitely
            writeByte(0)
        }
    }

    fun addFrame(argbPixels: IntArray, delayMs: Int) {
        if (!headerWritten) writeHeader()
        require(argbPixels.size == width * height) {
            "Expected ${width * height} pixels, got ${argbPixels.size}"
        }

        val palette = buildLocalPalette(argbPixels)
        val lut = buildRgb555Lut(palette)
        val indexed = ByteArray(argbPixels.size)
        val transparentIdx = 255

        for (i in argbPixels.indices) {
            val px = argbPixels[i]
            val a = (px ushr 24) and 0xFF
            if (transparentEnabled && a < 128) {
                indexed[i] = transparentIdx.toByte()
            } else {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
                indexed[i] = lut[key].toByte()
            }
        }

        // Graphic Control Extension
        val delayCs = (delayMs / 10f).roundToInt().coerceIn(2, 65535)
        val gcePacked = (2 shl 2) or (if (transparentEnabled) 1 else 0) // disposal = 2 (restore bg)
        writeByte(0x21)
        writeByte(0xF9)
        writeByte(4)
        writeByte(gcePacked)
        writeShortLE(delayCs)
        writeByte(if (transparentEnabled) transparentIdx else 0)
        writeByte(0)

        // Image Descriptor with 256-color Local Color Table
        writeByte(0x2C)
        writeShortLE(0)
        writeShortLE(0)
        writeShortLE(width)
        writeShortLE(height)
        writeByte(0x87) // Local Color Table flag = 1, size = 2^(7+1) = 256

        for (i in 0 until 256) {
            val c = palette[i]
            writeByte((c ushr 16) and 0xFF)
            writeByte((c ushr 8) and 0xFF)
            writeByte(c and 0xFF)
        }

        // LZW Image Data
        encodeLzw(indexed)
    }

    fun finish(target: OutputStream) {
        if (!headerWritten) writeHeader()
        if (!finished) {
            finished = true
            writeByte(0x3B) // GIF Trailer
        }
        val array = ByteArray(outBytes.size)
        for (i in outBytes.indices) {
            array[i] = outBytes[i]
        }
        target.write(array)
        target.flush()
    }

    fun toByteArray(): ByteArray {
        if (!headerWritten) writeHeader()
        if (!finished) {
            finished = true
            writeByte(0x3B)
        }
        return ByteArray(outBytes.size) { outBytes[it] }
    }

    private fun buildLocalPalette(pixels: IntArray): IntArray {
        val maxColors = if (transparentEnabled) 255 else 256
        val counts = IntArray(32768)
        val sumR = LongArray(32768)
        val sumG = LongArray(32768)
        val sumB = LongArray(32768)

        val step = if (pixels.size > 300_000) 2 else 1
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (!transparentEnabled || a >= 128) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
                counts[key]++
                sumR[key] += r.toLong()
                sumG[key] += g.toLong()
                sumB[key] += b.toLong()
            }
            i += step
        }

        // Collect occupied bins sorted by frequency descending
        val activeKeys = ArrayList<Int>(512)
        for (k in 0 until 32768) {
            if (counts[k] > 0) activeKeys.add(k)
        }
        activeKeys.sortByDescending { counts[it] }

        val palette = IntArray(256)
        val fillCount = minOf(activeKeys.size, maxColors)
        for (idx in 0 until fillCount) {
            val k = activeKeys[idx]
            val c = counts[k]
            val r = (sumR[k] / c).toInt().coerceIn(0, 255)
            val g = (sumG[k] / c).toInt().coerceIn(0, 255)
            val b = (sumB[k] / c).toInt().coerceIn(0, 255)
            palette[idx] = (r shl 16) or (g shl 8) or b
        }

        // Pad remaining entries with a uniform 6x6x6 web/studio ramp if needed
        var padIdx = fillCount
        if (padIdx < maxColors) {
            outer@ for (ri in 0..5) {
                for (gi in 0..5) {
                    for (bi in 0..5) {
                        if (padIdx >= maxColors) break@outer
                        palette[padIdx++] = ((ri * 51) shl 16) or ((gi * 51) shl 8) or (bi * 51)
                    }
                }
            }
            while (padIdx < maxColors) {
                palette[padIdx++] = 0
            }
        }
        return palette
    }

    private fun buildRgb555Lut(palette: IntArray): IntArray {
        val searchLimit = if (transparentEnabled) 255 else 256
        val pr = IntArray(searchLimit)
        val pg = IntArray(searchLimit)
        val pb = IntArray(searchLimit)
        for (i in 0 until searchLimit) {
            val c = palette[i]
            pr[i] = (c ushr 16) and 0xFF
            pg[i] = (c ushr 8) and 0xFF
            pb[i] = c and 0xFF
        }

        val lut = IntArray(32768)
        for (r5 in 0 until 32) {
            val r = (r5 shl 3) or (r5 ushr 2)
            for (g5 in 0 until 32) {
                val g = (g5 shl 3) or (g5 ushr 2)
                for (b5 in 0 until 32) {
                    val b = (b5 shl 3) or (b5 ushr 2)
                    var bestIdx = 0
                    var bestDist = Int.MAX_VALUE
                    for (i in 0 until searchLimit) {
                        val dr = r - pr[i]
                        val dg = g - pg[i]
                        val db = b - pb[i]
                        val dist = dr * dr + dg * dg + db * db
                        if (dist < bestDist) {
                            bestDist = dist
                            bestIdx = i
                            if (dist == 0) break
                        }
                    }
                    lut[(r5 shl 10) or (g5 shl 5) or b5] = bestIdx
                }
            }
        }
        return lut
    }

    private fun encodeLzw(indexed: ByteArray) {
        val minCodeSize = 8
        val clearCode = 256
        val eoiCode = 257
        writeByte(minCodeSize)

        val hashSize = 5003
        val hTab = IntArray(hashSize) { -1 }
        val codeTab = IntArray(hashSize)

        var nextCode = 258
        var codeBits = 9
        var bitBuf = 0
        var bitCount = 0

        val subBlock = ByteArray(255)
        var subLen = 0

        fun flushSubBlock() {
            if (subLen > 0) {
                writeByte(subLen)
                for (k in 0 until subLen) writeByte(subBlock[k].toInt() and 0xFF)
                subLen = 0
            }
        }

        fun emitCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeBits
            while (bitCount >= 8) {
                subBlock[subLen++] = (bitBuf and 0xFF).toByte()
                if (subLen == 255) flushSubBlock()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        fun resetTable() {
            hTab.fill(-1)
            nextCode = 258
            codeBits = 9
        }

        emitCode(clearCode)
        if (indexed.isEmpty()) {
            emitCode(eoiCode)
            flushSubBlock()
            writeByte(0)
            return
        }
        var ent = indexed[0].toInt() and 0xFF

        for (i in 1 until indexed.size) {
            val c = indexed[i].toInt() and 0xFF
            val key = (c shl 12) or ent
            var slot = ((c shl 4) xor ent) % hashSize
            if (slot < 0) slot += hashSize
            val disp = if (slot == 0) 1 else hashSize - slot

            var found = false
            while (hTab[slot] != -1) {
                if (hTab[slot] == key) {
                    ent = codeTab[slot]
                    found = true
                    break
                }
                slot -= disp
                if (slot < 0) slot += hashSize
            }

            if (!found) {
                emitCode(ent)
                ent = c
                if (nextCode < 4096) {
                    hTab[slot] = key
                    codeTab[slot] = nextCode++
                    if (nextCode >= (1 shl codeBits) && codeBits < 12) {
                        codeBits++
                    }
                } else {
                    emitCode(clearCode)
                    resetTable()
                }
            }
        }

        emitCode(ent)
        emitCode(eoiCode)

        if (bitCount > 0) {
            subBlock[subLen++] = (bitBuf and 0xFF).toByte()
            if (subLen == 255) flushSubBlock()
        }
        flushSubBlock()
        writeByte(0) // Block Terminator
    }

    private fun writeByte(value: Int) {
        outBytes.add((value and 0xFF).toByte())
    }

    private fun writeShortLE(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value ushr 8) and 0xFF)
    }

    private fun writeAscii(text: String) {
        for (ch in text) writeByte(ch.code)
    }
}
