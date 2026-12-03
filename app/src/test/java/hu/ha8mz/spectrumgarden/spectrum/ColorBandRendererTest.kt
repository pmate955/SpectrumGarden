package hu.ha8mz.spectrumgarden.spectrum

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class ColorBandRendererTest {

    private val width = 100
    private val height = 50

    /** 400 nm at raw column 0, 1 nm per column (wavelength grows to the right without mirroring). */
    private val calibration = Calibration(listOf(CalibrationPoint(0f, 400f), CalibrationPoint(99f, 499f)), width)

    private fun frame(value: (x: Int, y: Int) -> Int): ByteBuffer {
        val bytes = ByteArray(width * height) { i -> value(i % width, i / width).toByte() }
        return ByteBuffer.wrap(bytes)
    }

    @Test
    fun fullBrightnessGivesWavelengthColor() {
        val renderer = ColorBandRenderer()
        val roi = Roi(startX = 0.2f, endX = 0.6f, centerY = 0.5f, height = 0.1f)
        val (w, h) = renderer.outputSize(roi, width, height)
        val out = IntArray(w * h)
        val first = renderer.render(frame { _, _ -> 255 }, width, height, roi, flip = false, calibration, out)

        assertEquals(20, first)
        assertEquals(40, w)
        // Column i is display column 20 + i, i.e. 420 + i nm.
        assertEquals(wavelengthToColor(420f).toArgb(), out[0])
        assertEquals(wavelengthToColor(450f).toArgb(), out[(h - 1) * w + 30])
    }

    @Test
    fun brightnessScalesColorAndMirroringReadsRawColumns() {
        val renderer = ColorBandRenderer()
        val roi = Roi(startX = 0f, endX = 1f, centerY = 0.5f, height = 0.1f)
        val (w, h) = renderer.outputSize(roi, width, height)
        val out = IntArray(w * h)
        // Only raw column 10 is lit; mirrored it is display column 89.
        renderer.render(frame { x, _ -> if (x == 10) 128 else 0 }, width, height, roi, flip = true, calibration, out)

        assertEquals(0xFF000000.toInt(), out[10])
        val lit = out[89]
        val full = wavelengthToColor(calibration.nmAtDisplay(89f, true, width)).toArgb()
        assertEquals(((full shr 16) and 0xFF) * 128 / 255, (lit shr 16) and 0xFF)
        assertEquals((full and 0xFF) * 128 / 255, lit and 0xFF)
    }

    @Test
    fun gainAndOffsetStretchBrightness() {
        val renderer = ColorBandRenderer()
        val roi = Roi(startX = 0f, endX = 1f, centerY = 0.5f, height = 0.1f)
        val (w, h) = renderer.outputSize(roi, width, height)
        val out = IntArray(w * h)
        // Sensor 70 with a dark level of 10 and a peak of 60: full brightness.
        val offset = FloatArray(w) { 10f }
        renderer.render(frame { _, _ -> 70 }, width, height, roi, flip = false, calibration, out, 255f / 60f, offset)
        assertEquals(wavelengthToColor(450f).toArgb(), out[50])

        // Below the dark level: black, not negative.
        renderer.render(frame { _, _ -> 5 }, width, height, roi, flip = false, calibration, out, 255f / 60f, offset)
        assertEquals(0xFF000000.toInt(), out[50])
    }

    @Test
    fun peakHoldKeepsTheBrightestValuePerPixel() {
        val renderer = ColorBandRenderer()
        val roi = Roi(startX = 0f, endX = 1f, centerY = 0.5f, height = 0.1f)
        val (w, h) = renderer.outputSize(roi, width, height)
        val out = IntArray(w * h)
        val hold = renderer.newHold(roi, width, height)
        renderer.render(frame { x, _ -> if (x == 10) 255 else 0 }, width, height, roi, flip = false, calibration, out, hold = hold)
        renderer.render(frame { x, _ -> if (x == 20) 255 else 0 }, width, height, roi, flip = false, calibration, out, hold = hold)

        assertEquals(wavelengthToColor(410f).toArgb(), out[10])
        assertEquals(wavelengthToColor(420f).toArgb(), out[20])
        assertEquals(0xFF000000.toInt(), out[30])
    }
}
