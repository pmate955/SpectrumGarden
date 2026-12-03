package hu.ha8mz.spectrumgarden.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.SurfaceTexture
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.serenegiant.usb.IFrameCallback
import com.serenegiant.usb.USBMonitor
import com.serenegiant.usb.UVCCamera
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Finds the USB spectrometer, asks for permission, opens it with libuvc and streams frames.
 *
 * USB permission and attach/detach handling is done here instead of in [USBMonitor]: the
 * library's permission PendingIntent is immutable on Android 12+, so the system cannot add the
 * result extras to it. Only [USBMonitor.openDevice] is used from the monitor.
 *
 * All camera work runs on a dedicated thread; public methods can be called from any thread.
 */
class UvcCameraController(context: Context) {

    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(UsbManager::class.java)
    private val thread = HandlerThread("UvcCamera").apply { start() }
    private val handler = Handler(thread.looper)

    private val _state = MutableStateFlow<CameraState>(CameraState.Idle)
    val state: StateFlow<CameraState> = _state.asStateFlow()

    @Volatile
    var frameListener: FrameListener? = null

    // --- Confined to the camera thread ---
    private var started = false
    private var permissionPending = false
    private var monitor: USBMonitor? = null
    private var camera: UVCCamera? = null
    private var controlBlock: USBMonitor.UsbControlBlock? = null
    private var openedDevice: UsbDevice? = null
    private var exposure: UvcExposure? = null
    private var exposureRange: ExposureRange? = null
    private var previewTexture: SurfaceTexture? = null
    private var previewSurface: Surface? = null
    /** libuvc only starts streaming when a preview window exists, so start is deferred until then. */
    private var previewRunning = false
    private var settings = CameraSettings()

    @Volatile private var frameWidth = 0
    @Volatile private var frameHeight = 0

