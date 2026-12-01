package com.swayink.studio.export

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Pure Kotlin GIF89a animated encoder with per-frame adaptive 256-color palette quantization,
 * transparency support, primitive buffered streaming, and compliant LZW compression.
 */
class GifEncoder(
    private val width: Int,
    private val height: Int,
    private val transparentEnabled: Boolean,
    private val loopForever: Boolean = true,
    private val streamTarget: OutputStream? = null
) {
    private val internalStream: ByteArrayOutputStream? = if (streamTarget == null) ByteArrayOutputStream(65536) else null
    private val sink: OutputStream = streamTarget ?: internalStream!!
    private val writeBuf = ByteArray(16384)
    private var writePos = 0

    private var headerWritten = false
    private var finished = false

    private val counts = IntArray(32768)
    private val sumR = LongArray(32768)
    private val sumG = LongArray(32768)
    private val sumB = LongArray(32768)
    private val lut = IntArray(32768)
    private val indexed = ByteArray(width * height)
    private val palette = IntArray(256)
    private val palR = IntArray(256)
    private val palG = IntArray(256)
    private val palB = IntArray(256)
    private val hTab = IntArray(5003)
    private val codeTab = IntArray(5003)

    fun writeHeader() {
        if (headerWritten) return
        headerWritten = true

        writeAscii("GIF89a")
        writeShortLE(width)
        writeShortLE(height)
        writeByte(0x70)
        writeByte(0)
        writeByte(0)

        if (loopForever) {
            writeByte(0x21)
            writeByte(0xFF)
            writeByte(11)
            writeAscii("NETSCAPE2.0")
            writeByte(3)
            writeByte(1)
            writeShortLE(0)
            writeByte(0)
        }
    }

    fun addFrame(argbPixels: IntArray, delayMs: Int) {
        if (!headerWritten) writeHeader()
        require(argbPixels.size == width * height) {
            "Expected ${width * height} pixels, got ${argbPixels.size}"
        }

        val activeKeys = buildLocalPaletteAndKeys(argbPixels)
        buildOccupiedKeysLut(activeKeys)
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

        val delayCs = (delayMs / 10f).roundToInt().coerceIn(2, 65535)
        val disposal = if (transparentEnabled) 2 else 1
        val gcePacked = (disposal shl 2) or (if (transparentEnabled) 1 else 0)
        writeByte(0x21)
        writeByte(0xF9)
        writeByte(4)
        writeByte(gcePacked)
        writeShortLE(delayCs)
        writeByte(if (transparentEnabled) transparentIdx else 0)
        writeByte(0)

        writeByte(0x2C)
        writeShortLE(0)
        writeShortLE(0)
        writeShortLE(width)
        writeShortLE(height)
        writeByte(0x87)

        for (i in 0 until 256) {
            val c = palette[i]
            writeByte((c ushr 16) and 0xFF)
            writeByte((c ushr 8) and 0xFF)
            writeByte(c and 0xFF)
        }

        encodeLzw(indexed)
    }

    fun finish() {
        if (!headerWritten) writeHeader()
        if (!finished) {
            finished = true
            writeByte(0x3B)
        }
        flushWriteBuffer()
        sink.flush()
    }

    fun finish(target: OutputStream) {
        finish()
        val mem = internalStream
        if (mem != null && target !== mem) {
            mem.writeTo(target)
            target.flush()
        }
    }

    fun toByteArray(): ByteArray {
        finish()
        val mem = internalStream
            ?: throw IllegalStateException("toByteArray() is unavailable when streaming directly to an OutputStream")
        return mem.toByteArray()
    }

    private fun buildLocalPaletteAndKeys(pixels: IntArray): List<Int> {
        val maxColors = if (transparentEnabled) 255 else 256
        counts.fill(0)
        sumR.fill(0L)
        sumG.fill(0L)
        sumB.fill(0L)

        for (px in pixels) {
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
        }

        val activeKeys = ArrayList<Int>(512)
        for (k in 0 until 32768) {
            if (counts[k] > 0) activeKeys.add(k)
        }
        activeKeys.sortByDescending { counts[it] }

        palette.fill(0)
        val fillCount = minOf(activeKeys.size, maxColors)
        for (idx in 0 until fillCount) {
            val k = activeKeys[idx]
            val c = counts[k]
            val r = (sumR[k] / c).toInt().coerceIn(0, 255)
            val g = (sumG[k] / c).toInt().coerceIn(0, 255)
            val b = (sumB[k] / c).toInt().coerceIn(0, 255)
            palette[idx] = (r shl 16) or (g shl 8) or b
        }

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
        return activeKeys
    }

    private fun buildOccupiedKeysLut(activeKeys: List<Int>) {
        val searchLimit = if (transparentEnabled) 255 else 256
        val directCount = minOf(activeKeys.size, searchLimit)
        for (idx in 0 until directCount) {
            lut[activeKeys[idx]] = idx
        }
        if (activeKeys.size <= searchLimit) return

        for (i in 0 until searchLimit) {
            val c = palette[i]
            palR[i] = (c ushr 16) and 0xFF
            palG[i] = (c ushr 8) and 0xFF
            palB[i] = c and 0xFF
        }

        for (kIdx in searchLimit until activeKeys.size) {
            val key = activeKeys[kIdx]
            val c = counts[key]
            val r = (sumR[key] / c).toInt().coerceIn(0, 255)
            val g = (sumG[key] / c).toInt().coerceIn(0, 255)
            val b = (sumB[key] / c).toInt().coerceIn(0, 255)
            var bestIdx = 0
            var bestDist = Int.MAX_VALUE
            for (i in 0 until searchLimit) {
                val dr = r - palR[i]
                val dg = g - palG[i]
                val db = b - palB[i]
                val dist = dr * dr + dg * dg + db * db
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = i
                    if (dist == 0) break
                }
            }
            lut[key] = bestIdx
        }
    }

    private fun encodeLzw(indexed: ByteArray) {
        val minCodeSize = 8
        val clearCode = 256
        val eoiCode = 257
        writeByte(minCodeSize)

        val hashSize = hTab.size
        hTab.fill(-1)

        var nextCode = 258
        var codeBits = 9
        var bitBuf = 0
        var bitCount = 0

        val subBlock = ByteArray(255)
        var subLen = 0

        fun flushSubBlock() {
            if (subLen > 0) {
                writeByte(subLen)
                writeBytes(subBlock, subLen)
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
            if (bitCount > 0) {
                subBlock[subLen++] = (bitBuf and 0xFF).toByte()
                if (subLen == 255) flushSubBlock()
            }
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
                    if (nextCode >= (1 shl codeBits) && codeBits < 12) {
                        codeBits++
                    }
                    hTab[slot] = key
                    codeTab[slot] = nextCode++
                } else {
                    emitCode(clearCode)
                    resetTable()
                }
            }
        }

        emitCode(ent)
        if (nextCode >= (1 shl codeBits) && codeBits < 12) {
            codeBits++
        }
        emitCode(eoiCode)

        if (bitCount > 0) {
            subBlock[subLen++] = (bitBuf and 0xFF).toByte()
            if (subLen == 255) flushSubBlock()
        }
        flushSubBlock()
        writeByte(0)
    }

    private fun writeByte(value: Int) {
        if (writePos >= writeBuf.size) {
            flushWriteBuffer()
        }
        writeBuf[writePos++] = (value and 0xFF).toByte()
    }

    private fun writeBytes(src: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            if (writePos >= writeBuf.size) {
                flushWriteBuffer()
            }
            val space = writeBuf.size - writePos
            val copy = minOf(space, length - offset)
            System.arraycopy(src, offset, writeBuf, writePos, copy)
            writePos += copy
            offset += copy
        }
    }

    private fun flushWriteBuffer() {
        if (writePos > 0) {
            sink.write(writeBuf, 0, writePos)
            writePos = 0
        }
    }

    private fun writeShortLE(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value ushr 8) and 0xFF)
    }

    private fun writeAscii(text: String) {
        for (ch in text) writeByte(ch.code)
    }
}
