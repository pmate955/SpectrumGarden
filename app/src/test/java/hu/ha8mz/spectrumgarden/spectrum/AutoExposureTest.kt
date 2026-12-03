package hu.ha8mz.spectrumgarden.spectrum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoExposureTest {

    private fun ae() = AutoExposure(settleFrames = 0)

    @Test
    fun scalesTowardSixtyPercent() {
        // Peak at 76.5 (30 %) -> double the exposure.
        assertEquals(200, ae().update(76.5f, false, 100, 1, 5000))
    }

    @Test
    fun keepsExposureNearTarget() {
        assertNull(ae().update(150f, false, 100, 1, 5000))
    }

    @Test
    fun halvesWhenClipping() {
        assertEquals(50, ae().update(255f, true, 100, 1, 5000))
    }

    @Test
    fun limitsStepAndRange() {
        assertEquals(400, ae().update(5f, false, 100, 1, 5000))
        assertEquals(5000, ae().update(5f, false, 4000, 1, 5000))
        assertNull(ae().update(5f, false, 5000, 1, 5000))
    }

    @Test
    fun waitsForTheCameraAfterAChange() {
        val ae = AutoExposure(settleFrames = 2)
        assertEquals(200, ae.update(76.5f, false, 100, 1, 5000))
        assertNull(ae.update(76.5f, false, 200, 1, 5000))
        assertNull(ae.update(76.5f, false, 200, 1, 5000))
        assertEquals(400, ae.update(76.5f, false, 200, 1, 5000))
    }
}
