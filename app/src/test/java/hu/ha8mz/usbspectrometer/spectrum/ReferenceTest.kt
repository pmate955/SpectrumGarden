package hu.ha8mz.usbspectrometer.spectrum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class ReferenceTest {

    private val width = 100
    private val height = 50

    private fun frame(value: (Int) -> Int): ByteBuffer {
        val data = ByteArray(width * height)
        for (y in 20..29) for (x in 0 until width) data[y * width + x] = value(x).coerceIn(0, 255).toByte()
        return ByteBuffer.wrap(data)
    }

    private fun processor() = SpectrumProcessor().apply {
        flipHorizontal = false
        roi = Roi(startX = 0f, endX = 1f, centerY = 0.5f, height = 0.2f)
        settings = ProcessingSettings(risingSpeed = 100, fallingSpeed = 100, filter = 0)
    }

    @Test
    fun darkFrameIsSubtracted() {
        val p = processor()
        p.process(frame { 20 }, width, height)
        p.dark = p.captureCurrent(exposure = 100)
        val result = p.process(frame { 120 }, width, height)!!
        assertTrue(result.darkApplied)
        assertEquals(100f, result.values[50], 0.01f)
    }

    @Test
    fun transmissionAndAbsorbanceUseDarkSubtractedReference() {
        val p = processor()
        p.process(frame { 10 }, width, height)
        p.dark = p.captureCurrent(null)
        p.process(frame { 210 }, width, height)
        p.reference = p.captureCurrent(null)

        p.displayMode = DisplayMode.Transmission
        // Sample: half the reference signal above dark -> 50 %.
        val t = p.process(frame { 110 }, width, height)!!
        assertEquals(DisplayMode.Transmission, t.mode)
        assertEquals(0.5f, t.values[30], 0.001f)
        assertNotNull(t.reference)

        p.displayMode = DisplayMode.Absorbance
        val a = p.process(frame { 30 }, width, height)!!
        assertEquals(1f, a.values[30], 0.001f) // T = 20 / 200 = 0.1
    }

    @Test
    fun darkReferenceRegionIsUndefined() {
        val p = processor().apply { displayMode = DisplayMode.Transmission }
        p.process(frame { if (it < 50) 0 else 200 }, width, height)
        p.reference = p.captureCurrent(null)
        val t = p.process(frame { 100 }, width, height)!!
        assertTrue(t.values[10].isNaN())
        assertEquals(0.5f, t.values[70], 0.001f)
    }

    @Test
    fun referenceIsIgnoredAfterRoiChange() {
        val p = processor().apply { displayMode = DisplayMode.Transmission }
        p.process(frame { 200 }, width, height)
        p.reference = p.captureCurrent(null)
        p.roi = p.roi.copy(startX = 0.1f)
        val result = p.process(frame { 100 }, width, height)!!
        assertEquals(DisplayMode.Intensity, result.mode)
        assertNull(result.reference)
        assertFalse(result.darkApplied)
    }

    @Test
    fun transmissionFindsDipsAsPeaks() {
        val p = processor().apply { displayMode = DisplayMode.Transmission }
        p.process(frame { 200 }, width, height)
        p.reference = p.captureCurrent(null)
        val result = p.process(frame { if (it in 58..62) 40 else 200 }, width, height)!!
        assertEquals(60, result.peaks.first().position)
    }

    @Test
    fun scalesMatchModes() {
        assertEquals(255f, yScaleFor(DisplayMode.Intensity, null, autoScale = false).max)
        assertEquals("100 %", yScaleFor(DisplayMode.Intensity, null, false).ticks.last().second)
        assertEquals(1.25f, yScaleFor(DisplayMode.Transmission, floatArrayOf(0.5f, Float.NaN), false).max)
        assertTrue(yScaleFor(DisplayMode.Absorbance, floatArrayOf(2.5f), false).max >= 2.5f)
    }
}
