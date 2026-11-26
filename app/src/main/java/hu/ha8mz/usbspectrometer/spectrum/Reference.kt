package hu.ha8mz.usbspectrometer.spectrum

import kotlin.math.log10

/** What the chart shows. Transmission and absorbance need a reference spectrum. */
enum class DisplayMode { Intensity, Transmission, Absorbance }

/**
 * A captured spectrum used as dark frame or reference. Raw (not dark-subtracted) values, tied to
 * the ROI and mirroring it was taken with, so it is only applied to spectra of the same pixels.
 */
class StoredSpectrum(
    val roi: RoiPixels,
    val flip: Boolean,
    val values: FloatArray,
    /** Exposure (UVC units) at capture time, to warn when it changed; null if auto. */
    val exposure: Int?,
    val capturedAtMillis: Long,
) {
    fun matches(px: RoiPixels, flip: Boolean): Boolean = roi == px && this.flip == flip && values.size == px.width
}

/** Below this dark-subtracted reference level (0..255) the transmission is undefined. */
internal const val MIN_REFERENCE_LEVEL = 3f

/** Absorbance is limited to this value (transmission 0.1 %). */
internal const val MAX_ABSORBANCE = 3f

/**
 * Display values for [mode] from the dark-subtracted [intensity] and [reference].
 * Transmission is a fraction (1 = 100 %); undefined samples are NaN.
 */
internal fun displayValues(mode: DisplayMode, intensity: FloatArray, reference: FloatArray?): FloatArray {
    if (mode == DisplayMode.Intensity || reference == null) return intensity
    return FloatArray(intensity.size) { i ->
        val r = reference[i]
        if (r < MIN_REFERENCE_LEVEL) {
            Float.NaN
        } else {
            val t = (intensity[i] / r).coerceAtLeast(0f)
            if (mode == DisplayMode.Transmission) t else (-log10(t.coerceAtLeast(1e-3f))).coerceAtMost(MAX_ABSORBANCE)
        }
    }
}
