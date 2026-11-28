package com.swayink.studio.export

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/**
 * Hardware-accelerated H.264 MP4 encoder using Android MediaCodec + MediaMuxer.
 */
class Mp4VideoEncoder(
    outputFile: File,
    requestedWidth: Int,
    requestedHeight: Int,
    private val fps: Int
) {
    val width: Int = (((requestedWidth.coerceAtLeast(64) + 15) / 16) * 16)
    val height: Int = (((requestedHeight.coerceAtLeast(64) + 15) / 16) * 16)

    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex = -1
    private var muxerStarted = false
    private var frameIndex = 0L
    private var pixelBuffer = IntArray(width * height)

    init {
        val bitRate = (width * height * fps * 0.14f).toInt().coerceIn(2_000_000, 18_000_000)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps.coerceIn(8, 60))
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    fun encodeFrame(bitmap: Bitmap) {
        val source = if (bitmap.width == width && bitmap.height == height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        }
        try {
            source.getPixels(pixelBuffer, 0, width, 0, 0, width, height)
            val inputIdx = codec.dequeueInputBuffer(15_000L)
            if (inputIdx >= 0) {
                val image = codec.getInputImage(inputIdx)
                if (image != null) {
                    fillYuv420Image(image.planes, pixelBuffer)
                    image.close()
                    val ptsUs = frameIndex * 1_000_000L / fps.coerceAtLeast(1)
                    codec.queueInputBuffer(inputIdx, 0, width * height * 3 / 2, ptsUs, 0)
                    frameIndex++
                } else {
                    val ptsUs = frameIndex * 1_000_000L / fps.coerceAtLeast(1)
                    codec.queueInputBuffer(inputIdx, 0, 0, ptsUs, 0)
                    frameIndex++
                }
            }
            drainEncoder(endOfStream = false)
        } finally {
            if (source !== bitmap) {
                source.recycle()
            }
        }
    }

    fun finishAndRelease() {
        try {
            val inputIdx = codec.dequeueInputBuffer(15_000L)
            if (inputIdx >= 0) {
                val ptsUs = frameIndex * 1_000_000L / fps.coerceAtLeast(1)
                codec.queueInputBuffer(inputIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainEncoder(endOfStream = true)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val timeoutUs = if (endOfStream) 15_000L else 5_000L
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }

                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }

                outIdx >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outIdx)
                    if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun fillYuv420Image(planes: Array<android.media.Image.Plane>, argb: IntArray) {
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (row in 0 until height) {
            val rowOffset = row * width
            val yBase = row * yRowStride
            val uvRow = row ushr 1
            val uBase = uvRow * uRowStride
            val vBase = uvRow * vRowStride

            for (col in 0 until width) {
                val px = argb[rowOffset + col]
                val a = (px ushr 24) and 0xFF
                var r = (px ushr 16) and 0xFF
                var g = (px ushr 8) and 0xFF
                var b = px and 0xFF
                // Composite any remaining transparency over clean studio white if encoded to video
                if (a < 255) {
                    val invA = 255 - a
                    r = (r * a + 247 * invA) / 255
                    g = (g * a + 244 * invA) / 255
                    b = (b * a + 238 * invA) / 255
                }

                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(16, 235)
                yBuf.put(yBase + col * yPixelStride, yVal.toByte())

                if ((row and 1) == 0 && (col and 1) == 0) {
                    val uvCol = col ushr 1
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(16, 240)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(16, 240)
                    uBuf.put(uBase + uvCol * uPixelStride, uVal.toByte())
                    vBuf.put(vBase + uvCol * vPixelStride, vVal.toByte())
                }
            }
        }
    }
}
