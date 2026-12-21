package com.swayink.studio.desktop

import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.awt.event.MouseEvent

data class RawAwtMotionSample(
    val xOnScreen: Int,
    val yOnScreen: Int,
    val whenMs: Long,
    val eventId: Int
)

/**
 * Captures uncoalesced AWT mouse/touch motion events BEFORE EventQueue.postEvent
 * triggers Component.coalesceEvents() on slower Linux X11 smartboards.
 */
object DesktopRawPointerCapture {
    private const val MAX_SAMPLES = 512

    private val lock = Any()
    private val buffer = ArrayDeque<RawAwtMotionSample>(128)

    @Volatile
    private var installed = false

    @Volatile
    var captureActive: Boolean = false
        private set

    private class CapturingEventQueue : EventQueue() {
        override fun postEvent(theEvent: AWTEvent) {
            if (captureActive && theEvent is MouseEvent) {
                val id = theEvent.id
                if (id == MouseEvent.MOUSE_DRAGGED || id == MouseEvent.MOUSE_MOVED) {
                    recordSample(
                        RawAwtMotionSample(
                            xOnScreen = theEvent.xOnScreen,
                            yOnScreen = theEvent.yOnScreen,
                            whenMs = theEvent.getWhen(),
                            eventId = id
                        )
                    )
                }
            }
            super.postEvent(theEvent)
        }
    }

    fun install() {
        if (installed) return
        synchronized(lock) {
            if (installed) return
            runCatching {
                val queue = Toolkit.getDefaultToolkit().systemEventQueue
                queue.push(CapturingEventQueue())
                installed = true
            }
        }
    }

    fun beginCapture() {
        synchronized(lock) {
            buffer.clear()
            captureActive = true
        }
    }

    fun endCapture() {
        synchronized(lock) {
            captureActive = false
            buffer.clear()
        }
    }

    fun recordSample(sample: RawAwtMotionSample) {
        synchronized(lock) {
            if (!captureActive) return
            if (buffer.size >= MAX_SAMPLES) {
                buffer.removeFirst()
            }
            buffer.addLast(sample)
        }
    }

    fun drainSamplesSince(minWhenMs: Long): List<RawAwtMotionSample> {
        synchronized(lock) {
            if (buffer.isEmpty()) return emptyList()
            val out = ArrayList<RawAwtMotionSample>(buffer.size)
            while (buffer.isNotEmpty()) {
                val sample = buffer.removeFirst()
                if (sample.whenMs >= minWhenMs) {
                    out.add(sample)
                }
            }
            return out
        }
    }
}