    private val frameCallback = IFrameCallback { buffer ->
        frameListener?.onFrame(buffer, frameWidth, frameHeight)
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> handler.post {
                    if (started && camera == null) connectToBestDevice()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> handler.post {
                    if (device != null && device.deviceName == openedDevice?.deviceName) {
                        Log.i(TAG, "Spectrometer detached")
                        closeCamera()
                    }
                    if (started && camera == null) connectToBestDevice()
                }
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    handler.post { onPermissionResult(device, granted) }
                }
            }
        }
    }

    /** Starts watching for the spectrometer and opens it when available. */
    fun start(initialSettings: CameraSettings) = handler.post {
        if (started) return@post
        started = true
        settings = initialSettings
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_USB_PERMISSION)
        }
        ContextCompat.registerReceiver(appContext, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        connectToBestDevice()
    }

    /** Closes the camera and stops watching for devices. */
    fun stop() = handler.post {
        if (!started) return@post
        started = false
        permissionPending = false
        runCatching { appContext.unregisterReceiver(usbReceiver) }
        closeCamera()
        _state.value = CameraState.Idle
    }

    /** Tries again after a denied permission or an error. */
    fun retry() = handler.post {
        if (!started) return@post
        permissionPending = false
        closeCamera()
        connectToBestDevice()
    }

    /**
     * Sets the SurfaceTexture that shows the live image (null when the view goes away).
     * The controller takes ownership of textures handed over here and releases them.
     */
    fun setPreviewTexture(texture: SurfaceTexture?) = handler.post {
        if (texture === previewTexture) return@post
        val oldSurface = previewSurface
        val oldTexture = previewTexture
        previewTexture = texture
        previewSurface = texture?.let { Surface(it) }
        camera?.let { cam ->
            runCatching { cam.setPreviewDisplay(previewSurface) }
                .onFailure { Log.w(TAG, "Changing preview surface failed", it) }
            startPreviewIfPossible(cam)
        }
        oldSurface?.release()
        oldTexture?.release()
    }

    /**
     * The view showing [texture] went away. Only detaches it if it is still the current one: when
     * the view is recreated, the old texture can be destroyed after the new one arrived.
     */
    fun releasePreviewTexture(texture: SurfaceTexture) = handler.post {
        if (texture === previewTexture) {
            camera?.let { cam -> runCatching { cam.setPreviewDisplay(null as Surface?) } }
            previewSurface?.release()
            previewSurface = null
            previewTexture = null
        }
        texture.release()
    }

    fun applySettings(newSettings: CameraSettings) = handler.post {
        settings = newSettings
        applySettingsToCamera()
    }

    /** Releases everything; the controller cannot be used afterwards. */
    fun release() {
        stop()
        handler.post {
            setPreviewTextureNow(null)
            runCatching { monitor?.destroy() }
            monitor = null
            thread.quitSafely()
        }
    }

    // ------------------------------------------------------------------------------------------

    private fun connectToBestDevice() {
        val device = findSpectrometer()
        if (device == null) {
            _state.value = CameraState.NoDevice
            return
        }
        if (usbManager.hasPermission(device)) {
            openCamera(device)
        } else {
            requestPermission(device)
        }
    }

    private fun findSpectrometer(): UsbDevice? {
        val videoDevices = usbManager.deviceList.values.filter { it.isVideoDevice() }
        return videoDevices.firstOrNull { it.vendorId == SPECTROMETER_VID && it.productId == SPECTROMETER_PID }
            ?: videoDevices.firstOrNull()
    }

    private fun requestPermission(device: UsbDevice) {
        _state.value = CameraState.WaitingForPermission(device.label())
        if (permissionPending) return
        permissionPending = true
        // Explicit + mutable so the system can attach EXTRA_DEVICE / EXTRA_PERMISSION_GRANTED.
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            appContext, 0, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        usbManager.requestPermission(device, pendingIntent)
    }

    private fun onPermissionResult(device: UsbDevice?, granted: Boolean) {
        permissionPending = false
        if (!started) return
        val target = device ?: findSpectrometer()
        when {
            target == null -> _state.value = CameraState.NoDevice
            granted || usbManager.hasPermission(target) -> openCamera(target)
            else -> _state.value = CameraState.PermissionDenied(target.label())
        }
    }

    private fun openCamera(device: UsbDevice) {
        if (camera != null) return
        val label = device.label()
        _state.value = CameraState.Opening(label)
        try {
            val mon = monitor ?: USBMonitor(ReceiverFlagWrapper(appContext), NoopConnectListener)
                .also { monitor = it }
            val block = mon.openDevice(device)
            controlBlock = block
            val cam = UVCCamera()
            camera = cam
            openedDevice = device
            cam.open(block)
            Log.i(TAG, "Supported sizes: ${cam.supportedSize}")

            val mode = configurePreviewSize(cam)
            frameWidth = mode.width
            frameHeight = mode.height
            cam.setFrameCallback(frameCallback, UVCCamera.PIXEL_FORMAT_NV21)
            previewSurface?.let { cam.setPreviewDisplay(it) }
            startPreviewIfPossible(cam)

            val exp = UvcExposure(cam)
            exposure = exp
            val range = exp.readRange()
            exposureRange = range
            Log.i(TAG, "Streaming ${mode.width}x${mode.height} ${mode.format}, exposure range $range")
            applySettingsToCamera()

            _state.value = CameraState.Streaming(
                StreamInfo(label, mode.width, mode.height, mode.format, range),
            )
        } catch (e: Exception) {
            Log.e(TAG, "Opening camera failed", e)
            closeCamera()
            _state.value = CameraState.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    private data class Mode(val width: Int, val height: Int, val format: FrameFormat)

    private fun configurePreviewSize(cam: UVCCamera): Mode {
        for (mode in PREFERRED_MODES) {
            val uvcFormat = if (mode.format == FrameFormat.MJPEG) UVCCamera.FRAME_FORMAT_MJPEG else UVCCamera.FRAME_FORMAT_YUYV
            try {
                cam.setPreviewSize(
                    mode.width, mode.height,
                    UVCCamera.DEFAULT_PREVIEW_MIN_FPS, UVCCamera.DEFAULT_PREVIEW_MAX_FPS,
                    uvcFormat, UVCCamera.DEFAULT_BANDWIDTH,
                )
                return mode
            } catch (e: IllegalArgumentException) {
                Log.d(TAG, "Mode $mode not supported")
            }
        }
        throw IllegalStateException("The camera supports none of the expected video modes")
    }

    private fun startPreviewIfPossible(cam: UVCCamera) {
        if (previewRunning || previewSurface == null) return
        cam.startPreview()
        previewRunning = true
        Log.i(TAG, "Preview started")
    }

    private fun applySettingsToCamera() {
        val cam = camera ?: return
        exposure?.let { exp ->
            // Auto exposure is done in software (see AutoExposure), which sets the exposure
            // manually; the camera's own auto mode is only a fallback when it reports no range.
            val hardwareAuto = settings.autoExposure && exposureRange == null
            exp.setAuto(hardwareAuto)
            if (!hardwareAuto) exp.setExposure(settings.exposure)
        }
        runCatching { cam.setAutoWhiteBlance(settings.autoWhiteBalance) }
            .onFailure { Log.w(TAG, "Setting white balance failed", it) }
    }

    private fun closeCamera() {
        camera?.let { cam ->
            runCatching { cam.stopPreview() }
            runCatching { cam.destroy() }
        }
        runCatching { controlBlock?.close() }
        camera = null
        controlBlock = null
        openedDevice = null
        exposure = null
        exposureRange = null
        frameWidth = 0
        frameHeight = 0
        previewRunning = false
        if (started) _state.value = CameraState.NoDevice
    }

    private fun setPreviewTextureNow(texture: SurfaceTexture?) {
        previewSurface?.release()
        previewTexture?.release()
        previewTexture = texture
        previewSurface = texture?.let { Surface(it) }
    }

    private fun UsbDevice.isVideoDevice(): Boolean =
        deviceClass == UsbConstants.USB_CLASS_VIDEO ||
            (0 until interfaceCount).any { getInterface(it).interfaceClass == UsbConstants.USB_CLASS_VIDEO }

    /** "USB-ZH" comes from the interface string; fall back to the product name. */
    private fun UsbDevice.label(): String =
        (0 until interfaceCount).firstNotNullOfOrNull { getInterface(it).name?.takeIf(String::isNotBlank) }
            ?: productName?.takeIf(String::isNotBlank)
            ?: "USB camera"

    private object NoopConnectListener : USBMonitor.OnDeviceConnectListener {
        override fun onAttach(device: UsbDevice?) = Unit
        override fun onDetach(device: UsbDevice?) = Unit
        override fun onConnect(device: UsbDevice?, ctrlBlock: USBMonitor.UsbControlBlock?, createNew: Boolean) = Unit
        override fun onDisconnect(device: UsbDevice?, ctrlBlock: USBMonitor.UsbControlBlock?) = Unit
        override fun onCancel(device: UsbDevice?) = Unit
    }

    private companion object {
        const val TAG = "UvcCamera"
        const val ACTION_USB_PERMISSION = "hu.ha8mz.spectrumgarden.USB_PERMISSION"

        /** Little Garden Spectrometer ("USB-ZH", Sonix chip). */
        const val SPECTROMETER_VID = 0x0C68
        const val SPECTROMETER_PID = 0x6464

        /** Highest horizontal resolution first: more pixels along the dispersion axis. */
        val PREFERRED_MODES = listOf(
            Mode(1920, 1080, FrameFormat.MJPEG),
            Mode(1280, 720, FrameFormat.MJPEG),
            Mode(1920, 1080, FrameFormat.YUYV),
            Mode(1280, 720, FrameFormat.YUYV),
            Mode(640, 480, FrameFormat.MJPEG),
            Mode(640, 480, FrameFormat.YUYV),
        )
    }
}
