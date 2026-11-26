package hu.ha8mz.usbspectrometer.usb

import android.util.Log
import com.serenegiant.usb.UVCCamera
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Exposure control for [UVCCamera]. The 3.2.5 library implements the native UVC exposure calls
 * but keeps them private, so they are reached through reflection.
 *
 * UVC exposure modes (bitmask): 1 = manual, 2 = auto, 4 = shutter priority, 8 = aperture priority.
 * Absolute exposure time is in units of 100 µs.
 */
internal class UvcExposure(private val camera: UVCCamera) {

    private val nativePtr: Long get() = ptrField.getLong(camera)

    fun readRange(): ExposureRange? = runCatching {
        // Makes the native side query which controls the camera supports; the limit query
        // below silently does nothing until that has happened.
        camera.updateCameraParams()
        val result = updateLimit.invoke(camera, nativePtr)
        val min = field("mExposureMin").getInt(camera)
        val max = field("mExposureMax").getInt(camera)
        val def = field("mExposureDef").getInt(camera)
        val ctrlSupports = field("mControlSupports").getLong(camera)
        Log.i(TAG, "Exposure limit result=$result min=$min max=$max def=$def ctrlSupports=0x${ctrlSupports.toString(16)}")
        if (max > min) ExposureRange(min.coerceAtLeast(1), max, def) else null
    }.onFailure { Log.w(TAG, "Reading exposure limits failed", it) }.getOrNull()

    fun setAuto(auto: Boolean) {
        runCatching {
            if (auto) {
                // Most webcams only offer aperture priority as their "auto" mode.
                setMode.invoke(null, nativePtr, MODE_APERTURE_PRIORITY)
                if (getMode.invoke(null, nativePtr) as Int != MODE_APERTURE_PRIORITY) {
                    setMode.invoke(null, nativePtr, MODE_AUTO)
                }
            } else {
                setMode.invoke(null, nativePtr, MODE_MANUAL)
            }
        }.onFailure { Log.w(TAG, "Setting exposure mode failed", it) }
    }

    fun setExposure(value: Int) {
        runCatching { setAbs.invoke(null, nativePtr, value) }
            .onFailure { Log.w(TAG, "Setting exposure failed", it) }
    }

    private companion object {
        const val TAG = "UvcExposure"
        const val MODE_MANUAL = 1
        const val MODE_AUTO = 2
        const val MODE_APERTURE_PRIORITY = 8

        private val cls = UVCCamera::class.java
        private val J = java.lang.Long.TYPE
        private val I = Integer.TYPE

        val ptrField: Field by lazy { cls.getDeclaredField("mNativePtr").apply { isAccessible = true } }
        val updateLimit: Method by lazy { method("nativeUpdateExposureLimit", J) }
        val setMode: Method by lazy { method("nativeSetExposureMode", J, I) }
        val getMode: Method by lazy { method("nativeGetExposureMode", J) }
        val setAbs: Method by lazy { method("nativeSetExposure", J, I) }
        fun method(name: String, vararg params: Class<*>): Method =
            cls.getDeclaredMethod(name, *params).apply { isAccessible = true }

        fun field(name: String): Field = cls.getDeclaredField(name).apply { isAccessible = true }
    }
}
