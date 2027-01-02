package hu.ha8mz.spectrumgarden.data

import android.content.Context
import androidx.core.content.edit
import hu.ha8mz.spectrumgarden.spectrum.Calibration
import hu.ha8mz.spectrumgarden.spectrum.CalibrationPoint
import hu.ha8mz.spectrumgarden.spectrum.LineSet
import hu.ha8mz.spectrumgarden.spectrum.ProcessingSettings
import hu.ha8mz.spectrumgarden.spectrum.Roi
import hu.ha8mz.spectrumgarden.spectrum.RoiPixels
import hu.ha8mz.spectrumgarden.spectrum.StoredSpectrum
import hu.ha8mz.spectrumgarden.usb.CameraSettings

/** Persists the user's camera, ROI and processing settings in SharedPreferences. */
class SettingsStore(context: Context) {

    // Not "spectrometer_settings": the old View-based prototype used that file with incompatible ROI values.
    private val prefs = context.getSharedPreferences("spectrometer_v2", Context.MODE_PRIVATE)
    private val cameraPrefs = context.getSharedPreferences("camera_settings", Context.MODE_PRIVATE)

    fun loadCamera(): CameraSettings {
        val d = CameraSettings()
        return CameraSettings(
            autoExposure = cameraPrefs.getBoolean("auto_exposure", d.autoExposure),
            exposure = cameraPrefs.getInt("exposure", d.exposure),
            autoWhiteBalance = cameraPrefs.getBoolean("auto_white_balance", d.autoWhiteBalance),
        )
    }

    fun saveCamera(s: CameraSettings) = cameraPrefs.edit {
        putBoolean("auto_exposure", s.autoExposure)
        putInt("exposure", s.exposure)
        putBoolean("auto_white_balance", s.autoWhiteBalance)
    }

    fun loadRoi(): Roi {
        val d = Roi()
        return Roi(
            startX = prefs.getFloat("roi_start_x", d.startX),
            endX = prefs.getFloat("roi_end_x", d.endX),
            centerY = prefs.getFloat("roi_center_y", d.centerY),
            height = prefs.getFloat("roi_height", d.height),
        ).normalized()
    }

    fun saveRoi(r: Roi) = prefs.edit {
        putFloat("roi_start_x", r.startX)
        putFloat("roi_end_x", r.endX)
        putFloat("roi_center_y", r.centerY)
        putFloat("roi_height", r.height)
    }

    fun loadPreviewVisible(): Boolean = prefs.getBoolean("preview_visible", true)

    fun savePreviewVisible(visible: Boolean) = prefs.edit { putBoolean("preview_visible", visible) }

    /** Height of the portrait settings sheet in dp, or null if never resized. */
    fun loadSheetHeight(): Float? = prefs.getFloat("sheet_height", -1f).takeIf { it > 0f }

    fun saveSheetHeight(dp: Float) = prefs.edit { putFloat("sheet_height", dp) }

    fun loadFlip(): Boolean = prefs.getBoolean("flip_horizontal", true)

    fun saveFlip(flip: Boolean) = prefs.edit { putBoolean("flip_horizontal", flip) }

    fun loadProcessing(): ProcessingSettings {
        val d = ProcessingSettings()
        return ProcessingSettings(
            risingSpeed = prefs.getInt("rising_speed", d.risingSpeed),
            fallingSpeed = prefs.getInt("falling_speed", d.fallingSpeed),
            filter = prefs.getInt("filter", d.filter),
            autoScale = prefs.getBoolean("auto_scale", d.autoScale),
            showPeaks = prefs.getBoolean("show_peaks", d.showPeaks),
            normalizeBand = prefs.getBoolean("normalize_band", d.normalizeBand),
        )
    }

