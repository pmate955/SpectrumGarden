package hu.ha8mz.usbspectrometer.spectrum

import kotlin.math.sqrt

/**
 * A reference line assigned to a position on the sensor. [rawPixel] is a column of the camera
 * image as delivered by the camera (before mirroring), with sub-pixel precision.
 */
data class CalibrationPoint(val rawPixel: Float, val nm: Float)

data class LinearFit(val intercept: Double, val slope: Double, val rmsError: Double)

/**
 * Pixel → wavelength mapping, nm = intercept + slope × rawPixel.
 *
 * It is stored in raw camera columns so that moving the ROI or toggling the mirroring does not
 * invalidate it. [imageWidth] is the frame width at calibration time; if the stream resolution
 * changes, positions are scaled.
 */
data class Calibration(val points: List<CalibrationPoint>, val imageWidth: Int) {

    val fit: LinearFit = requireNotNull(fitLinear(points)) { "A calibration needs two distinct points" }

    fun nmAtRaw(rawPixel: Float): Float = (fit.intercept + fit.slope * rawPixel).toFloat()

    /** Wavelength at a column of the displayed (possibly mirrored) image of the given width. */
    fun nmAtDisplay(displayPixel: Float, flip: Boolean, width: Int): Float {
        val scaled = displayPixel * imageWidth / width
        return nmAtRaw(displayToRaw(scaled, flip, imageWidth))
    }

    /** Nanometres per displayed pixel; negative if wavelength decreases from left to right. */
    fun displayDispersion(flip: Boolean, width: Int): Float =
        nmAtDisplay(1f, flip, width) - nmAtDisplay(0f, flip, width)

    companion object {
        /** Lines of a compact fluorescent lamp (mercury + rare earth phosphors). */
        val CFL_REFERENCE_LINES = listOf(
            ReferenceLine(404.7f, "Hg"),
            ReferenceLine(435.8f, "Hg"),
            ReferenceLine(487.7f, "Tb"),
            ReferenceLine(546.1f, "Hg"),
            ReferenceLine(577.0f, "Hg"),
            ReferenceLine(611.6f, "Eu"),
        )
    }
}

data class ReferenceLine(val nm: Float, val element: String)

/** Converts between displayed and raw columns; the mapping is its own inverse. */
fun displayToRaw(pixel: Float, flip: Boolean, width: Int): Float = if (flip) width - 1 - pixel else pixel

/** Least-squares line through the points; null if fewer than two distinct pixel positions. */
fun fitLinear(points: List<CalibrationPoint>): LinearFit? {
    if (points.size < 2) return null
    val n = points.size.toDouble()
    val meanX = points.sumOf { it.rawPixel.toDouble() } / n
    val meanY = points.sumOf { it.nm.toDouble() } / n
    var sxx = 0.0
    var sxy = 0.0
    for (p in points) {
        val dx = p.rawPixel - meanX
        sxx += dx * dx
        sxy += dx * (p.nm - meanY)
    }
    if (sxx < 1e-6) return null
    val slope = sxy / sxx
    val intercept = meanY - slope * meanX
    val rms = sqrt(points.sumOf { val e = intercept + slope * it.rawPixel - it.nm; e * e } / n)
    return LinearFit(intercept, slope, rms)
}

/**
 * Sub-pixel position of a peak at [index] by fitting a parabola through it and its neighbours.
 * Returns an offset in -0.5..0.5 to add to [index].
 */
internal fun parabolicOffset(values: FloatArray, index: Int): Float {
    if (index <= 0 || index >= values.lastIndex) return 0f
    val a = values[index - 1]
    val b = values[index]
    val c = values[index + 1]
    val denominator = a - 2 * b + c
    if (denominator == 0f) return 0f
    return (0.5f * (a - c) / denominator).coerceIn(-0.5f, 0.5f)
}
