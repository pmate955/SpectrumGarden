package hu.ha8mz.spectrumgarden.export

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.log10

/**
 * Spectrum as CSV: '#' comment lines with metadata, then one row per sample.
 * Comma separated with '.' decimals, so it loads unchanged in Python, R, LibreOffice, etc.
 */
object CsvWriter {

    const val HEADER = "pixel,wavelength_nm,intensity,relative,clipped,reference,transmission,absorbance"

    fun build(s: ExportSnapshot): String = buildString {
        fun meta(key: String, value: String) = append("# ").append(key).append(": ").append(value).append('\n')
        fun f(value: Float, decimals: Int) = String.format(Locale.ROOT, "%.${decimals}f", value)

        meta("source", "SpectrumGarden")
        // One line, so a pasted newline cannot break the comment block.
        s.label.trim().takeIf { it.isNotEmpty() }?.let { meta("sample", it.replace(Regex("\\s+"), " ")) }
        meta("time", s.timestamp.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
        meta("device", "${s.deviceName} ${s.imageWidth}x${s.imageHeight} ${s.streamFormat}")
        meta("exposure_ms", s.exposureMs?.let { f(it, 1) } ?: "auto")
        meta("roi_px", "x ${s.roi.x0}-${s.roi.x1}, y ${s.roi.y0}-${s.roi.y1} (display coordinates)")
        val cal = s.calibration
        if (cal != null && s.isCalibrated) {
            meta(
                "calibration",
                "nm = ${f(cal.fit.intercept.toFloat(), 4)} + ${f(cal.fit.slope.toFloat(), 6)} * raw_px" +
                    ", rms ${f(cal.fit.rmsError.toFloat(), 3)} nm",
            )
            meta("calibration_points", cal.points.joinToString("; ") { "${f(it.nm, 1)} nm @ raw ${f(it.rawPixel, 2)} px" })
            s.dispersion?.let { meta("dispersion_nm_per_px", f(it, 4)) }
        } else {
            meta("calibration", "none")
        }
        meta("display_mode", s.frame.mode.name.lowercase())
        meta("peak_hold", if (s.frame.peakHold) "yes (maximum per column since hold was switched on)" else "no")
        meta("dark_frame", if (s.frame.darkApplied) "subtracted" else "none")
        meta("reference", if (s.frame.reference != null) "yes" else "none")
        if (s.lineSets.isNotEmpty()) meta("line_sets", s.lineSets.joinToString("; ") { it.name })
        val peaks = s.peakAxisValues().joinToString("; ") { (_, x) -> f(x, 1) }
        meta(if (s.isCalibrated) "peaks_nm" else "peaks_px", peaks.ifEmpty { "-" })
        if (s.markers.isNotEmpty()) {
            val unit = if (s.isCalibrated) "nm" else "px"
            meta("markers", s.markers.joinToString("; ") { p ->
                val v = s.valueAt(p)
                "${f(s.axisValue(p), 2)} $unit = ${if (v.isNaN()) "-" else f(v, 4)} ${s.frame.mode.name.lowercase()}"
            })
        }
        meta(
            "columns",
            "intensity = mean of the brightest tenth of the ROI rows per column (at least 3), " +
                "dark frame subtracted, 0-255 (255 = clipping); relative = intensity / 255; " +
                "clipped = 1 if saturated pixels make the value an underestimate; " +
                "reference = dark-subtracted reference; transmission = intensity / reference; " +
                "absorbance = -log10(transmission)",
        )

        append(HEADER).append('\n')
        val intensity = s.frame.intensity
        val reference = s.frame.reference
        for (i in intensity.indices) {
            append(s.frame.firstPixel + i).append(',')
            s.wavelengths?.let { append(f(it[i], 3)) }
            append(',').append(f(intensity[i], 3))
            append(',').append(f(intensity[i] / 255f, 5))
            append(',').append(if (s.frame.clipped.getOrElse(i) { false }) '1' else '0')
            append(',')
            if (reference != null) {
                val r = reference[i]
                append(f(r, 3))
                if (r >= 3f) {
                    val t = (intensity[i] / r).coerceAtLeast(0f)
                    append(',').append(f(t, 5))
                    append(',').append(f(-log10(t.coerceAtLeast(1e-3f)), 4))
                } else {
                    append(",,")
                }
            } else {
                append(",,")
            }
            append('\n')
        }
    }
}
