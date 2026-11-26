package hu.ha8mz.usbspectrometer.spectrum

import android.os.SystemClock
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Frame rate and brightest-pixel level of the incoming frames, used to set the exposure
 * (the peak should stay below saturation).
 */
class FrameStats {
    private val frameCount = AtomicInteger()
    @Volatile private var peak = 0
    private var lastSnapshot = SystemClock.elapsedRealtime()

    /** Called on the camera thread with an NV21 frame; samples every 4th pixel of the luma plane. */
    fun onFrame(nv21: ByteBuffer, width: Int, height: Int) {
        frameCount.incrementAndGet()
        if (width <= 0 || height <= 0) return
        val limit = minOf(nv21.limit(), width * height)
        var max = 0
        var y = 0
        while (y < height) {
            val row = y * width
            var x = 0
            while (x < width) {
                val i = row + x
                if (i >= limit) break
                val v = nv21.get(i).toInt() and 0xFF
                if (v > max) max = v
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        peak = max
    }

    /** Frames per second since the previous call, and the latest peak level (0..1). */
    fun snapshot(): Snapshot {
        val now = SystemClock.elapsedRealtime()
        val elapsed = (now - lastSnapshot).coerceAtLeast(1)
        lastSnapshot = now
        return Snapshot(frameCount.getAndSet(0) * 1000f / elapsed, peak / 255f)
    }

    fun reset() {
        frameCount.set(0)
        peak = 0
        lastSnapshot = SystemClock.elapsedRealtime()
    }

    data class Snapshot(val fps: Float, val peakLevel: Float)

    private companion object {
        const val SAMPLE_STEP = 4
    }
}
