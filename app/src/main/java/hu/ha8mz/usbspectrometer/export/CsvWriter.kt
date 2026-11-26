package hu.ha8mz.usbspectrometer.export

import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Spectrum as CSV: '#' comment lines with metadata, then one row per sample.
 * Comma separated with '.' decimals, so it loads unchanged in Python, R, LibreOffice, etc.
 */
object CsvWriter {

    fun build(s: ExportSnapshot): String = buildString {
        fun meta(key: String, value: String) = append("# ").append(key).append(": ").append(value).append('\n')
        fun f(value: Float, decimals: Int) = String.format(Locale.ROOT, "%.${decimals}f", value)

        meta("source", "USB Spectrometer")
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
        val peaks = s.peakAxisValues().joinToString("; ") { (_, x) -> f(x, 1) }
        meta(if (s.isCalibrated) "peaks_nm" else "peaks_px", peaks.ifEmpty { "-" })
        meta(
            "intensity",
            "mean of the brightest tenth of the ROI rows per column (at least 3), 0-255 (255 = clipping); relative = intensity / 255; " +
                "clipped = 1 if saturated pixels make the value an underestimate",
        )

        append("pixel,wavelength_nm,intensity,relative,clipped\n")
        val values = s.frame.values
        for (i in values.indices) {
            append(s.frame.firstPixel + i).append(',')
            s.wavelengths?.let { append(f(it[i], 3)) }
            append(',').append(f(values[i], 3))
            append(',').append(f(values[i] / 255f, 5))
            append(',').append(if (s.frame.clipped.getOrElse(i) { false }) '1' else '0')
            append('\n')
        }
    }
}
