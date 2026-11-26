package hu.ha8mz.usbspectrometer.data

import android.content.Context
import androidx.core.content.edit
import hu.ha8mz.usbspectrometer.spectrum.ProcessingSettings
import hu.ha8mz.usbspectrometer.spectrum.Roi
import hu.ha8mz.usbspectrometer.usb.CameraSettings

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
        )
    }

    fun saveProcessing(s: ProcessingSettings) = prefs.edit {
        putInt("rising_speed", s.risingSpeed)
        putInt("falling_speed", s.fallingSpeed)
        putInt("filter", s.filter)
        putBoolean("auto_scale", s.autoScale)
        putBoolean("show_peaks", s.showPeaks)
    }
}
