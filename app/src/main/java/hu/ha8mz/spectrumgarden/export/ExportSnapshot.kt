package hu.ha8mz.spectrumgarden.export

import android.graphics.Bitmap
import hu.ha8mz.spectrumgarden.spectrum.Calibration
import hu.ha8mz.spectrumgarden.spectrum.LineSet
import hu.ha8mz.spectrumgarden.spectrum.SpectralLine
import hu.ha8mz.spectrumgarden.spectrum.linesOf
import hu.ha8mz.spectrumgarden.spectrum.Peak
import hu.ha8mz.spectrumgarden.spectrum.RoiPixels
import hu.ha8mz.spectrumgarden.spectrum.SpectrumFrame
import hu.ha8mz.spectrumgarden.spectrum.YScale
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Everything needed to write one spectrum to PNG / CSV, frozen at the moment of saving. */
class ExportSnapshot(
    val timestamp: LocalDateTime,
    val deviceName: String,
    val imageWidth: Int,
    val imageHeight: Int,
    val streamFormat: String,
    /** Exposure in ms, or null for automatic exposure. */
    val exposureMs: Float?,
    val roi: RoiPixels,
    val frame: SpectrumFrame,
    /** Wavelength of each sample in nm, or null if not calibrated. */
    val wavelengths: FloatArray?,
    val calibration: Calibration?,
    /** nm per displayed pixel of the calibration (positive), or null. */
    val dispersion: Float?,
    /** Vertical scale of the chart (depends on the display mode). */
    val yScale: YScale,
    /** User markers within the spectrum, as absolute display columns, left to right. */
    val markers: List<Float> = emptyList(),
    /** The colorized camera band (a private copy); column `c` is display column [colorBandFirstPixel] + c. */
    val colorBand: Bitmap? = null,
    val colorBandFirstPixel: Int = 0,
    /** What was measured, as typed by the user when saving (may be empty). */
    var label: String = "",
    /** Known line sets shown on the chart when saving. */
    lineSets: Set<LineSet> = emptySet(),
) {
    val isCalibrated: Boolean get() = wavelengths != null

    /** Line sets that apply: only on a wavelength axis. */
    val lineSets: Set<LineSet> = if (isCalibrated) lineSets else emptySet()

    /** The lines of [lineSets], sorted by wavelength. */
    val knownLines: List<SpectralLine> = linesOf(this.lineSets)

    /** Axis value (nm or pixel) of a displayed pixel column. */
    fun axisValue(displayPixel: Float): Float {
        val w = wavelengths ?: return displayPixel
        val i = displayPixel - frame.firstPixel
        val i0 = i.toInt().coerceIn(0, w.lastIndex)
        val i1 = (i0 + 1).coerceAtMost(w.lastIndex)
        val t = (i - i0).coerceIn(0f, 1f)
        return w[i0] + (w[i1] - w[i0]) * t
    }

    /** Chart value ([SpectrumFrame.values]) at a display column, linearly interpolated; NaN outside. */
    fun valueAt(displayPixel: Float): Float = interpolate(frame.values, displayPixel - frame.firstPixel)

    fun peakAxisValues(): List<Pair<Peak, Float>> = frame.peaks.map { it to axisValue(it.exactPosition) }

    /**
     * Base file name without extension, e.g. "spectrum_2026-11-26_20-51-03", followed by the
     * label made file-name safe: "spectrum_2026-11-26_20-51-03_Neon_lamp".
     */
    val baseFileName: String
        get() {
            val base = "spectrum_" + timestamp.format(FILE_TIME)
            val part = fileNamePart(label)
            return if (part.isEmpty()) base else "${base}_$part"
        }

    companion object {
        private val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        private const val MAX_LABEL_CHARS = 60

        /**
         * [label] as a file name fragment: whitespace and characters that are not allowed (or are
         * awkward) in file names become '_', runs of '_' collapse, and the result is trimmed of
         * '_' and '.' and shortened. Letters of any script (e.g. "ő") are kept.
         */
        fun fileNamePart(label: String): String = label
            .replace(Regex("""[\s\p{Cntrl}\\/:*?"<>|#%&{}$!'`@+=;,\[\]]"""), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
            .take(MAX_LABEL_CHARS)
            .trimEnd('_', '.')
    }
}

/** Linear interpolation of [values] at the fractional index [index]; NaN outside the array. */
fun interpolate(values: FloatArray, index: Float): Float {
    if (values.isEmpty() || index < 0f || index > values.lastIndex) return Float.NaN
    val i0 = index.toInt().coerceAtMost(values.lastIndex)
    val i1 = (i0 + 1).coerceAtMost(values.lastIndex)
    return values[i0] + (values[i1] - values[i0]) * (index - i0)
}
