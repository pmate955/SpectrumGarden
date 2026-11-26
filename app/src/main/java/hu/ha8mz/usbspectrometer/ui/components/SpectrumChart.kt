package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.ha8mz.usbspectrometer.spectrum.formatTick
import hu.ha8mz.usbspectrometer.spectrum.isMultipleOf
import hu.ha8mz.usbspectrometer.spectrum.niceStep
import hu.ha8mz.usbspectrometer.spectrum.wavelengthToColor
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.ChartGrid
import hu.ha8mz.usbspectrometer.ui.theme.ChartGridMajor
import hu.ha8mz.usbspectrometer.ui.theme.ChartLabel
import hu.ha8mz.usbspectrometer.ui.theme.ChartLine
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme
import kotlin.math.ceil
import kotlin.math.exp

/** A labelled peak on the chart; [x] is in axis units. */
class PeakMarker(val x: Float, val value: Float, val label: String)

/** A full-height vertical marker (calibration point or selection); [x] is in axis units. */
class LineMarker(val x: Float, val label: String?, val color: Color, val dashed: Boolean = false)

/**
 * Spectrum plot: grid with axis labels, the spectrum as a line with the area below it filled,
 * and optional peak markers.
 *
 * @param values intensity samples evenly spaced from [xStart] to [xEnd] (axis units)
 * @param yMax intensity drawn at the top of the plot
 * @param fillColorAt color of the fill at an x position (wavelength colors once calibrated);
 *   null draws a neutral fill
 */
@Composable
fun SpectrumChart(
    values: FloatArray?,
    xStart: Float,
    xEnd: Float,
    yMax: Float,
    modifier: Modifier = Modifier,
    fillColorAt: ((Float) -> Color)? = null,
    peaks: List<PeakMarker> = emptyList(),
    lineMarkers: List<LineMarker> = emptyList(),
    /** Per sample: true where the sensor clipped; shown as red bands. */
    clipped: BooleanArray? = null,
    emptyHint: String? = null,
    /** Called with the tapped x (axis units) and a touch tolerance (axis units). */
    onTap: ((x: Float, tolerance: Float) -> Unit)? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(color = ChartLabel, fontSize = 11.sp) }
    val hintStyle = remember { TextStyle(color = ChartLabel, fontSize = 14.sp) }
    val peakStyle = remember {
        TextStyle(color = Amber, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
    }

    val tapHandler by rememberUpdatedState(onTap)
    val range by rememberUpdatedState(xStart to xEnd)
    val tapModifier = if (onTap == null) Modifier else Modifier.pointerInput(Unit) {
        detectTapGestures { offset ->
            val left = 4.dp.toPx()
            val width = size.width - 8.dp.toPx()
            if (width <= 0f) return@detectTapGestures
            val (start, end) = range
            val span = end - start
            val x = start + (offset.x - left) / width * span
            val tolerance = 24.dp.toPx() / width * kotlin.math.abs(span)
            tapHandler?.invoke(x, tolerance)
        }
    }

    Canvas(modifier = modifier.fillMaxSize().then(tapModifier)) {
        val plot = PlotArea(
            left = 4.dp.toPx(),
            top = 8.dp.toPx(),
            right = size.width - 4.dp.toPx(),
            bottom = size.height - 20.dp.toPx(),
            xStart = xStart,
            xEnd = if (xEnd > xStart) xEnd else xStart + 1f,
            yMax = yMax.coerceAtLeast(1e-3f),
        )
        if (plot.width <= 0f || plot.height <= 0f) return@Canvas

        drawGrid(plot, textMeasurer, labelStyle)

        if (values != null && values.size >= 2) {
            if (clipped != null) drawClipped(plot, clipped)
            drawSpectrum(plot, values, fillColorAt)
            drawPeaks(plot, peaks, textMeasurer, peakStyle)
            drawLineMarkers(plot, lineMarkers, textMeasurer, peakStyle)
        } else if (emptyHint != null) {
            val layout = textMeasurer.measure(emptyHint, hintStyle)
            drawText(
                layout,
                topLeft = Offset(
                    (plot.left + plot.right - layout.size.width) / 2f,
                    (plot.top + plot.bottom - layout.size.height) / 2f,
                ),
            )
        }
    }
}

