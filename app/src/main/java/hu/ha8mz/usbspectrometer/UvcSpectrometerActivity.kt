package hu.ha8mz.usbspectrometer

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.IntentFilter
import android.content.Intent
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.view.SurfaceView
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.jiangdg.ausbc.CameraClient
import com.jiangdg.ausbc.base.CameraActivity
import com.jiangdg.ausbc.callback.IPreviewDataCallBack
import com.jiangdg.ausbc.camera.CameraUvcStrategy
import com.jiangdg.ausbc.camera.bean.CameraRequest
import com.jiangdg.ausbc.widget.AspectRatioTextureView
import com.jiangdg.ausbc.widget.IAspectRatio
import kotlin.math.max

class UvcSpectrometerActivity : CameraActivity() {

    private lateinit var rootView: View
    private lateinit var rootFrame: FrameLayout
    private lateinit var cameraContainer: ViewGroup
    private lateinit var textureView: AspectRatioTextureView
    private lateinit var roiOverlay: RoiOverlayView
    private lateinit var spectrumView: SpectrumView

    private val latestRoi = RectF(0.2f, 0.39f, 0.8f, 0.61f)
    private val previewWidth = 1280
    private val previewHeight = 720

    private val settings by lazy {
        getSharedPreferences("spectrometer_settings", Context.MODE_PRIVATE)
    }

    private val previewDataCallback = object : IPreviewDataCallBack {
        override fun onPreviewData(
            data: ByteArray?,
            format: IPreviewDataCallBack.DataFormat
        ) {
            if (data == null || data.isEmpty()) return
            val spectrum = extractSpectrum(data, previewWidth, previewHeight)
            runOnUiThread {
                spectrumView.updateSpectrum(spectrum, 250f, 1000f)
            }
        }
    }

    private val _client: CameraClient by lazy {
        val request = CameraRequest.Builder()
            .setPreviewWidth(previewWidth)
            .setPreviewHeight(previewHeight)
            .create()
        val receiverSafeContext = ReceiverFlagWrapper(applicationContext)
        CameraClient.newBuilder(this)
            .setCameraStrategy(CameraUvcStrategy(receiverSafeContext))
            .setCameraRequest(request)
            .setRawImage(true)
            .build()
    }

    override fun getRootView(inflater: LayoutInflater): View {
        rootView = inflater.inflate(R.layout.activity_uvc_spectrometer, null)
        rootFrame = rootView.findViewById(R.id.mainUvc)
        cameraContainer = rootView.findViewById(R.id.uvcPreviewContainer)
        textureView = rootView.findViewById(R.id.uvcTextureView)
        roiOverlay = rootView.findViewById(R.id.uvcRoiOverlay)
        spectrumView = rootView.findViewById(R.id.uvcSpectrumView)
        return rootView
    }

    override fun getCameraView(): IAspectRatio = textureView

    override fun getCameraViewContainer(): ViewGroup = cameraContainer

