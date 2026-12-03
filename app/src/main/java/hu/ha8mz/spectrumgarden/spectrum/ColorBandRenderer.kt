package hu.ha8mz.spectrumgarden.spectrum

import androidx.compose.ui.graphics.toArgb
import java.nio.ByteBuffer

/**
 * The camera image around the ROI, colorized as if the sensor saw color: every column gets the
 * color of its (calibrated) wavelength, scaled by the pixel brightness.
 *
 * Columns are the ROI columns in display order (one output column per image column), so column
 * `i` of the output belongs to spectrum sample `i`. Rows are exactly the ROI rows (the region the
 * spectrum is read from), sampled down to at most [MAX_ROWS] rows; the view stretches them to its
 * height.
 *
 * Pure Kotlin, so it can be unit tested on the JVM; the caller wraps the pixels into a bitmap.
 */
class ColorBandRenderer {

    private var lut = IntArray(0)
    private var lutKey: Any? = null

    /** Output size for a frame; the pixel array passed to [render] must hold width × height ints. */
    fun outputSize(roi: Roi, width: Int, height: Int): Pair<Int, Int> {
        val (px, rows) = bandRows(roi, width, height)
        return px.width to minOf(rows.last - rows.first + 1, MAX_ROWS)
    }

    /**
     * Fills [out] (ARGB, row-major, [outputSize] wide and high) from the luma plane.
     * Each pixel's brightness is (luma − offset[column]) × [gain], clamped to 0..255.
     *
     * @param offset per ROI column, subtracted before scaling (the dark frame); null: none
     * @param hold peak hold: per output pixel, the highest sensor value seen so far (updated in
     *   place, and used instead of the frame's value); null: no hold. Use [newHold] to create it.
     * @return the absolute display column of the first output column
     */
    fun render(
        luma: ByteBuffer,
        width: Int,
        height: Int,
        roi: Roi,
        flip: Boolean,
        calibration: Calibration,
        out: IntArray,
        gain: Float = 1f,
        offset: FloatArray? = null,
        hold: IntArray? = null,
    ): Int {
        val (px, rows) = bandRows(roi, width, height)
        val outW = px.width
        val bandRows = rows.last - rows.first + 1
        val outH = minOf(bandRows, MAX_ROWS)
        require(out.size >= outW * outH) { "Output buffer too small" }
        val columnOffset = offset?.takeIf { it.size == outW }
        val held = hold?.takeIf { it.size >= outW * outH }

        val key = LutKey(calibration, px.x0, px.x1, flip, width)
        if (key != lutKey) {
            lut = IntArray(outW) { i ->
                wavelengthToColor(calibration.nmAtDisplay((px.x0 + i).toFloat(), flip, width)).toArgb()
            }
            lutKey = key
        }

        for (r in 0 until outH) {
            // Nearest row of the band; the middle output row lands on the middle of the band.
            val y = rows.first + ((r + 0.5f) * bandRows / outH).toInt().coerceIn(0, bandRows - 1)
            val rowStart = y * width
            val outRow = r * outW
            for (i in 0 until outW) {
                val displayX = px.x0 + i
                val rawX = if (flip) width - 1 - displayX else displayX
                var sensor = luma.get(rowStart + rawX).toInt() and 0xFF
                if (held != null) {
                    if (held[outRow + i] > sensor) sensor = held[outRow + i] else held[outRow + i] = sensor
                }
                val v = if (gain == 1f && columnOffset == null) {
                    sensor
                } else {
                    ((sensor - (columnOffset?.get(i) ?: 0f)) * gain).toInt().coerceIn(0, 255)
                }
                val c = lut[i]
                val red = ((c shr 16) and 0xFF) * v / 255
                val green = ((c shr 8) and 0xFF) * v / 255
                val blue = (c and 0xFF) * v / 255
                out[outRow + i] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }
        return px.x0
    }

    /** An empty peak hold buffer for [render] (all zero, so the first frame fills it). */
    fun newHold(roi: Roi, width: Int, height: Int): IntArray {
        val (w, h) = outputSize(roi, width, height)
        return IntArray(w * h)
    }

    private data class LutKey(val calibration: Calibration, val x0: Int, val x1: Int, val flip: Boolean, val width: Int)

    companion object {
        /** Rows are sampled down to at most this many. */
        const val MAX_ROWS = 64

        /** The ROI columns and rows. */
        internal fun bandRows(roi: Roi, width: Int, height: Int): Pair<RoiPixels, IntRange> {
            val px = roi.toPixels(width, height)
            return px to (px.y0 until px.y1)
        }
    }
}