    fun saveProcessing(s: ProcessingSettings) = prefs.edit {
        putInt("rising_speed", s.risingSpeed)
        putInt("falling_speed", s.fallingSpeed)
        putInt("filter", s.filter)
        putBoolean("auto_scale", s.autoScale)
        putBoolean("show_peaks", s.showPeaks)
        putBoolean("normalize_band", s.normalizeBand)
    }

    fun loadDark(): StoredSpectrum? = loadSpectrum("dark")

    fun saveDark(spectrum: StoredSpectrum?) = saveSpectrum("dark", spectrum)

    fun loadReference(): StoredSpectrum? = loadSpectrum("reference")

    fun saveReference(spectrum: StoredSpectrum?) = saveSpectrum("reference", spectrum)

    /**
     * A dark frame / reference as "x0,x1,y0,y1|flip|exposure|time|v0;v1;...".
     * Exposure is empty for automatic exposure.
     */
    private fun saveSpectrum(key: String, spectrum: StoredSpectrum?) = prefs.edit {
        if (spectrum == null) {
            remove(key)
        } else {
            val r = spectrum.roi
            val encoded = listOf(
                "${r.x0},${r.x1},${r.y0},${r.y1}",
                spectrum.flip.toString(),
                spectrum.exposure?.toString() ?: "",
                spectrum.capturedAtMillis.toString(),
                spectrum.values.joinToString(";"),
            ).joinToString("|")
            putString(key, encoded)
        }
    }

    private fun loadSpectrum(key: String): StoredSpectrum? = runCatching {
        val parts = prefs.getString(key, null)?.split('|') ?: return null
        val (x0, x1, y0, y1) = parts[0].split(',').map { it.toInt() }
        val values = parts[4].split(';').map { it.toFloat() }.toFloatArray()
        val roi = RoiPixels(x0, x1, y0, y1)
        if (values.size != roi.width) return null
        StoredSpectrum(
            roi = roi,
            flip = parts[1].toBoolean(),
            values = values,
            exposure = parts[2].toIntOrNull(),
            capturedAtMillis = parts[3].toLong(),
        )
    }.getOrNull()

    /** User markers as raw camera columns, "c0;c1;...". */
    fun loadMarkers(): List<Float> =
        prefs.getString("markers", null)?.split(';')?.mapNotNull { it.toFloatOrNull() }.orEmpty()

    fun saveMarkers(markers: List<Float>) = prefs.edit {
        if (markers.isEmpty()) remove("markers") else putString("markers", markers.joinToString(";"))
    }

    /** Reference line sets shown on the chart, as enum names "Sodium;Neon". */
    fun loadLineSets(): Set<LineSet> =
        prefs.getString("line_sets", null)?.split(';')
            ?.mapNotNull { name -> LineSet.entries.firstOrNull { it.name == name } }
            ?.toSet()
            .orEmpty()

    fun saveLineSets(sets: Set<LineSet>) = prefs.edit {
        if (sets.isEmpty()) remove("line_sets") else putString("line_sets", sets.joinToString(";") { it.name })
    }

    /** Stored as "rawPixel:nm;rawPixel:nm;..." plus the image width. */
    fun loadCalibration(): Calibration? {
        val encoded = prefs.getString("calibration_points", null) ?: return null
        val width = prefs.getInt("calibration_width", 0)
        val points = encoded.split(';').mapNotNull { pair ->
            val parts = pair.split(':')
            val raw = parts.getOrNull(0)?.toFloatOrNull()
            val nm = parts.getOrNull(1)?.toFloatOrNull()
            if (raw != null && nm != null) CalibrationPoint(raw, nm) else null
        }
        return runCatching { Calibration(points, width) }.getOrNull()?.takeIf { width > 0 }
    }

    fun saveCalibration(calibration: Calibration?) = prefs.edit {
        if (calibration == null) {
            remove("calibration_points")
            remove("calibration_width")
        } else {
            putString("calibration_points", calibration.points.joinToString(";") { "${it.rawPixel}:${it.nm}" })
            putInt("calibration_width", calibration.imageWidth)
        }
    }
}
