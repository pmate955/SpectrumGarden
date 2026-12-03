package hu.ha8mz.spectrumgarden.spectrum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp

class SpectrumProcessorTest {

    private val width = 200
    private val height = 100

    /** Frame with a horizontal band (rows 45..54) whose brightness is given per raw column. */
    private fun bandFrame(columnValue: (Int) -> Int): ByteBuffer {
        val data = ByteArray(width * height)
        for (y in 45..54) for (x in 0 until width) data[y * width + x] = columnValue(x).coerceIn(0, 255).toByte()
        return ByteBuffer.wrap(data)
    }

    private fun gaussian(x: Int, center: Int, sigma: Float, height: Float) =
        (height * exp(-((x - center) * (x - center)) / (2 * sigma * sigma))).toInt()

    private fun processor(flip: Boolean) = SpectrumProcessor().apply {
        flipHorizontal = flip
        roi = Roi(startX = 0f, endX = 1f, centerY = 0.5f, height = 0.06f)
        settings = ProcessingSettings(risingSpeed = 100, fallingSpeed = 100, filter = 0)
    }

    @Test
    fun averagesRowsAndKeepsColumnOrderWithoutFlip() {
        val frame = processor(flip = false).process(bandFrame { it }, width, height)!!
        assertEquals(width, frame.values.size)
        assertEquals(0, frame.firstPixel)
        assertEquals(10f, frame.values[10], 0.01f)
        assertEquals(150f, frame.values[150], 0.01f)
    }

    @Test
    fun flipMirrorsColumns() {
        val frame = processor(flip = true).process(bandFrame { it }, width, height)!!
        // Display column 10 is raw column 189.
        assertEquals(189f, frame.values[10], 0.01f)
    }

    @Test
    fun findsPeakAtCorrectDisplayPosition() {
        val buffer = bandFrame { gaussian(it, center = 150, sigma = 3f, height = 200f) }
        val noFlip = processor(flip = false).process(buffer, width, height)!!
        assertEquals(150, noFlip.peaks.first().position)
        val flipped = processor(flip = true).process(buffer, width, height)!!
        assertEquals(width - 1 - 150, flipped.peaks.first().position)
    }

    @Test
    fun findsMultiplePeaksHighestFirst() {
        val buffer = bandFrame {
            gaussian(it, 50, 3f, 120f) + gaussian(it, 100, 3f, 220f) + gaussian(it, 160, 3f, 80f)
        }
        val peaks = processor(flip = false).process(buffer, width, height)!!.peaks.map { it.position }
        assertEquals(listOf(100, 50, 160), peaks)
    }

    @Test
    fun spatialFilterPreservesFlatSignalAndLowersSharpPeak() {
        val p = processor(flip = false).apply { settings = settings.copy(filter = 50) }
        val flat = p.process(bandFrame { 100 }, width, height)!!
        assertTrue(flat.values.all { abs(it - 100f) < 0.01f })

        p.resetHistory()
        val spike = p.process(bandFrame { if (it == 100) 200 else 0 }, width, height)!!
        assertTrue(spike.values[100] < 100f)
    }

    @Test
    fun risingSpeedSmoothsOverTime() {
        val p = processor(flip = false).apply { settings = settings.copy(risingSpeed = 30) }
        p.process(bandFrame { 0 }, width, height)
        val second = p.process(bandFrame { 200 }, width, height)!!
        assertTrue(second.values[50] in 1f..199f)

        var last = second
        repeat(200) { last = p.process(bandFrame { 200 }, width, height)!! }
        assertEquals(200f, last.values[50], 0.5f)
    }

    @Test
    fun reportsSaturation() {
        val p = processor(flip = false)
        assertFalse(p.process(bandFrame { 200 }, width, height)!!.saturated)
        val clipped = p.process(bandFrame { if (it in 50..59) 255 else 100 }, width, height)!!
        assertTrue(clipped.saturated)
        assertTrue(clipped.clipped[55])
        assertFalse(clipped.clipped[40])
    }

    @Test
    fun brightCenterRowsReachFullScaleBeforeEdgesDo() {
        // ROI rows 47..52: the middle two rows are near clipping, the outer ones much dimmer.
        val data = ByteArray(width * height)
        for (x in 0 until width) {
            for ((y, v) in listOf(47 to 60, 48 to 150, 49 to 245, 50 to 245, 51 to 150, 52 to 60)) {
                data[y * width + x] = v.toByte()
            }
        }
        val frame = processor(flip = false).process(ByteBuffer.wrap(data), width, height)!!
        // A plain mean would give 151.7; the brightest 3 rows give (245 + 245 + 150) / 3.
        assertEquals(213.3f, frame.values[100], 0.1f)
        assertFalse(frame.saturated)
    }

    @Test
    fun singleHotPixelIsNotReportedAsSaturation() {
        val data = ByteArray(width * height)
        for (y in 45..54) for (x in 0 until width) data[y * width + x] = 100
        data[50 * width + 70] = 255.toByte()
        val frame = processor(flip = false).process(ByteBuffer.wrap(data), width, height)!!
        assertFalse(frame.saturated)
    }

    @Test
    fun locateBandFindsBandAndLitColumns() {
        // Light only in raw columns 120..179.
        val buffer = bandFrame { if (it in 120..179) 180 else 0 }

        val roi = assertNotNullAndGet(processor(flip = false).locateBand(buffer, width, height))
        assertEquals(0.5f, roi.centerY, 0.03f)
        assertTrue(roi.startX * width in 110f..120f)
        assertTrue(roi.endX * width in 180f..190f)

        val flipped = assertNotNullAndGet(processor(flip = true).locateBand(buffer, width, height))
        // Raw 120..179 is display 20..79 when mirrored.
        assertTrue(flipped.startX * width in 10f..20f)
        assertTrue(flipped.endX * width in 80f..90f)
    }

    @Test
    fun locateBandReturnsNullForDarkFrame() {
        val dark = ByteBuffer.wrap(ByteArray(width * height))
        assertEquals(null, processor(flip = false).locateBand(dark, width, height))
    }

    private fun assertNotNullAndGet(roi: Roi?): Roi {
        assertNotNull(roi)
        return roi!!
    }

    @Test
    fun peakHoldKeepsTheMaximumPerColumn() {
        val p = processor(flip = false).apply { peakHold = true }
        p.process(bandFrame { if (it < 100) 200 else 50 }, width, height)
        val frame = p.process(bandFrame { if (it < 100) 20 else 150 }, width, height)!!
        assertTrue(frame.peakHold)
        assertEquals(200f, frame.values[10], 0.01f)
        assertEquals(150f, frame.values[150], 0.01f)

        // Switching it off shows the live spectrum again.
        p.peakHold = false
        val live = p.process(bandFrame { if (it < 100) 20 else 150 }, width, height)!!
        assertFalse(live.peakHold)
        assertEquals(20f, live.values[10], 0.01f)
    }

    @Test
    fun resetHistoryRestartsPeakHold() {
        val p = processor(flip = false).apply { peakHold = true }
        p.process(bandFrame { 200 }, width, height)
        p.resetHistory()
        val frame = p.process(bandFrame { 30 }, width, height)!!
        assertEquals(30f, frame.values[10], 0.01f)
    }
}
