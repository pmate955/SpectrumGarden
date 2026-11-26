package hu.ha8mz.usbspectrometer.spectrum

import java.nio.ByteBuffer

/**
 * Turns camera frames into a spectrum:
 * 1. averages the rows of the ROI column by column (luma plane, optionally mirrored),
 * 2. smooths along the wavelength axis (Gaussian, strength = [ProcessingSettings.filter]),
 * 3. smooths over time with separate rising / falling speeds,
 * 4. finds peaks.
 *
 * [process] is called on the camera thread; settings may be changed from any thread.
 * Pure Kotlin so it can be unit tested on the JVM.
 */
class SpectrumProcessor {

    @Volatile var roi: Roi = Roi()
    @Volatile var flipHorizontal: Boolean = true
    @Volatile var settings: ProcessingSettings = ProcessingSettings()

    @Volatile private var resetRequested = false

    private val smoother = GaussianSmoother()
    private var raw = FloatArray(0)
    private var filtered = FloatArray(0)
    private var clippedCounts = IntArray(0)
    private var accumulated: FloatArray? = null
    private var accumulatedKey: RoiPixels? = null

    /** Discards the time-averaged history (e.g. after changing the light source). */
    fun resetHistory() {
        resetRequested = true
    }

    /**
     * @param luma luma plane (row-major, one byte per pixel, rows of [width] bytes)
     * @return the processed spectrum, or null if the frame is unusable
     */
    fun process(luma: ByteBuffer, width: Int, height: Int): SpectrumFrame? {
        if (width < 4 || height < 1 || luma.limit() < width * height) return null
        val px = roi.toPixels(width, height)
        val settings = settings
        val n = px.width

        if (raw.size != n) {
            raw = FloatArray(n)
            filtered = FloatArray(n)
            clippedCounts = IntArray(n)
        }
        averageColumns(luma, width, px, flipHorizontal, raw, clippedCounts)
        val minClipped = minClippedPixels(px.height)
        val clipped = BooleanArray(n) { clippedCounts[it] >= minClipped }

        smoother.smooth(raw, filterSigma(settings.filter), filtered)

        var acc = accumulated
        if (acc == null || accumulatedKey != px || resetRequested) {
            resetRequested = false
            acc = filtered.copyOf()
            accumulated = acc
            accumulatedKey = px
        } else {
            val rise = speedToAlpha(settings.risingSpeed)
            val fall = speedToAlpha(settings.fallingSpeed)
            for (i in acc.indices) {
                val target = filtered[i]
                val alpha = if (target > acc[i]) rise else fall
                acc[i] += alpha * (target - acc[i])
            }
        }

        val values = acc.copyOf()
        val peaks = if (settings.showPeaks) {
            findPeaks(values).map { Peak(px.x0 + it, values[it], px.x0 + it + parabolicOffset(values, it)) }
        } else {
            emptyList()
        }
        return SpectrumFrame(values, px.x0, peaks, clipped)
    }

    /**
     * Finds the brightest horizontal band in the frame and returns a ROI around it:
     * a thin slice through the middle of the band, spanning the columns where light is present.
     */
    fun locateBand(luma: ByteBuffer, width: Int, height: Int): Roi? {
        if (width < 4 || height < 4 || luma.limit() < width * height) return null

        val rowSums = FloatArray(height)
        for (y in 0 until height) {
            var sum = 0L
            val row = y * width
            var x = 0
            while (x < width) {
                sum += luma.get(row + x).toInt() and 0xFF
                x += 2
            }
            rowSums[y] = sum.toFloat()
        }
        val background = rowSums.sorted()[height / 2]
        val peakRow = rowSums.indices.maxBy { rowSums[it] }
        val peakSignal = rowSums[peakRow] - background
        if (peakSignal <= 0f) return null

        // Rows brighter than half of the peak (above background) form the band.
        val threshold = background + peakSignal / 2f
        var top = peakRow
        while (top > 0 && rowSums[top - 1] >= threshold) top--
        var bottom = peakRow
        while (bottom < height - 1 && rowSums[bottom + 1] >= threshold) bottom++
        val bandCenter = (top + bottom) / 2
        val bandRows = bottom - top + 1
        // Read only the central half of the band, where the intensity is most uniform.
        val sliceRows = (bandRows / 2).coerceAtLeast(MIN_LOCATED_ROWS)

        val y0 = (bandCenter - sliceRows / 2).coerceIn(0, height - sliceRows)
        val columnSums = FloatArray(width)
        for (y in y0 until y0 + sliceRows) {
            val row = y * width
            for (x in 0 until width) columnSums[x] += (luma.get(row + x).toInt() and 0xFF).toFloat()
        }
        val colBackground = columnSums.sorted()[width / 2]
        val colPeak = columnSums.max() - colBackground
        if (colPeak <= 0f) return null
        val colThreshold = colBackground + colPeak * 0.03f
        var first = columnSums.indexOfFirst { it >= colThreshold }
        var last = columnSums.indexOfLast { it >= colThreshold }
        if (first < 0 || last <= first) return null
        val margin = (width * 0.02f).toInt()
        first = (first - margin).coerceAtLeast(0)
        last = (last + margin).coerceAtMost(width - 1)

        // Column indices are raw; convert to display coordinates.
        val (displayStart, displayEnd) = if (flipHorizontal) {
            (width - 1 - last) to (width - first)
        } else {
            first to (last + 1)
        }
        return Roi(
            startX = displayStart / width.toFloat(),
            endX = displayEnd / width.toFloat(),
            centerY = (y0 + sliceRows / 2f) / height,
            height = sliceRows / height.toFloat(),
        ).normalized()
    }

    private companion object {
        const val MIN_LOCATED_ROWS = 4
        const val SATURATION_VALUE = 250

        /**
         * A column counts as clipped only if at least 2 of its pixels (or 2 % of the rows) are
         * saturated, so a single hot pixel or MJPEG artefact does not raise the warning.
         */
        fun minClippedPixels(rows: Int): Int =
            if (rows <= 3) 1 else maxOf(2, kotlin.math.ceil(rows * 0.02).toInt())

        /** Filter 0..100 maps to a Gaussian sigma of 0..8 samples. */
        fun filterSigma(filter: Int): Float = filter.coerceIn(0, 100) / 100f * 8f

        /** Speed 1..100 maps to an exponential smoothing factor; 100 means no smoothing. */
        fun speedToAlpha(speed: Int): Float {
            val s = speed.coerceIn(1, 100) / 100f
            return s * s
        }

        /** Column averages of the ROI rows, plus the number of saturated pixels per column. */
        fun averageColumns(
            luma: ByteBuffer,
            width: Int,
            px: RoiPixels,
            flip: Boolean,
            out: FloatArray,
            clippedCounts: IntArray,
        ) {
            out.fill(0f)
            clippedCounts.fill(0)
            for (y in px.y0 until px.y1) {
                val row = y * width
                for (i in 0 until px.width) {
                    val displayX = px.x0 + i
                    val rawX = if (flip) width - 1 - displayX else displayX
                    val v = luma.get(row + rawX).toInt() and 0xFF
                    if (v >= SATURATION_VALUE) clippedCounts[i]++
                    out[i] += v.toFloat()
                }
            }
            val rows = px.height.toFloat()
            for (i in out.indices) out[i] /= rows
        }
    }
}
