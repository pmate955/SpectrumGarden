package hu.ha8mz.spectrumgarden.spectrum

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Software auto exposure: sets the exposure so that the highest point of the spectrum sits at
 * [target] of the 0..255 range (the full height of the chart). The camera's own automatic mode
 * looks at the whole image and is useless for a thin spectrum band.
 *
 * The signal is roughly proportional to the exposure, so each step scales the exposure by
 * target / peak. After a change the next frames are skipped, because the camera applies a new
 * exposure only a frame or two later. Not thread-safe: call it from the camera thread only.
 */
class AutoExposure(
    private val target: Float = 0.6f * 255f,
    /** No change while the peak is within this fraction of the target (avoids hunting). */
    private val tolerance: Float = 0.08f,
    /** Largest change of one step, as a factor. */
    private val maxStep: Float = 4f,
    private val settleFrames: Int = 2,
) {
    private var skip = 0

    /** Forget the settling state, e.g. after a manual change or a new stream. */
    fun reset() {
        skip = settleFrames
    }

    /**
     * [peak]: highest point of this frame's spectrum (0..255); [clipped]: the sensor saturated
     * somewhere in it, so the real peak is higher than measured. Returns the new exposure
     * (in [min]..[max]), or null to keep [current].
     */
    fun update(peak: Float, clipped: Boolean, current: Int, min: Int, max: Int): Int? {
        if (skip > 0) {
            skip--
            return null
        }
        if (peak.isNaN()) return null
        val factor = when {
            // The real peak is unknown: step down hard until it is in range.
            clipped -> 1f / maxStep.coerceAtMost(2f)
            abs(peak - target) <= tolerance * target -> return null
            else -> (target / peak.coerceAtLeast(1f)).coerceIn(1f / maxStep, maxStep)
        }
        val next = (current * factor).roundToInt().coerceIn(min, max)
        if (next == current) return null
        skip = settleFrames
        return next
    }
}
