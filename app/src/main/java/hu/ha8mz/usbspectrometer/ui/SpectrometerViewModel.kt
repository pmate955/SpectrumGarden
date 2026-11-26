package hu.ha8mz.usbspectrometer.ui

import android.app.Application
import android.content.Context
import android.graphics.SurfaceTexture
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import hu.ha8mz.usbspectrometer.spectrum.FrameStats
import hu.ha8mz.usbspectrometer.usb.CameraSettings
import hu.ha8mz.usbspectrometer.usb.CameraState
import hu.ha8mz.usbspectrometer.usb.FrameListener
import hu.ha8mz.usbspectrometer.usb.UvcCameraController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ControlTab { Roi, Camera, Processing }

/** Runtime CAMERA permission; Android requires it for USB video class devices. */
enum class CameraPermission { Unknown, Granted, Denied, PermanentlyDenied }

data class SpectrometerUiState(
    val camera: CameraState = CameraState.Idle,
    val cameraPermission: CameraPermission = CameraPermission.Unknown,
    val cameraSettings: CameraSettings = CameraSettings(),
    val frameRate: Float = 0f,
    /** Brightest pixel of the latest frame, 0..1 (1 = saturated). */
    val peakLevel: Float = 0f,
    /** Mirror the image horizontally (the spectrometer delivers short wavelengths on the right). */
    val flipHorizontal: Boolean = true,
    /** Latest processed spectrum (one value per wavelength sample, 0..1), or null if none yet. */
    val spectrum: FloatArray? = null,
    /** Wavelength shown at the left / right edge of the chart. */
    val displayMinNm: Float = 350f,
    val displayMaxNm: Float = 800f,
    val selectedTab: ControlTab = ControlTab.Camera,
) {
    val isStreaming: Boolean get() = camera is CameraState.Streaming
}

class SpectrometerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("camera_settings", Context.MODE_PRIVATE)
    private val camera = UvcCameraController(application)
    private val frameStats = FrameStats()

    private val _uiState = MutableStateFlow(SpectrometerUiState(cameraSettings = loadSettings()))
    val uiState: StateFlow<SpectrometerUiState> = _uiState.asStateFlow()

    init {
        camera.frameListener = FrameListener(frameStats::onFrame)
        viewModelScope.launch {
            camera.state.collect { state ->
                if (state !is CameraState.Streaming) frameStats.reset()
                _uiState.update { it.copy(camera = state) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(STATS_INTERVAL_MS)
                if (_uiState.value.isStreaming) {
                    val snapshot = frameStats.snapshot()
                    _uiState.update { it.copy(frameRate = snapshot.fps, peakLevel = snapshot.peakLevel) }
                }
            }
        }
    }

    private var visible = false

    fun onStart() {
        visible = true
        startCameraIfAllowed()
    }

    fun onStop() {
        visible = false
        camera.stop()
    }

    fun onCameraPermissionChanged(permission: CameraPermission) {
        _uiState.update { it.copy(cameraPermission = permission) }
        startCameraIfAllowed()
    }

    private fun startCameraIfAllowed() {
        if (visible && _uiState.value.cameraPermission == CameraPermission.Granted) {
            camera.start(_uiState.value.cameraSettings)
        }
    }

    fun retryConnection() = camera.retry()

    fun setPreviewTexture(texture: SurfaceTexture?) = camera.setPreviewTexture(texture)

    fun selectTab(tab: ControlTab) = _uiState.update { it.copy(selectedTab = tab) }

    fun updateCameraSettings(transform: (CameraSettings) -> CameraSettings) {
        val newSettings = transform(_uiState.value.cameraSettings)
        _uiState.update { it.copy(cameraSettings = newSettings) }
        camera.applySettings(newSettings)
        saveSettings(newSettings)
    }

    override fun onCleared() {
        camera.frameListener = null
        camera.release()
    }

    private fun loadSettings(): CameraSettings {
        val defaults = CameraSettings()
        return CameraSettings(
            autoExposure = prefs.getBoolean(KEY_AUTO_EXPOSURE, defaults.autoExposure),
            exposure = prefs.getInt(KEY_EXPOSURE, defaults.exposure),
            gainPercent = prefs.getInt(KEY_GAIN, defaults.gainPercent),
            autoWhiteBalance = prefs.getBoolean(KEY_AWB, defaults.autoWhiteBalance),
        )
    }

    private fun saveSettings(settings: CameraSettings) = prefs.edit {
        putBoolean(KEY_AUTO_EXPOSURE, settings.autoExposure)
        putInt(KEY_EXPOSURE, settings.exposure)
        putInt(KEY_GAIN, settings.gainPercent)
        putBoolean(KEY_AWB, settings.autoWhiteBalance)
    }

    private companion object {
        const val STATS_INTERVAL_MS = 500L
        const val KEY_AUTO_EXPOSURE = "auto_exposure"
        const val KEY_EXPOSURE = "exposure"
        const val KEY_GAIN = "gain"
        const val KEY_AWB = "auto_white_balance"
    }
}
