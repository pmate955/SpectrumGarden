package hu.ha8mz.usbspectrometer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Spinner
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private enum class InputSource {
        AUTO,
        USB,
        PHONE
    }

    private lateinit var previewView: PreviewView
    private lateinit var rootFrame: FrameLayout
    private lateinit var previewContainer: FrameLayout
    private lateinit var roiOverlay: RoiOverlayView
    private lateinit var spectrumView: SpectrumView
    private lateinit var spinnerInputSource: Spinner

    private lateinit var cameraExecutor: ExecutorService
    private val cameraProviderFuture by lazy { ProcessCameraProvider.getInstance(this) }

    private var activeCamera: Camera? = null
    private var selectedSource: InputSource = InputSource.AUTO
    private var uvcLaunchInProgress = false
    private val latestRoi = RectF(0.2f, 0.39f, 0.8f, 0.61f)

    private val settings by lazy {
        getSharedPreferences("spectrometer_settings", Context.MODE_PRIVATE)
    }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                if (!maybeLaunchUvcAndReturn()) {
                    startOrRestartCamera()
                }
            } else {
                Toast.makeText(this, getString(R.string.camera_permission_required), Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        cameraExecutor = Executors.newSingleThreadExecutor()

        rootFrame = findViewById(R.id.main)
        previewView = findViewById(R.id.previewView)
        previewContainer = findViewById(R.id.previewContainer)
        roiOverlay = findViewById(R.id.roiOverlay)
        spectrumView = findViewById(R.id.spectrumView)
        spinnerInputSource = findViewById(R.id.spinnerInputSource)

        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewContainer.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                if (child != null) {
                    normalizeSurfaceZOrder(child)
                }
                keepRoiOverlayOnTop()
            }

            override fun onChildViewRemoved(parent: View?, child: View?) = Unit
        })
        previewContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncRoiOverlayToPreviewBounds()
        }
        rootFrame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncRoiOverlayToPreviewBounds()
        }

        applySystemBarInsets(findViewById(R.id.main))
        setupInputSourceSpinner()
        setupRoiControls()
        restoreSettings()
        keepRoiOverlayOnTop()
        ensureCameraPermissionAndStart()
    }

    override fun onResume() {
        super.onResume()
        uvcLaunchInProgress = false
        keepRoiOverlayOnTop()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    private fun setupInputSourceSpinner() {
        val labels = listOf(
            getString(R.string.input_source_auto),
            getString(R.string.input_source_usb),
            getString(R.string.input_source_phone)
        )
        spinnerInputSource.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )

        spinnerInputSource.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: android.view.View?,
                position: Int,
                id: Long
            ) {
                val newSelection = when (position) {
                    1 -> InputSource.USB
                    2 -> InputSource.PHONE
                    else -> InputSource.AUTO
                }
                if (newSelection != selectedSource) {
                    selectedSource = newSelection
                    saveSourceSetting()
                    if (hasCameraPermission()) {
                        if (!maybeLaunchUvcAndReturn()) {
                            startOrRestartCamera()
                        }
                    }
                }
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }
    }

    private fun setupRoiControls() {
        roiOverlay.onRoiChanged = { roi ->
            synchronized(latestRoi) {
                latestRoi.set(roi)
            }
            saveRoiSettings(roi)
        }

        findViewById<Button>(R.id.buttonUp).setOnClickListener { roiOverlay.moveBy(0f, -0.02f) }
        findViewById<Button>(R.id.buttonDown).setOnClickListener { roiOverlay.moveBy(0f, 0.02f) }
        findViewById<Button>(R.id.buttonLeft).setOnClickListener { roiOverlay.moveBy(-0.02f, 0f) }
        findViewById<Button>(R.id.buttonRight).setOnClickListener { roiOverlay.moveBy(0.02f, 0f) }
        findViewById<Button>(R.id.buttonWidthMinus).setOnClickListener { roiOverlay.adjustWidth(-0.03f) }
        findViewById<Button>(R.id.buttonWidthPlus).setOnClickListener { roiOverlay.adjustWidth(0.03f) }
    }

    private fun ensureCameraPermissionAndStart() {
        if (hasCameraPermission()) {
            if (!maybeLaunchUvcAndReturn()) {
                startOrRestartCamera()
            }
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun maybeLaunchUvcAndReturn(): Boolean {
        val shouldUseUvc =
            (selectedSource == InputSource.USB || selectedSource == InputSource.AUTO) &&
                isUsbVideoDeviceConnected()

        if (!shouldUseUvc || uvcLaunchInProgress) {
            return false
        }

        uvcLaunchInProgress = true
        startActivity(Intent(this, UvcSpectrometerActivity::class.java))
        return true
    }

    private fun startOrRestartCamera() {
        val cameraProvider = cameraProviderFuture.get()
        cameraProvider.unbindAll()

        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }

        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
            val spectrum = extractSpectrum(imageProxy)
            runOnUiThread {
                spectrumView.updateSpectrum(spectrum, 250f, 1000f)
            }
            imageProxy.close()
        }

        val usbSelector = buildUsbSelector(cameraProvider)
        val phoneSelector = CameraSelector.DEFAULT_BACK_CAMERA

        val selectorResult = chooseSelector(selectedSource, usbSelector, phoneSelector)

        if (selectorResult.fallbackToPhone) {
            runOnUiThread {
                Toast.makeText(
                    this,
                    getString(R.string.usb_camera_not_found_fallback),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        try {
            activeCamera = cameraProvider.bindToLifecycle(
                this,
                selectorResult.selector,
                preview,
                analysis
            )
            keepRoiOverlayOnTop()
        } catch (_: Exception) {
            if (selectorResult.selector != phoneSelector) {
                activeCamera = cameraProvider.bindToLifecycle(
                    this,
                    phoneSelector,
                    preview,
                    analysis
                )
                keepRoiOverlayOnTop()
            }
        }
    }

    private fun keepRoiOverlayOnTop() {
        rootFrame.post {
            normalizeSurfaceZOrder(previewContainer)
            syncRoiOverlayToPreviewBounds()
            roiOverlay.bringToFront()
            roiOverlay.visibility = View.VISIBLE
            roiOverlay.invalidate()
            rootFrame.invalidate()
        }
    }

    private fun syncRoiOverlayToPreviewBounds() {
        if (previewContainer.width <= 0 || previewContainer.height <= 0) {
            return
        }

        val rootLocation = IntArray(2)
        val previewLocation = IntArray(2)
        rootFrame.getLocationOnScreen(rootLocation)
        previewContainer.getLocationOnScreen(previewLocation)

        val left = previewLocation[0] - rootLocation[0]
        val top = previewLocation[1] - rootLocation[1]

        val params = roiOverlay.layoutParams as FrameLayout.LayoutParams
        if (
            params.width != previewContainer.width ||
            params.height != previewContainer.height ||
            params.leftMargin != left ||
            params.topMargin != top
        ) {
            params.width = previewContainer.width
            params.height = previewContainer.height
            params.leftMargin = left
            params.topMargin = top
            roiOverlay.layoutParams = params
        }
    }

    private fun normalizeSurfaceZOrder(view: View) {
        if (view is SurfaceView) {
            view.setZOrderOnTop(false)
            view.setZOrderMediaOverlay(false)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                normalizeSurfaceZOrder(view.getChildAt(i))
            }
        }
    }

    private data class SelectorResult(
        val selector: CameraSelector,
        val fallbackToPhone: Boolean
    )

    private fun chooseSelector(
        source: InputSource,
        usbSelector: CameraSelector?,
        phoneSelector: CameraSelector
    ): SelectorResult {
        return when (source) {
            InputSource.USB -> {
                if (usbSelector != null) {
                    SelectorResult(usbSelector, fallbackToPhone = false)
                } else {
                    SelectorResult(phoneSelector, fallbackToPhone = true)
                }
            }
            InputSource.PHONE -> SelectorResult(phoneSelector, fallbackToPhone = false)
            InputSource.AUTO -> {
                if (usbSelector != null) {
                    SelectorResult(usbSelector, fallbackToPhone = false)
                } else {
                    SelectorResult(phoneSelector, fallbackToPhone = false)
                }
            }
        }
    }

    private fun buildUsbSelector(cameraProvider: ProcessCameraProvider): CameraSelector? {
        val usbInfos = cameraProvider.availableCameraInfos.filter { info ->
            isExternalCamera(info)
        }

        if (usbInfos.isEmpty()) {
            return null
        }

        return CameraSelector.Builder()
            .addCameraFilter { available ->
                available.filter { candidate -> usbInfos.contains(candidate) }
            }
            .build()
    }

    private fun isExternalCamera(info: androidx.camera.core.CameraInfo): Boolean {
        val camera2Info = Camera2CameraInfo.from(info)
        val lensFacing = camera2Info
            .getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.LENS_FACING)
        val cameraId = camera2Info.cameraId
        val idLooksExternal = cameraId.contains("external", ignoreCase = true)

        return lensFacing == android.hardware.camera2.CameraMetadata.LENS_FACING_EXTERNAL ||
            idLooksExternal
    }

    private fun isUsbVideoDeviceConnected(): Boolean {
        val usbManager = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        return usbManager.deviceList.values.any { device ->
            if (device.deviceClass == UsbConstants.USB_CLASS_VIDEO) {
                return@any true
            }
            for (i in 0 until device.interfaceCount) {
                if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_VIDEO) {
                    return@any true
                }
            }
            false
        }
    }

    private fun extractSpectrum(imageProxy: ImageProxy): FloatArray {
        val yPlane = imageProxy.planes[0]
        val buffer = yPlane.buffer
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride

        val imageWidth = imageProxy.width
        val imageHeight = imageProxy.height

        val roi = synchronized(latestRoi) { RectF(latestRoi) }

        val left = (roi.left * imageWidth).toInt().coerceIn(0, imageWidth - 1)
        val right = (roi.right * imageWidth).toInt().coerceIn(left + 1, imageWidth)
        val top = (roi.top * imageHeight).toInt().coerceIn(0, imageHeight - 1)
        val bottom = (roi.bottom * imageHeight).toInt().coerceIn(top + 1, imageHeight)

        val roiWidth = max(2, right - left)
        val raw = FloatArray(roiWidth)
        val counts = IntArray(roiWidth)

        for (y in top until bottom) {
            val rowOffset = y * rowStride
            for (x in left until right) {
                val index = rowOffset + x * pixelStride
                if (index >= 0 && index < buffer.limit()) {
                    val luma = buffer.get(index).toInt() and 0xFF
                    val column = x - left
                    raw[column] += luma.toFloat()
                    counts[column] += 1
                }
            }
        }

        for (i in raw.indices) {
            if (counts[i] > 0) {
                raw[i] /= counts[i].toFloat()
            }
        }

        return resample(raw, 320)
    }

    private fun resample(input: FloatArray, targetSize: Int): FloatArray {
        if (input.isEmpty()) {
            return FloatArray(targetSize)
        }
        if (input.size == targetSize) {
            return input
        }

        val output = FloatArray(targetSize)
        for (i in 0 until targetSize) {
            val srcX = i.toFloat() * (input.size - 1).toFloat() / (targetSize - 1).coerceAtLeast(1)
            val x0 = srcX.toInt().coerceIn(0, input.lastIndex)
            val x1 = (x0 + 1).coerceIn(0, input.lastIndex)
            val t = srcX - x0
            output[i] = input[x0] * (1f - t) + input[x1] * t
        }
        return output
    }

    private fun restoreSettings() {
        val centerX = settings.getFloat("roi_center_x", 0.5f)
        val centerY = settings.getFloat("roi_center_y", 0.5f)
        val width = settings.getFloat("roi_width", 0.55f)
        val sourceOrdinal = settings.getInt("input_source", InputSource.AUTO.ordinal)

        selectedSource = InputSource.entries.getOrElse(sourceOrdinal) { InputSource.AUTO }
        spinnerInputSource.setSelection(selectedSource.ordinal, false)

        roiOverlay.setRoi(centerX, centerY, width)
        synchronized(latestRoi) {
            latestRoi.set(roiOverlay.getRoiNormalized())
        }
    }

    private fun saveSourceSetting() {
        settings.edit()
            .putInt("input_source", selectedSource.ordinal)
            .apply()
    }

    private fun saveRoiSettings(roi: RectF) {
        val centerX = (roi.left + roi.right) / 2f
        val centerY = (roi.top + roi.bottom) / 2f
        val width = roi.width()

        settings.edit()
            .putFloat("roi_center_x", centerX)
            .putFloat("roi_center_y", centerY)
            .putFloat("roi_width", width)
            .apply()
    }

    private fun applySystemBarInsets(root: View) {
        val baseLeft = root.paddingLeft
        val baseTop = root.paddingTop
        val baseRight = root.paddingRight
        val baseBottom = root.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                left = baseLeft + systemBars.left,
                top = baseTop + systemBars.top,
                right = baseRight + systemBars.right,
                bottom = baseBottom + systemBars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }
}
