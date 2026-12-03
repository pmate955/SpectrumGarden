package hu.ha8mz.spectrumgarden.spectrum

import org.junit.Assert.assertEquals
import org.junit.Test

class YScaleZoomTest {

    @Test
    fun manualZoomLowersTheTopOfTheAxis() {
        val scale = yScaleFor(DisplayMode.Intensity, floatArrayOf(10f), autoScale = false, yZoom = 10f)
        assertEquals(25.5f, scale.max, 1e-4f)
        // 10 % of full scale, in 2 % steps.
        assertEquals(listOf("0 %", "2 %", "4 %", "6 %", "8 %", "10 %"), scale.ticks.map { it.second })
    }

    @Test
    fun autoScaleIgnoresManualZoom() {
        val scale = yScaleFor(DisplayMode.Intensity, floatArrayOf(100f), autoScale = true, yZoom = 10f)
        assertEquals(110f, scale.max, 1e-3f)
    }

    @Test
    fun fractionalPercentTicksStayRound() {
        val scale = yScaleFor(DisplayMode.Intensity, null, autoScale = false, yZoom = 50f)
        assertEquals("1 %", scale.ticks.first { it.first > 2.5f && it.first < 2.6f }.second)
    }
}
