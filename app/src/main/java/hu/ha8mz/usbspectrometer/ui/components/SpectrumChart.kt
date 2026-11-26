package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.clipRect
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
import hu.ha8mz.usbspectrometer.spectrum.DisplayMode
import hu.ha8mz.usbspectrometer.spectrum.YScale
import hu.ha8mz.usbspectrometer.spectrum.formatTick
import hu.ha8mz.usbspectrometer.spectrum.isMultipleOf
import hu.ha8mz.usbspectrometer.spectrum.niceStep
import hu.ha8mz.usbspectrometer.spectrum.wavelengthToColor
import hu.ha8mz.usbspectrometer.spectrum.yScaleFor
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.ChartGrid
import hu.ha8mz.usbspectrometer.ui.theme.ChartGridMajor
import hu.ha8mz.usbspectrometer.ui.theme.ChartLabel
import hu.ha8mz.usbspectrometer.ui.theme.ChartLine
import hu.ha8mz.usbspectrometer.ui.theme.Cyan
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp

/** A labelled peak on the chart; [x] is in axis units. */
class PeakMarker(val x: Float, val value: Float, val label: String)

/** A full-height vertical marker (calibration point or selection); [x] is in axis units. */
class LineMarker(val x: Float, val label: String?, val color: Color, val dashed: Boolean = false)

/**
 * Horizontal zoom of a chart, as the visible fraction [start]..[end] of the full x range, so it
 * stays valid while the data updates.
 */
@Stable
class ChartZoom {
    var start by mutableFloatStateOf(0f)
        private set
    var end by mutableFloatStateOf(1f)
        private set

    val isZoomed: Boolean get() = end - start < 0.999f

    fun reset() {
        start = 0f
        end = 1f
    }

    /**
     * Applies a pinch / pan gesture. [anchor] is the gesture centre and [pan] the horizontal
     * movement, both as fractions of the visible plot width.
     */
    fun transform(anchor: Float, pan: Float, zoom: Float) {
        val width = end - start
        val newWidth = (width / zoom).coerceIn(MIN_VISIBLE_FRACTION, 1f)
        val anchorAbs = start + anchor * width
        val newStart = (anchorAbs - anchor * newWidth - pan * newWidth).coerceIn(0f, 1f - newWidth)
        start = newStart
        end = newStart + newWidth
    }

    private companion object {
        const val MIN_VISIBLE_FRACTION = 0.03f
    }
}

@Composable
fun rememberChartZoom(vararg keys: Any?): ChartZoom = remember(*keys) { ChartZoom() }

/**
 * Spectrum plot: grid with axis labels, the spectrum as a line with the area below it filled,
 * peak markers, and optional overlays. Pinch to zoom, drag to pan, double tap to reset.
 *
 * @param values samples evenly spaced from [xStart] to [xEnd] (axis units); NaN leaves a gap
 * @param fillColorAt color of the fill at an x position (wavelength colors once calibrated);
 *   null draws a neutral fill
 * @param reference optional curve drawn dashed over the spectrum (same scale as [values])
 * @param clipped per sample: true where the sensor clipped; shown as red bands
 * @param zoom zoom state; null disables zooming
 * @param onTap called with the tapped x (axis units) and a touch tolerance (axis units)
 */