private class PlotArea(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val xStart: Float,
    val xEnd: Float,
    val yMax: Float,
) {
    val width get() = right - left
    val height get() = bottom - top
    fun xOf(x: Float): Float = left + (x - xStart) / (xEnd - xStart) * width
    fun yOf(v: Float): Float = bottom - (v / yMax).coerceIn(0f, 1f) * height
}

private fun DrawScope.drawGrid(plot: PlotArea, textMeasurer: TextMeasurer, labelStyle: TextStyle) {
    val thin = 1.dp.toPx()

    for (i in 0..4) {
        val y = plot.bottom - plot.height * i / 4f
        drawLine(if (i == 0) ChartGridMajor else ChartGrid, Offset(plot.left, y), Offset(plot.right, y), thin)
    }

    // Major step: a "nice" number giving roughly 8 labels; minor lines at a fifth of it.
    val major = niceStep((plot.xEnd - plot.xStart) / 8f)
    val minor = major / 5f
    val drawMinor = plot.width / ((plot.xEnd - plot.xStart) / minor) >= 6.dp.toPx()
    val step = if (drawMinor) minor else major

    var x = ceil(plot.xStart / step) * step
    while (x <= plot.xEnd) {
        val px = plot.xOf(x)
        val isMajor = isMultipleOf(x, major)
        drawLine(if (isMajor) ChartGridMajor else ChartGrid, Offset(px, plot.top), Offset(px, plot.bottom), thin)
        if (isMajor) {
            val layout = textMeasurer.measure(formatTick(x), labelStyle)
            val labelX = (px - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(labelX, plot.bottom + 3.dp.toPx()))
        }
        x += step
    }
}

private fun DrawScope.drawSpectrum(plot: PlotArea, values: FloatArray, fillColorAt: ((Float) -> Color)?) {
    val last = values.lastIndex
    fun sx(i: Int) = plot.left + plot.width * i / last
    fun sy(i: Int) = plot.yOf(values[i])

    val line = Path().apply {
        moveTo(sx(0), sy(0))
        for (i in 1..last) lineTo(sx(i), sy(i))
    }
    val area = Path().apply {
        addPath(line)
        lineTo(sx(last), plot.bottom)
        lineTo(sx(0), plot.bottom)
        close()
    }

    val brush = if (fillColorAt != null) {
        val stops = Array(GRADIENT_STOPS) { i ->
            val t = i / (GRADIENT_STOPS - 1f)
            t to fillColorAt(plot.xStart + t * (plot.xEnd - plot.xStart))
        }
        Brush.horizontalGradient(*stops, startX = plot.left, endX = plot.right)
    } else {
        Brush.verticalGradient(
            listOf(NeutralFill.copy(alpha = 0.55f), NeutralFill.copy(alpha = 0.12f)),
            startY = plot.top,
            endY = plot.bottom,
        )
    }
    drawPath(area, brush)
    drawPath(line, ChartLine, style = Stroke(width = 1.5.dp.toPx()))
}

/** Red translucent bands over clipped samples, with a solid strip at the top. */
private fun DrawScope.drawClipped(plot: PlotArea, clipped: BooleanArray) {
    if (clipped.size < 2) return
    val step = plot.width / (clipped.size - 1)
    var i = 0
    while (i < clipped.size) {
        if (!clipped[i]) { i++; continue }
        var j = i
        while (j + 1 < clipped.size && clipped[j + 1]) j++
        val left = (plot.left + step * i - step / 2f).coerceAtLeast(plot.left)
        val right = (plot.left + step * j + step / 2f).coerceAtMost(plot.right)
        val w = maxOf(right - left, 2.dp.toPx())
        drawRect(ClippedColor.copy(alpha = 0.18f), Offset(left, plot.top), Size(w, plot.height))
        drawRect(ClippedColor, Offset(left, plot.top), Size(w, 4.dp.toPx()))
        i = j + 1
    }
}

