package hu.ha8mz.usbspectrometer.usb

import java.nio.ByteBuffer

/** Connection / streaming state of the UVC spectrometer camera. */
sealed interface CameraState {
    /** Camera handling is not running (app in background). */
    data object Idle : CameraState
    data object NoDevice : CameraState
    data class WaitingForPermission(val deviceName: String) : CameraState
    data class PermissionDenied(val deviceName: String) : CameraState
    data class Opening(val deviceName: String) : CameraState
    data class Streaming(val info: StreamInfo) : CameraState
    data class Error(val message: String) : CameraState
}

data class StreamInfo(
    val deviceName: String,
    val width: Int,
    val height: Int,
    val format: FrameFormat,
    /** Absolute exposure limits in 100 µs units, or null if the camera does not report them. */
    val exposureRange: ExposureRange?,
)

enum class FrameFormat { MJPEG, YUYV }

data class ExposureRange(val min: Int, val max: Int, val default: Int)

/** User-adjustable camera controls. Exposure is in UVC units of 100 µs. */
data class CameraSettings(
    val autoExposure: Boolean = false,
    val exposure: Int = 625, // 62.5 ms, same as Theremino's "-4" (2^-4 s)
    val gainPercent: Int = 0,
    val autoWhiteBalance: Boolean = false,
)

/**
 * Receives every decoded frame as NV21 (the first width*height bytes are the luma plane).
 * Called on the native camera thread; the buffer is only valid during the call.
 */
fun interface FrameListener {
    fun onFrame(nv21: ByteBuffer, width: Int, height: Int)
}
