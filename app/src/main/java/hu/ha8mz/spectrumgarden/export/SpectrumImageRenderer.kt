package hu.ha8mz.spectrumgarden.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.spectrum.DisplayMode
import hu.ha8mz.spectrumgarden.spectrum.formatTick
import hu.ha8mz.spectrumgarden.spectrum.formatValue
import hu.ha8mz.spectrumgarden.spectrum.identifyLines
import hu.ha8mz.spectrumgarden.ui.components.candidatesText
import hu.ha8mz.spectrumgarden.ui.components.chartLabel
import hu.ha8mz.spectrumgarden.ui.components.speciesSuffix
import hu.ha8mz.spectrumgarden.ui.components.titleRes
import hu.ha8mz.spectrumgarden.ui.components.MarkerColor
import hu.ha8mz.spectrumgarden.spectrum.isMultipleOf
import hu.ha8mz.spectrumgarden.spectrum.niceStep
import hu.ha8mz.spectrumgarden.spectrum.wavelengthToColor
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.ceil

/** Draws a spectrum snapshot as a self-contained image (header, chart, axes, peak list). */
class SpectrumImageRenderer(private val context: Context) {

    fun render(s: ExportSnapshot, width: Int = 1920, height: Int = 1080): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)

        drawHeader(canvas, s)

        val band = s.colorBand
        // The color band goes below the x labels; the plot gets shorter to make room.
        val bandSpace = if (band != null) BAND_SPACE else 0f
        val plot = RectF(150f, 200f, width - 60f, height - 150f - bandSpace)
        val xStart = s.axisValue(s.frame.firstPixel.toFloat())
        val xEnd = s.axisValue(s.frame.lastPixel.toFloat())
        val yMax = s.yScale.max.coerceAtLeast(1e-6f)
        fun xOf(x: Float) = plot.left + (x - xStart) / (xEnd - xStart) * plot.width()
        fun yOf(v: Float) = plot.bottom - (v / yMax).coerceIn(0f, 1f) * plot.height()

        drawGrid(canvas, plot, s, xStart, xEnd, ::xOf, ::yOf)
        drawClipped(canvas, plot, s)
        drawCurve(canvas, plot, s.frame.values, ::yOf, fillWith = s.wavelengths)
        val reference = s.frame.reference
        if (reference != null && s.frame.mode == DisplayMode.Intensity) {
            drawCurve(canvas, plot, reference, ::yOf, fillWith = null, stroke = referencePaint)
        }
        drawKnownLines(canvas, plot, s, ::xOf)
        val markerLabels = layoutMarkerLabels(plot, s, ::xOf)
        val lineLabels = layoutKnownLineLabels(plot, s, ::xOf)
        for ((text, rect) in lineLabels) {
            canvas.drawRoundRect(rect, 6f, 6f, labelBackgroundPaint)
            canvas.drawText(text, rect.left + 6f, rect.bottom - 8f, knownLineTextPaint)
        }
        drawPeaks(canvas, plot, s, ::xOf, ::yOf, avoid = markerLabels.map { it.second } + lineLabels.map { it.second })
        drawMarkers(canvas, plot, s, ::xOf, ::yOf, markerLabels)
        if (band != null) drawColorBand(canvas, plot, s, band)
        drawFooter(canvas, plot, s, offset = bandSpace)
        return bitmap
    }

    private fun drawHeader(canvas: Canvas, s: ExportSnapshot) {
        val title = context.getString(R.string.app_name)
        canvas.drawText(title, 60f, 82f, titlePaint)
        val label = s.label.trim().replace(Regex("\\s+"), " ")
        if (label.isNotEmpty()) {
            val x = 60f + titlePaint.measureText(title)
            val text = "  ·  " + ellipsize(label, labelTitlePaint, canvas.width - 60f - x - labelTitlePaint.measureText("  ·  "))
            canvas.drawText(text, x, 82f, labelTitlePaint)
        }
        val time = s.timestamp.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM))
        val exposure = s.exposureMs?.let { "%.1f ms".format(it) } ?: context.getString(R.string.export_exposure_auto)
        val details = listOf(
            time,
            "${s.deviceName} · ${s.imageWidth}×${s.imageHeight} ${s.streamFormat}",
            context.getString(R.string.export_exposure, exposure),
        ).joinToString("   ·   ")
        canvas.drawText(details, 60f, 130f, subtitlePaint)

        val cal = s.calibration
        val calText = if (cal != null && s.isCalibrated && s.dispersion != null) {
            context.getString(
                R.string.export_calibration,
                "%.3f".format(s.dispersion),
                "%.2f".format(cal.fit.rmsError),
                cal.points.size,
            )
        } else {
            context.getString(R.string.export_uncalibrated)
        }
        val extras = buildList {
            add(context.getString(modeLabel(s.frame.mode)))
            if (s.frame.peakHold) add(context.getString(R.string.export_peak_hold))
            if (s.frame.darkApplied) add(context.getString(R.string.export_dark_subtracted))
            if (s.lineSets.isNotEmpty()) {
                add(context.getString(R.string.export_line_sets, s.lineSets.joinToString(", ") { context.getString(it.titleRes) }))
            }
        }.joinToString("   ·   ")
        canvas.drawText("$calText   ·   $extras", 60f, 170f, if (s.isCalibrated) subtitlePaint else warningPaint)
    }

    /** [text] shortened with "…" to fit [maxWidth] pixels. */
    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) + paint.measureText("…") > maxWidth) end--
        return text.substring(0, end).trimEnd() + "…"
    }

    private fun drawGrid(
        canvas: Canvas,
        plot: RectF,
        s: ExportSnapshot,
        xStart: Float,
        xEnd: Float,
        xOf: (Float) -> Float,
        yOf: (Float) -> Float,
    ) {
        for ((value, label) in s.yScale.ticks) {
            val y = yOf(value)
            canvas.drawLine(plot.left, y, plot.right, y, if (value == 0f) gridMajorPaint else gridPaint)
            canvas.drawText(label, plot.left - 16f - labelPaint.measureText(label), y + 10f, labelPaint)
        }

        val major = niceStep((xEnd - xStart) / 10f)
        val minor = major / 5f
        var x = ceil(xStart / minor) * minor
        while (x <= xEnd) {
            val px = xOf(x)
            val isMajor = isMultipleOf(x, major)
            canvas.drawLine(px, plot.top, px, plot.bottom, if (isMajor) gridMajorPaint else gridPaint)
            if (isMajor) {
                val label = formatTick(x)
                canvas.drawText(label, px - labelPaint.measureText(label) / 2f, plot.bottom + 36f, labelPaint)
            }
            x += minor
        }
    }

    /** Draws a curve with gaps at NaN samples; fills below it when [fillWith] (or neutral) applies. */
    private fun drawCurve(
        canvas: Canvas,
        plot: RectF,
        values: FloatArray,
        yOf: (Float) -> Float,
        fillWith: FloatArray?,
        stroke: Paint = linePaint,
    ) {
        val last = values.lastIndex
        if (last < 1) return
        fun sx(i: Int) = plot.left + plot.width() * i / last

        val fill = if (stroke === linePaint) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = if (fillWith != null) {
                    val stops = 128
                    val colors = IntArray(stops) { k ->
                        wavelengthToColor(fillWith[(k.toFloat() / (stops - 1) * last).toInt()]).toArgb()
                    }
                    LinearGradient(plot.left, 0f, plot.right, 0f, colors, null, Shader.TileMode.CLAMP)
                } else {
                    LinearGradient(0f, plot.top, 0f, plot.bottom, NEUTRAL_TOP, NEUTRAL_BOTTOM, Shader.TileMode.CLAMP)
                }
            }
        } else {
            null
        }

        var i = 0
        while (i <= last) {
            if (values[i].isNaN()) { i++; continue }
            var j = i
            while (j + 1 <= last && !values[j + 1].isNaN()) j++
            if (j > i) {
                val line = Path().apply {
                    moveTo(sx(i), yOf(values[i]))
                    for (k in i + 1..j) lineTo(sx(k), yOf(values[k]))
                }
                if (fill != null) {
                    val area = Path(line).apply {
                        lineTo(sx(j), plot.bottom)
                        lineTo(sx(i), plot.bottom)
                        close()
                    }
                    canvas.drawPath(area, fill)
                }
                canvas.drawPath(line, stroke)
            }
            i = j + 1
        }
    }

    private fun drawClipped(canvas: Canvas, plot: RectF, s: ExportSnapshot) {
        val clipped = s.frame.clipped
        if (clipped.size < 2) return
        val step = plot.width() / (clipped.size - 1)
        var i = 0
        while (i < clipped.size) {
            if (!clipped[i]) { i++; continue }
            var j = i
            while (j + 1 < clipped.size && clipped[j + 1]) j++
            val left = (plot.left + step * i - step / 2f).coerceAtLeast(plot.left)
            val right = maxOf((plot.left + step * j + step / 2f).coerceAtMost(plot.right), left + 3f)
            canvas.drawRect(left, plot.top, right, plot.bottom, clippedBandPaint)
            canvas.drawRect(left, plot.top, right, plot.top + 8f, clippedStripPaint)
            i = j + 1
        }
    }

    private fun drawPeaks(
        canvas: Canvas,
        plot: RectF,
        s: ExportSnapshot,
        xOf: (Float) -> Float,
        yOf: (Float) -> Float,
        avoid: List<RectF>,
    ) {
        val placed = ArrayList<RectF>()
        for ((peak, axis) in s.peakAxisValues()) {
            if (peak.value.isNaN()) continue
            val x = xOf(axis)
            val y = yOf(peak.value)
            canvas.drawLine(x, y, x, plot.bottom, peakLinePaint)
            val label = "%.0f".format(axis) + speciesSuffix(identifyLines(axis, s.knownLines))
            val w = peakTextPaint.measureText(label) + 16f
            val h = 40f
            val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
            val top = (y - h - 8f).coerceAtLeast(plot.top)
            val rect = RectF(left, top, left + w, top + h)
            // Move below marker labels in the way.
            while (true) {
                val blocker = avoid.firstOrNull { RectF.intersects(it, rect) } ?: break
                rect.offsetTo(left, blocker.bottom + 4f)
            }
            if (rect.bottom > plot.bottom || placed.any { RectF.intersects(it, rect) }) continue
            placed.add(rect)
            canvas.drawRoundRect(rect, 8f, 8f, labelBackgroundPaint)
            canvas.drawText(label, rect.left + 8f, rect.top + 30f, peakTextPaint)
        }
    }

    private fun markerLabel(s: ExportSnapshot, pixel: Float): String {
        val unit = if (s.isCalibrated) " nm" else " px"
        val position = (if (s.isCalibrated) "%.1f" else "%.0f").format(s.axisValue(pixel))
        val candidates = if (s.isCalibrated) candidatesText(identifyLines(s.axisValue(pixel), s.knownLines)) else null
        return position + unit + " · " + formatValue(s.frame.mode, s.valueAt(pixel)) + (candidates?.let { " · $it" } ?: "")
    }

    /** Known lines of the active sets: thin dashed lines over the whole plot height. */
    private fun drawKnownLines(canvas: Canvas, plot: RectF, s: ExportSnapshot, xOf: (Float) -> Float) {
        for (line in s.knownLines) {
            val x = xOf(line.nm)
            if (x < plot.left || x > plot.right) continue
            canvas.drawLine(x, plot.top, x, plot.bottom, knownLinePaint)
        }
    }

    /**
     * Labels of the known lines in up to [KNOWN_LINE_ROWS] rows above the bottom of the plot:
     * "Na D2 589.0" where it fits, else "Na D2", else none.
     */
    private fun layoutKnownLineLabels(plot: RectF, s: ExportSnapshot, xOf: (Float) -> Float): List<Pair<String, RectF>> {
        val placed = ArrayList<Pair<String, RectF>>()
        val h = 34f
        val gap = 4f
        for (line in s.knownLines) {
            val x = xOf(line.nm)
            if (x < plot.left || x > plot.right) continue
            for (text in listOf(line.chartLabel(), line.label).distinct()) {
                val w = knownLineTextPaint.measureText(text) + 12f
                val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
                val rect = (0 until KNOWN_LINE_ROWS)
                    .map { row -> val bottom = plot.bottom - gap - row * (h + gap); RectF(left, bottom - h, left + w, bottom) }
                    .firstOrNull { r ->
                        r.top >= plot.top && placed.none { (_, p) -> RectF.intersects(RectF(p).apply { inset(-gap, -gap) }, r) }
                    }
                if (rect != null) {
                    placed.add(text to rect)
                    break
                }
            }
        }
        return placed
    }

    /** Label boxes of the user markers along the top of the plot, stacked where they would overlap. */
    private fun layoutMarkerLabels(plot: RectF, s: ExportSnapshot, xOf: (Float) -> Float): List<Pair<Float, RectF>> {
        val placed = ArrayList<Pair<Float, RectF>>()
        val h = 40f
        for (pixel in s.markers) {
            val x = xOf(s.axisValue(pixel))
            val w = markerTextPaint.measureText(markerLabel(s, pixel)) + 16f
            val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
            val rect = RectF(left, plot.top + 4f, left + w, plot.top + 4f + h)
            while (placed.any { RectF.intersects(it.second, rect) } && rect.bottom + h < plot.bottom) rect.offset(0f, h + 6f)
            placed.add(pixel to rect)
        }
        return placed
    }

    /** User markers: line, dot on the curve and "position · value" label. */
    private fun drawMarkers(
        canvas: Canvas,
        plot: RectF,
        s: ExportSnapshot,
        xOf: (Float) -> Float,
        yOf: (Float) -> Float,
        labels: List<Pair<Float, RectF>>,
    ) {
        for ((pixel, _) in labels) {
            val x = xOf(s.axisValue(pixel))
            canvas.drawLine(x, plot.top, x, plot.bottom, markerLinePaint)
            val value = s.valueAt(pixel)
            if (!value.isNaN()) {
                canvas.drawCircle(x, yOf(value), 10f, labelBackgroundPaint)
                canvas.drawCircle(x, yOf(value), 7f, markerDotPaint)
            }
        }
        for ((pixel, rect) in labels) {
            canvas.drawRoundRect(rect, 8f, 8f, labelBackgroundPaint)
            canvas.drawRoundRect(rect, 8f, 8f, markerFramePaint)
            canvas.drawText(markerLabel(s, pixel), rect.left + 8f, rect.top + 30f, markerTextPaint)
        }
    }

    /** The colorized camera band, each column under its place on the x axis. */
    private fun drawColorBand(canvas: Canvas, plot: RectF, s: ExportSnapshot, band: Bitmap) {
        val last = s.frame.values.lastIndex
        if (last < 1) return
        fun xOfPixel(p: Float) = plot.left + (p - s.frame.firstPixel) / last * plot.width()
        val top = plot.bottom + BAND_TOP
        val dst = RectF(
            xOfPixel(s.colorBandFirstPixel - 0.5f),
            top,
            xOfPixel(s.colorBandFirstPixel + band.width - 0.5f),
            top + BAND_HEIGHT,
        )
        canvas.save()
        canvas.clipRect(plot.left, top, plot.right, top + BAND_HEIGHT)
        canvas.drawRect(plot.left, top, plot.right, top + BAND_HEIGHT, bandBackgroundPaint)
        canvas.drawBitmap(band, null, dst, bandPaint)
        canvas.restore()
    }

    private fun drawFooter(canvas: Canvas, plot: RectF, s: ExportSnapshot, offset: Float) {
        val axisTitle = context.getString(if (s.isCalibrated) R.string.export_axis_nm else R.string.export_axis_px)
        canvas.drawText(axisTitle, plot.centerX() - subtitlePaint.measureText(axisTitle) / 2f, plot.bottom + offset + 84f, subtitlePaint)

        val unit = if (s.isCalibrated) " nm" else " px"
        val peaks = s.peakAxisValues().map { it.second }.sorted().joinToString(", ") { "%.1f".format(it) }
        if (peaks.isNotEmpty()) {
            val label = if (s.frame.mode == DisplayMode.Transmission) R.string.export_dips else R.string.export_peaks
            canvas.drawText(context.getString(label, peaks + unit), 60f, plot.bottom + offset + 128f, labelPaint)
        }
        if (s.frame.saturated) {
            val text = context.getString(R.string.camera_saturated)
            canvas.drawText(text, plot.right - warningPaint.measureText(text), plot.bottom + offset + 128f, warningPaint)
        }
    }

    private fun modeLabel(mode: DisplayMode): Int = when (mode) {
        DisplayMode.Intensity -> R.string.mode_intensity
        DisplayMode.Transmission -> R.string.mode_transmission
        DisplayMode.Absorbance -> R.string.mode_absorbance
    }

    private companion object {
        val BACKGROUND = Color.parseColor("#0D1117")

        /** Color band: distance from the plot bottom (below the x labels), height, and the room it takes. */
        const val BAND_TOP = 52f
        const val BAND_HEIGHT = 90f
        const val BAND_SPACE = BAND_TOP + BAND_HEIGHT - 30f
        val NEUTRAL_TOP = Color.argb(140, 143, 163, 191)
        val NEUTRAL_BOTTOM = Color.argb(30, 143, 163, 191)
        val AMBER = Color.parseColor("#FFA726")
        val CYAN = Color.parseColor("#4DD0E1")
        val MARKER = MarkerColor.toArgb()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6EDF3"); textSize = 48f; typeface = Typeface.DEFAULT_BOLD
        }
        val labelTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D4E0"); textSize = 48f }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9AA7B8"); textSize = 30f }
        val warningPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AMBER; textSize = 30f }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8592A3"); textSize = 28f }
        val gridPaint = Paint().apply { color = Color.parseColor("#222B37"); strokeWidth = 2f }
        val gridMajorPaint = Paint().apply { color = Color.parseColor("#2E3948"); strokeWidth = 2f }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6EDF3"); style = Paint.Style.STROKE; strokeWidth = 3f
            strokeJoin = Paint.Join.ROUND
        }
        val referencePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CYAN; style = Paint.Style.STROKE; strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(16f, 10f), 0f)
        }
        val peakLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AMBER; alpha = 140; strokeWidth = 2f; pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        val peakTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AMBER; textSize = 28f; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val markerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MARKER; alpha = 220; strokeWidth = 3f }
        val markerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MARKER }
        val markerFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MARKER; alpha = 150; style = Paint.Style.STROKE; strokeWidth = 2f
        }
        val markerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MARKER; textSize = 28f; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val labelBackgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 13, 17, 23) }
        val clippedBandPaint = Paint().apply { color = Color.argb(46, 255, 82, 82) }
        val clippedStripPaint = Paint().apply { color = Color.rgb(255, 82, 82) }
        val bandPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        const val KNOWN_LINE_ROWS = 3
        val knownLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 159, 195, 214); strokeWidth = 2f; pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
        }
        val knownLineTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(183, 211, 226); textSize = 24f }
        val bandBackgroundPaint = Paint().apply { color = Color.BLACK }
    }
}