private val ClippedColor = Color(0xFFFF5252)

private fun DrawScope.drawPeaks(
    plot: PlotArea,
    peaks: List<PeakMarker>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val placed = ArrayList<Rect>()
    val pad = 3.dp.toPx()
    for (peak in peaks) {
        val x = plot.xOf(peak.x)
        if (x < plot.left || x > plot.right) continue
        val y = plot.yOf(peak.value)
        drawLine(Amber.copy(alpha = 0.55f), Offset(x, y), Offset(x, plot.bottom), strokeWidth = 1.dp.toPx())

        val layout = textMeasurer.measure(peak.label, style)
        val w = layout.size.width + 2 * pad
        val h = layout.size.height + pad
        val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
        val top = (y - h - 4.dp.toPx()).coerceAtLeast(plot.top)
        val rect = Rect(Offset(left, top), Size(w, h))
        // Peaks come highest first; skip labels that would cover an already placed one.
        if (placed.any { it.overlaps(rect) }) continue
        placed.add(rect)
        drawRoundRect(LabelBackground, rect.topLeft, rect.size, CornerRadius(4.dp.toPx()))
        drawText(layout, topLeft = Offset(left + pad, top + pad / 2f))
    }
}

private fun DrawScope.drawLineMarkers(
    plot: PlotArea,
    markers: List<LineMarker>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val pad = 3.dp.toPx()
    for (marker in markers) {
        val x = plot.xOf(marker.x)
        if (x < plot.left || x > plot.right) continue
        drawLine(
            marker.color,
            Offset(x, plot.top),
            Offset(x, plot.bottom),
            strokeWidth = 2.dp.toPx(),
            pathEffect = if (marker.dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null,
        )
        val label = marker.label ?: continue
        val layout = textMeasurer.measure(label, style.copy(color = marker.color))
        val w = layout.size.width + 2 * pad
        val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
        val top = plot.bottom - layout.size.height - 2 * pad
        drawRoundRect(LabelBackground, Offset(left, top), Size(w, layout.size.height + pad), CornerRadius(4.dp.toPx()))
        drawText(layout, topLeft = Offset(left + pad, top + pad / 2f))
    }
}




private val NeutralFill = Color(0xFF8FA3BF)
private val LabelBackground = Color(0xCC0D1117)
private const val GRADIENT_STOPS = 96

/** Synthetic grow-light-like spectrum, used only for previews. */
internal fun sampleSpectrum(minNm: Float, maxNm: Float, points: Int = 400): FloatArray {
    val peaks = listOf(455f to 0.75f, 540f to 0.6f, 590f to 0.8f, 664f to 0.85f, 735f to 0.15f)
    val widths = listOf(12f, 30f, 35f, 14f, 15f)
    return FloatArray(points) { i ->
        val nm = minNm + (maxNm - minNm) * i / (points - 1)
        peaks.indices.sumOf { p ->
            val (center, height) = peaks[p]
            val d = (nm - center) / widths[p]
            (height * exp(-d * d / 2f)).toDouble()
        }.toFloat().coerceAtMost(1f)
    }
}

@Preview(widthDp = 720, heightDp = 300, backgroundColor = 0xFF151B23, showBackground = true)
@Composable
private fun CalibratedChartPreview() {
    SpectrometerTheme {
        SpectrumChart(
            values = sampleSpectrum(350f, 800f),
            xStart = 350f,
            xEnd = 800f,
            yMax = 1f,
            fillColorAt = ::wavelengthToColor,
            peaks = listOf(PeakMarker(664f, 0.85f, "664"), PeakMarker(455f, 0.75f, "455")),
        )
    }
}

@Preview(widthDp = 720, heightDp = 300, backgroundColor = 0xFF151B23, showBackground = true)
@Composable
private fun PixelChartPreview() {
    SpectrometerTheme {
        SpectrumChart(
            values = sampleSpectrum(350f, 800f),
            xStart = 192f,
            xEnd = 1152f,
            yMax = 1f,
            peaks = listOf(PeakMarker(870f, 0.85f, "870 px")),
        )
    }
}
