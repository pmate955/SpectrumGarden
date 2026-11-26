package hu.ha8mz.usbspectrometer.ui

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Connection state of the USB spectrometer camera. */
sealed interface DeviceState {
    data object Disconnected : DeviceState
    data object Connecting : DeviceState
    data class Connected(val name: String, val width: Int, val height: Int) : DeviceState
    data class Error(val message: String) : DeviceState
}

enum class ControlTab { Roi, Camera, Processing }

data class SpectrometerUiState(
    val device: DeviceState = DeviceState.Disconnected,
    /** Latest processed spectrum (one value per wavelength sample, 0..1), or null if none yet. */
    val spectrum: FloatArray? = null,
    /** Wavelength shown at the left / right edge of the chart. */
    val displayMinNm: Float = 350f,
    val displayMaxNm: Float = 800f,
    val selectedTab: ControlTab = ControlTab.Roi,
) {
    val isConnected: Boolean get() = device is DeviceState.Connected
}

class SpectrometerViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(SpectrometerUiState())
    val uiState: StateFlow<SpectrometerUiState> = _uiState.asStateFlow()

    fun selectTab(tab: ControlTab) {
        _uiState.value = _uiState.value.copy(selectedTab = tab)
    }
}
