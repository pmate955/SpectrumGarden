package hu.ha8mz.spectrumgarden.spectrum

import kotlin.math.roundToInt

/**
 * Region of the camera image the spectrum is read from, in normalized coordinates (0..1) of the
 * *displayed* image, i.e. after the optional horizontal flip. Columns along X become spectrum
 * samples; the rows inside the band are averaged.
 */
data class Roi(
    val startX: Float = 0.10f,
    val endX: Float = 0.60f,
    val centerY: Float = 0.51f,
    val height: Float = 0.03f,
) {
    /** Keeps the ROI inside the image and not smaller than a few pixels. */
    fun normalized(): Roi {
        val h = height.coerceIn(MIN_HEIGHT, 1f)
        val s = startX.coerceIn(0f, 1f - MIN_WIDTH)
        val e = endX.coerceIn(s + MIN_WIDTH, 1f)
        val cy = centerY.coerceIn(h / 2f, 1f - h / 2f)
        return Roi(s, e, cy, h)
    }

    /** Pixel bounds (display coordinates, end exclusive) for an image of the given size. */
    fun toPixels(imageWidth: Int, imageHeight: Int): RoiPixels {
        val r = normalized()
        // Rounding (not truncation) so that one-pixel steps in normalized units are never lost
        // to floating point error.
        val x0 = (r.startX * imageWidth).roundToInt().coerceIn(0, imageWidth - 2)
        val x1 = (r.endX * imageWidth).roundToInt().coerceIn(x0 + 2, imageWidth)
        val rows = (r.height * imageHeight).roundToInt().coerceIn(1, imageHeight)
        val y0 = (r.centerY * imageHeight - rows / 2f).roundToInt().coerceIn(0, imageHeight - rows)
        return RoiPixels(x0, x1, y0, y0 + rows)
    }

    companion object {
        const val MIN_WIDTH = 0.02f
        const val MIN_HEIGHT = 0.002f
    }
}

data class RoiPixels(val x0: Int, val x1: Int, val y0: Int, val y1: Int) {
    val width: Int get() = x1 - x0
    val height: Int get() = y1 - y0
}

/**
 * Smoothing and display options, modelled on Theremino Spectrometer.
 *
 * @param risingSpeed  1..100, how fast the curve follows increasing intensity (100 = instantly)
 * @param fallingSpeed 1..100, the same for decreasing intensity
 * @param filter       0..100, strength of the spatial (along-wavelength) smoothing; 0 (default)
 *   keeps the full camera resolution
 * @param normalizeBand brightness of the colorized camera band follows the chart (see below)
 */
data class ProcessingSettings(
    val risingSpeed: Int = 30,
    val fallingSpeed: Int = 30,
    val filter: Int = 0,
    val autoScale: Boolean = false,
    val showPeaks: Boolean = true,
    /**
     * The colorized camera band below the chart is scaled like the curve: the highest point of
     * the spectrum is full brightness and the dark frame is subtracted. Off: raw sensor brightness.
     */
    val normalizeBand: Boolean = true,
)

/**
 * A detected peak. [position] is the absolute display-pixel column, [exactPosition] the same with
 * sub-pixel precision, [value] the intensity (0..255).
 */
data class Peak(val position: Int, val value: Float, val exactPosition: Float = position.toFloat())

/**
 * One processed spectrum.
 *
 * @param values what the chart shows for [mode]: intensity (0..255), transmission (fraction,
 *   1 = 100 %) or absorbance; NaN where undefined
 * @param firstPixel absolute display-pixel column of `values[0]`
 * @param clipped per sample: true if enough pixels of that column were clipped (sensor
 *   saturation) in the latest frame that its value is underestimated
 * @param intensity smoothed intensity (0..255), dark frame subtracted if one applies
 * @param reference dark-subtracted reference aligned with [values], if one applies
 * @param mode the mode [values] are in (falls back to intensity without a reference)
 * @param darkApplied whether a dark frame was subtracted
 */
class SpectrumFrame(
    val values: FloatArray,
    val firstPixel: Int,
    val peaks: List<Peak>,
    val clipped: BooleanArray = BooleanArray(values.size),
    val intensity: FloatArray = values,
    val reference: FloatArray? = null,
    val mode: DisplayMode = DisplayMode.Intensity,
    val darkApplied: Boolean = false,
    /** The values are the maxima held since peak hold was switched on, not the live spectrum. */
    val peakHold: Boolean = false,
) {
    val lastPixel: Int get() = firstPixel + values.size - 1
    val saturated: Boolean get() = clipped.any { it }
}