    override fun getCameraClient(): CameraClient = _client

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _client.addPreviewDataCallBack(previewDataCallback)
        setupRoiControls()
        restoreSettings()
        keepRoiOverlayOnTop()
        cameraContainer.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                if (child != null) {
                    normalizeSurfaceZOrder(child)
                }
                keepRoiOverlayOnTop()
            }

            override fun onChildViewRemoved(parent: View?, child: View?) = Unit
        })
        cameraContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncRoiOverlayToPreviewBounds()
        }
        rootFrame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncRoiOverlayToPreviewBounds()
        }
        applySystemBarInsets(rootView)
    }

    override fun onResume() {
        super.onResume()
        keepRoiOverlayOnTop()
    }

    private fun setupRoiControls() {
        roiOverlay.onRoiChanged = { roi ->
            synchronized(latestRoi) { latestRoi.set(roi) }
            saveRoiSettings(roi)
        }
        rootView.findViewById<Button>(R.id.uvcButtonUp).setOnClickListener { roiOverlay.moveBy(0f, -0.02f) }
        rootView.findViewById<Button>(R.id.uvcButtonDown).setOnClickListener { roiOverlay.moveBy(0f, 0.02f) }
        rootView.findViewById<Button>(R.id.uvcButtonLeft).setOnClickListener { roiOverlay.moveBy(-0.02f, 0f) }
        rootView.findViewById<Button>(R.id.uvcButtonRight).setOnClickListener { roiOverlay.moveBy(0.02f, 0f) }
        rootView.findViewById<Button>(R.id.uvcButtonWidthMinus).setOnClickListener { roiOverlay.adjustWidth(-0.03f) }
        rootView.findViewById<Button>(R.id.uvcButtonWidthPlus).setOnClickListener { roiOverlay.adjustWidth(0.03f) }
    }

    private fun extractSpectrum(
        data: ByteArray,
        imageWidth: Int,
        imageHeight: Int
    ): FloatArray {
        val roi = synchronized(latestRoi) { RectF(latestRoi) }

        val left = (roi.left * imageWidth).toInt().coerceIn(0, imageWidth - 1)
        val right = (roi.right * imageWidth).toInt().coerceIn(left + 1, imageWidth)
        val top = (roi.top * imageHeight).toInt().coerceIn(0, imageHeight - 1)
        val bottom = (roi.bottom * imageHeight).toInt().coerceIn(top + 1, imageHeight)

        val roiWidth = max(2, right - left)
        val raw = FloatArray(roiWidth)
        val counts = IntArray(roiWidth)

        // NV21: Y plane first, so luma at y*imageWidth+x
        for (y in top until bottom) {
            for (x in left until right) {
                val index = y * imageWidth + x
                if (index in data.indices) {
                    raw[x - left] += (data[index].toInt() and 0xFF).toFloat()
                    counts[x - left]++
                }
            }
        }

        for (i in raw.indices) {
            if (counts[i] > 0) raw[i] /= counts[i].toFloat()
        }

        return resample(raw, 320)
    }

    private fun resample(input: FloatArray, targetSize: Int): FloatArray {
        if (input.isEmpty()) return FloatArray(targetSize)
        if (input.size == targetSize) return input
        val output = FloatArray(targetSize)
        for (i in 0 until targetSize) {
            val srcX = i.toFloat() * (input.size - 1).toFloat() / (targetSize - 1).coerceAtLeast(1)
            val x0 = srcX.toInt().coerceIn(0, input.lastIndex)
            val x1 = (x0 + 1).coerceIn(0, input.lastIndex)
            output[i] = input[x0] * (1f - (srcX - x0)) + input[x1] * (srcX - x0)
        }
        return output
    }

    private fun restoreSettings() {
        val centerX = settings.getFloat("roi_center_x", 0.5f)
        val centerY = settings.getFloat("roi_center_y", 0.5f)
        val width = settings.getFloat("roi_width", 0.55f)
        roiOverlay.setRoi(centerX, centerY, width)
        synchronized(latestRoi) { latestRoi.set(roiOverlay.getRoiNormalized()) }
    }

    private fun saveRoiSettings(roi: RectF) {
        settings.edit()
            .putFloat("roi_center_x", (roi.left + roi.right) / 2f)
            .putFloat("roi_center_y", (roi.top + roi.bottom) / 2f)
            .putFloat("roi_width", roi.width())
            .apply()
    }

    private fun applySystemBarInsets(root: View) {
        val baseTop = root.paddingTop
        val baseBottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                left = root.paddingLeft + bars.left,
                top = baseTop + bars.top,
                right = root.paddingRight + bars.right,
                bottom = baseBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun keepRoiOverlayOnTop() {
        rootFrame.post {
            normalizeSurfaceZOrder(cameraContainer)
            syncRoiOverlayToPreviewBounds()
            roiOverlay.bringToFront()
            roiOverlay.visibility = View.VISIBLE
            roiOverlay.invalidate()
            rootFrame.invalidate()
        }
    }

    private fun syncRoiOverlayToPreviewBounds() {
        if (cameraContainer.width <= 0 || cameraContainer.height <= 0) {
            return
        }

        val rootLocation = IntArray(2)
        val previewLocation = IntArray(2)
        rootFrame.getLocationOnScreen(rootLocation)
        cameraContainer.getLocationOnScreen(previewLocation)

        val left = previewLocation[0] - rootLocation[0]
        val top = previewLocation[1] - rootLocation[1]

        val params = roiOverlay.layoutParams as FrameLayout.LayoutParams
        if (
            params.width != cameraContainer.width ||
            params.height != cameraContainer.height ||
            params.leftMargin != left ||
            params.topMargin != top
        ) {
            params.width = cameraContainer.width
            params.height = cameraContainer.height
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

    /** Wraps a Context so that registerReceiver() without flags adds RECEIVER_NOT_EXPORTED
     *  on Android 13+, fixing pre-API-33 libraries like AUSBC/USBMonitor. */
    private class ReceiverFlagWrapper(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context {
            // Keep the wrapper active when libraries call context.applicationContext.
            return this
        }

        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                super.registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                super.registerReceiver(receiver, filter)
            }
        }

        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        override fun registerReceiver(
            receiver: BroadcastReceiver?,
            filter: IntentFilter,
            broadcastPermission: String?,
            scheduler: Handler?
        ): Intent? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                super.registerReceiver(
                    receiver,
                    filter,
                    broadcastPermission,
                    scheduler,
                    RECEIVER_NOT_EXPORTED
                )
            } else {
                super.registerReceiver(receiver, filter, broadcastPermission, scheduler)
            }
        }
    }
}
