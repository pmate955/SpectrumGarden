package hu.ha8mz.usbspectrometer.spectrum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

class CalibrationTest {

    @Test
    fun twoPointFitIsExact() {
        val fit = fitLinear(listOf(CalibrationPoint(1000f, 435.8f), CalibrationPoint(800f, 546.1f)))!!
        assertEquals(-0.5515, fit.slope, 1e-4)
        assertEquals(0.0, fit.rmsError, 1e-9)
    }

    @Test
    fun threePointFitReportsResidual() {
        val fit = fitLinear(
            listOf(CalibrationPoint(0f, 400f), CalibrationPoint(100f, 451f), CalibrationPoint(200f, 500f)),
        )!!
        assertEquals(0.5, fit.slope, 1e-6)
        assertTrue(fit.rmsError > 0.3)
    }

    @Test
    fun fitNeedsTwoDistinctPixels() {
        assertNull(fitLinear(listOf(CalibrationPoint(10f, 400f))))
        assertNull(fitLinear(listOf(CalibrationPoint(10f, 400f), CalibrationPoint(10f, 500f))))
    }

    @Test
    fun displayMappingHonoursFlipAndResolution() {
        // Raw column 1000 = 435.8 nm, raw 800 = 546.1 nm (wavelength grows to the left in raw image).
        val cal = Calibration(listOf(CalibrationPoint(1000f, 435.8f), CalibrationPoint(800f, 546.1f)), 1920)

        // Mirrored display column of raw 1000 is 919.
        assertEquals(435.8f, cal.nmAtDisplay(919f, flip = true, width = 1920), 1e-3f)
        assertEquals(435.8f, cal.nmAtDisplay(1000f, flip = false, width = 1920), 1e-3f)
        assertTrue(cal.displayDispersion(flip = true, width = 1920) > 0f)
        assertTrue(cal.displayDispersion(flip = false, width = 1920) < 0f)

        // Same physical position at half resolution.
        assertEquals(435.8f, cal.nmAtDisplay(500f, flip = false, width = 960), 1e-3f)
    }

    @Test
    fun parabolicOffsetFindsSubPixelCenter() {
        val center = 10.3f
        val values = FloatArray(21) { i -> 100f * exp(-(i - center) * (i - center) / 8f) }
        val offset = parabolicOffset(values, 10)
        assertEquals(0.3f, offset, 0.05f)
    }
}