@Composable
fun SpectrumChart(
    values: FloatArray?,
    xStart: Float,
    xEnd: Float,
    yScale: YScale,
    modifier: Modifier = Modifier,
    fillColorAt: ((Float) -> Color)? = null,
    peaks: List<PeakMarker> = emptyList(),
    lineMarkers: List<LineMarker> = emptyList(),
    reference: FloatArray? = null,
    clipped: BooleanArray? = null,
    zoom: ChartZoom? = null,
    emptyHint: String? = null,
    onTap: ((x: Float, tolerance: Float) -> Unit)? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(color = ChartLabel, fontSize = 11.sp) }
    val hintStyle = remember { TextStyle(color = ChartLabel, fontSize = 14.sp) }
    val peakStyle = remember {
        TextStyle(color = Amber, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
    }

    val fullEnd = if (xEnd != xStart) xEnd else xStart + 1f
    val span = fullEnd - xStart
    val visibleStart = xStart + (zoom?.start ?: 0f) * span
    val visibleEnd = xStart + (zoom?.end ?: 1f) * span

    val tapHandler by rememberUpdatedState(onTap)
    val visibleRange by rememberUpdatedState(visibleStart to visibleEnd)

    val gestures = Modifier
        .pointerInput(zoom) {
            if (zoom == null) return@pointerInput
            detectTransformGestures { centroid, pan, gestureZoom, _ ->
                val left = PLOT_PADDING.toPx()
                val width = size.width - 2 * left
                if (width > 0f) zoom.transform(((centroid.x - left) / width).coerceIn(0f, 1f), pan.x / width, gestureZoom)
            }
        }
        .pointerInput(zoom) {
            detectTapGestures(
                onDoubleTap = { zoom?.reset() },
                onTap = { offset ->
                    val handler = tapHandler ?: return@detectTapGestures
                    val left = PLOT_PADDING.toPx()
                    val width = size.width - 2 * left
                    if (width <= 0f) return@detectTapGestures
                    val (start, end) = visibleRange
                    val x = start + (offset.x - left) / width * (end - start)
                    handler(x, 24.dp.toPx() / width * abs(end - start))
                },
            )
        }

    Canvas(modifier = modifier.fillMaxSize().then(gestures)) {
        val plot = PlotArea(
            left = PLOT_PADDING.toPx(),
            top = 8.dp.toPx(),
            right = size.width - PLOT_PADDING.toPx(),
            bottom = size.height - 20.dp.toPx(),
            xStart = visibleStart,
            xEnd = visibleEnd,
            yMax = yScale.max.coerceAtLeast(1e-6f),
        )
        if (plot.width <= 0f || plot.height <= 0f) return@Canvas

        drawGrid(plot, yScale, textMeasurer, labelStyle)

        if (values != null && values.size >= 2) {
            val sampleX = { i: Int -> xStart + span * i / values.lastIndex }
            clipRect(plot.left, plot.top - 1f, plot.right, plot.bottom + 1f) {
                if (clipped != null) drawClipped(plot, clipped, sampleX)
                drawSpectrum(plot, values, sampleX, fillColorAt)
                if (reference != null && reference.size == values.size) drawReference(plot, reference, sampleX)
            }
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

private val PLOT_PADDING = 4.dp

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

private fun DrawScope.drawGrid(plot: PlotArea, yScale: YScale, textMeasurer: TextMeasurer, labelStyle: TextStyle) {
    val thin = 1.dp.toPx()

    for ((value, label) in yScale.ticks) {
        val y = plot.yOf(value)
        drawLine(if (value == 0f) ChartGridMajor else ChartGrid, Offset(plot.left, y), Offset(plot.right, y), thin)
        if (value != 0f) {
            val layout = textMeasurer.measure(label, labelStyle)
            drawText(layout, topLeft = Offset(plot.left + 3.dp.toPx(), y - layout.size.height - 1.dp.toPx()))
        }
    }

    // Major step: a "nice" number giving roughly 8 labels; minor lines at a fifth of it.
    val range = plot.xEnd - plot.xStart
    val major = niceStep(range / 8f)
    val minor = major / 5f
    val drawMinor = plot.width / (range / minor) >= 6.dp.toPx()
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

/** Runs of consecutive finite samples, as index ranges. */
private fun finiteRuns(values: FloatArray): List<IntRange> {
    val runs = ArrayList<IntRange>()
    var i = 0
    while (i < values.size) {
        if (values[i].isNaN()) { i++; continue }
        var j = i
        while (j + 1 < values.size && !values[j + 1].isNaN()) j++
        if (j > i) runs.add(i..j)
        i = j + 1
    }
    return runs
}

private fun DrawScope.drawSpectrum(
    plot: PlotArea,
    values: FloatArray,
    sampleX: (Int) -> Float,
    fillColorAt: ((Float) -> Color)?,
) {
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

    for (run in finiteRuns(values)) {
        val line = Path().apply {
            moveTo(plot.xOf(sampleX(run.first)), plot.yOf(values[run.first]))
            for (i in run.first + 1..run.last) lineTo(plot.xOf(sampleX(i)), plot.yOf(values[i]))
        }
        val area = Path().apply {
            addPath(line)
            lineTo(plot.xOf(sampleX(run.last)), plot.bottom)
            lineTo(plot.xOf(sampleX(run.first)), plot.bottom)
            close()
        }
        drawPath(area, brush)
        drawPath(line, ChartLine, style = Stroke(width = 1.5.dp.toPx()))
    }
}

private fun DrawScope.drawReference(plot: PlotArea, reference: FloatArray, sampleX: (Int) -> Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
    for (run in finiteRuns(reference)) {
        val path = Path().apply {
            moveTo(plot.xOf(sampleX(run.first)), plot.yOf(reference[run.first]))
            for (i in run.first + 1..run.last) lineTo(plot.xOf(sampleX(i)), plot.yOf(reference[i]))
        }
        drawPath(path, Cyan.copy(alpha = 0.8f), style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash))
    }
}

/** Red translucent bands over clipped samples, with a solid strip at the top. */
private fun DrawScope.drawClipped(plot: PlotArea, clipped: BooleanArray, sampleX: (Int) -> Float) {
    if (clipped.size < 2) return
    val halfStep = abs(plot.xOf(sampleX(1)) - plot.xOf(sampleX(0))) / 2f
    var i = 0
    while (i < clipped.size) {
        if (!clipped[i]) { i++; continue }
        var j = i
        while (j + 1 < clipped.size && clipped[j + 1]) j++
        val left = plot.xOf(sampleX(i)) - halfStep
        val right = plot.xOf(sampleX(j)) + halfStep
        val w = maxOf(right - left, 2.dp.toPx())
        drawRect(ClippedColor.copy(alpha = 0.18f), Offset(left, plot.top), Size(w, plot.height))
        drawRect(ClippedColor, Offset(left, plot.top), Size(w, 4.dp.toPx()))
        i = j + 1
    }
}

private fun DrawScope.drawPeaks(
    plot: PlotArea,
    peaks: List<PeakMarker>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
) {
    val placed = ArrayList<Rect>()
    val pad = 3.dp.toPx()
    for (peak in peaks) {
        if (peak.value.isNaN()) continue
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
private val ClippedColor = Color(0xFFFF5252)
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
        val values = sampleSpectrum(350f, 800f).map { it * 230f }.toFloatArray()
        SpectrumChart(
            values = values,
            xStart = 350f,
            xEnd = 800f,
            yScale = yScaleFor(DisplayMode.Intensity, values, autoScale = false),
            fillColorAt = ::wavelengthToColor,
            peaks = listOf(PeakMarker(664f, 0.85f * 230f, "664"), PeakMarker(455f, 0.75f * 230f, "455")),
        )
    }
}
