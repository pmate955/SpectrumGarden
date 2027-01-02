package hu.ha8mz.spectrumgarden.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.ha8mz.spectrumgarden.spectrum.DisplayMode
import hu.ha8mz.spectrumgarden.spectrum.YScale
import hu.ha8mz.spectrumgarden.spectrum.formatTick
import hu.ha8mz.spectrumgarden.spectrum.isMultipleOf
import hu.ha8mz.spectrumgarden.spectrum.niceStep
import hu.ha8mz.spectrumgarden.spectrum.wavelengthToColor
import hu.ha8mz.spectrumgarden.spectrum.yScaleFor
import hu.ha8mz.spectrumgarden.ui.theme.Accent
import hu.ha8mz.spectrumgarden.ui.theme.ChartGrid
import hu.ha8mz.spectrumgarden.ui.theme.ChartGridMajor
import hu.ha8mz.spectrumgarden.ui.theme.ChartLabel
import hu.ha8mz.spectrumgarden.ui.theme.ChartLine
import hu.ha8mz.spectrumgarden.ui.theme.ErrorRed
import hu.ha8mz.spectrumgarden.ui.theme.OnAccentContainer
import hu.ha8mz.spectrumgarden.ui.theme.SpectrometerTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp

/** A labelled peak on the chart; [x] is in axis units. */
class PeakMarker(val x: Float, val value: Float, val label: String)

/** A full-height vertical marker (calibration point or selection); [x] is in axis units. */
class LineMarker(val x: Float, val label: String?, val color: Color, val dashed: Boolean = false)

/**
 * A known spectral line drawn as a thin dashed line with a small label at the bottom; [x] is in
 * axis units. [label] is shown when there is room, else [shortLabel], else no label.
 */
class ReferenceLineMarker(val x: Float, val label: String, val shortLabel: String)

/**
 * A marker placed by the user: a vertical line with a dot where it crosses the spectrum and a
 * label at the top. [x] is in axis units; [value] is the spectrum value there (NaN: no dot).
 */
class UserMarker(
    val x: Float,
    val value: Float,
    val label: String,
    /** Being dragged: drawn emphasized. */
    val active: Boolean = false,
    /** Dragged off the chart: will be removed on release, drawn faded. */
    val removing: Boolean = false,
)

/**
 * Long press, then drag: [onStart] gets the pressed x and a touch tolerance (axis units),
 * [onMove] the x under the finger (clamped to the visible range) and whether the finger left the
 * chart, [onEnd] is called when the finger is lifted.
 */
class MarkerDragCallbacks(
    val onStart: (x: Float, tolerance: Float) -> Unit,
    val onMove: (x: Float, outside: Boolean) -> Unit,
    val onEnd: () -> Unit,
)

/**
 * Zoom of a chart. Horizontally the visible fraction [start]..[end] of the full x range, so it
 * stays valid while the data updates; vertically a stretch factor [yZoom] (≥ 1) that brings the
 * top of the y axis down while zero stays at the bottom.
 */
@Stable
class ChartZoom {
    var start by mutableFloatStateOf(0f)
        private set
    var end by mutableFloatStateOf(1f)
        private set
    var yZoom by mutableFloatStateOf(1f)
        private set

    val isZoomed: Boolean get() = end - start < 0.999f || yZoom > 1.001f

    fun reset() {
        start = 0f
        end = 1f
        yZoom = 1f
    }

    fun resetY() {
        yZoom = 1f
    }

    /** Stretches (factor > 1) or shrinks the y axis. */
    fun zoomY(factor: Float) {
        yZoom = (yZoom * factor).coerceIn(1f, MAX_Y_ZOOM)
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
        const val MAX_Y_ZOOM = 50f
    }
}

@Composable
fun rememberChartZoom(vararg keys: Any?): ChartZoom = remember(*keys) { ChartZoom() }

/**
 * Spectrum plot: grid with axis labels, the spectrum as a line with the area below it filled,
 * peak markers, and optional overlays. Pinch horizontally to zoom the x axis, drag to pan, pinch
 * vertically to stretch the y axis (when [verticalZoom]), double tap to reset.
 *
 * @param values samples evenly spaced from [xStart] to [xEnd] (axis units); NaN leaves a gap
 * @param fillColorAt color of the fill at an x position (wavelength colors once calibrated);
 *   null draws a neutral fill
 * @param referenceLines known spectral lines to show
 * @param reference optional curve drawn dashed over the spectrum (same scale as [values])
 * @param clipped per sample: true where the sensor clipped; shown as red bands
 * @param zoom zoom state; null disables zooming
 * @param verticalZoom vertical pinches stretch the y axis ([ChartZoom.yZoom]; the caller applies it
 *   to [yScale])
 * @param onTap called with the tapped x (axis units) and a touch tolerance (axis units)
 * @param markerDrag long press + drag handling for user markers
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
    userMarkers: List<UserMarker> = emptyList(),
    referenceLines: List<ReferenceLineMarker> = emptyList(),
    reference: FloatArray? = null,
    clipped: BooleanArray? = null,
    zoom: ChartZoom? = null,
    verticalZoom: Boolean = false,
    emptyHint: String? = null,
    onTap: ((x: Float, tolerance: Float) -> Unit)? = null,
    markerDrag: MarkerDragCallbacks? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(color = ChartLabel, fontSize = 11.sp) }
    val hintStyle = remember { TextStyle(color = ChartLabel, fontSize = 14.sp) }
    val lineLabelStyle = remember { TextStyle(color = ReferenceLineLabel, fontSize = 10.sp, fontFeatureSettings = "tnum") }
    val peakStyle = remember { TextStyle(color = PeakLabel, fontSize = 12.sp, fontFeatureSettings = "tnum") }
    val markerStyle = remember {
        TextStyle(color = OnAccentContainer, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    }

    val fullEnd = if (xEnd != xStart) xEnd else xStart + 1f
    val span = fullEnd - xStart
    val visibleStart = xStart + (zoom?.start ?: 0f) * span
    val visibleEnd = xStart + (zoom?.end ?: 1f) * span

    val tapHandler by rememberUpdatedState(onTap)
    val dragHandler by rememberUpdatedState(markerDrag)
    val visibleRange by rememberUpdatedState(visibleStart to visibleEnd)
    val yZoomEnabled by rememberUpdatedState(verticalZoom)

    val gestures = Modifier
        .pointerInput(zoom) {
            if (zoom == null) return@pointerInput
            detectAxisZoomGestures(minSpan = MIN_PINCH_SPAN.toPx()) { centroid, pan, zoomX, zoomY ->
                val left = PLOT_PADDING.toPx()
                val width = size.width - 2 * left
                if (width > 0f) zoom.transform(((centroid.x - left) / width).coerceIn(0f, 1f), pan.x / width, zoomX)
                if (yZoomEnabled) zoom.zoomY(zoomY)
            }
        }
        .pointerInput(zoom) {
            /** Converts a touch position to (x, tolerance) in axis units and passes it on. */
            fun dispatch(offset: Offset, handler: ((Float, Float) -> Unit)?) {
                if (handler == null) return
                val left = PLOT_PADDING.toPx()
                val width = size.width - 2 * left
                if (width <= 0f) return
                val (start, end) = visibleRange
                val x = start + (offset.x - left) / width * (end - start)
                handler(x, 24.dp.toPx() / width * abs(end - start))
            }
            detectTapGestures(
                onDoubleTap = { zoom?.reset() },
                onTap = { dispatch(it, tapHandler) },
                // Handled by the marker drag below; set so that releasing a long press is no tap.
                onLongPress = {},
            )
        }
        // Last in the chain, so it sees the events before the zoom gesture and can consume them.
        .pointerInput(Unit) {
            fun axisX(offset: Offset): Float {
                val left = PLOT_PADDING.toPx()
                val width = (size.width - 2 * left).coerceAtLeast(1f)
                val (start, end) = visibleRange
                return start + ((offset.x - left) / width).coerceIn(0f, 1f) * (end - start)
            }
            fun isOutside(offset: Offset): Boolean {
                val margin = PLOT_PADDING.toPx()
                return offset.x < margin || offset.x > size.width - margin || offset.y < 0f || offset.y > size.height
            }
            var dragging = false
            fun finish() {
                if (dragging) dragHandler?.onEnd()
                dragging = false
            }
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    val handler = dragHandler ?: return@detectDragGesturesAfterLongPress
                    val width = (size.width - 2 * PLOT_PADDING.toPx()).coerceAtLeast(1f)
                    val (start, end) = visibleRange
                    dragging = true
                    handler.onStart(axisX(offset), 24.dp.toPx() / width * abs(end - start))
                },
                onDrag = { change, _ ->
                    change.consume()
                    if (dragging) dragHandler?.onMove(axisX(change.position), isOutside(change.position))
                },
                onDragEnd = { finish() },
                onDragCancel = { finish() },
            )
        }

    Canvas(modifier = modifier.fillMaxSize().then(gestures)) {
        val plot = PlotArea(
            left = PLOT_PADDING.toPx(),
            top = 8.dp.toPx(),
            right = size.width - PLOT_PADDING.toPx(),
            // Room for the axis labels, and for the wavelength color strip once calibrated.
            bottom = size.height - (if (fillColorAt != null) 27.dp else 20.dp).toPx(),
            xStart = visibleStart,
            xEnd = visibleEnd,
            yMax = yScale.max.coerceAtLeast(1e-6f),
        )
        if (plot.width <= 0f || plot.height <= 0f) return@Canvas

        val stripHeight = if (fillColorAt != null) 5.dp.toPx() else 0f
        drawGrid(plot, yScale, textMeasurer, labelStyle, labelOffset = stripHeight + 2.dp.toPx())
        if (fillColorAt != null) drawColorStrip(plot, fillColorAt, stripHeight)

        if (values != null && values.size >= 2) {
            val sampleX = { i: Int -> xStart + span * i / values.lastIndex }
            clipRect(plot.left, plot.top - 1f, plot.right, plot.bottom + 1f) {
                if (clipped != null) drawClipped(plot, clipped, sampleX)
                drawSpectrum(plot, values, sampleX, fillColorAt)
                if (reference != null && reference.size == values.size) drawReference(plot, reference, sampleX)
                drawReferenceLines(plot, referenceLines)
            }
            // Marker labels are placed first so that peak labels can move out of their way.
            val markerLabels = layoutUserMarkerLabels(plot, userMarkers, textMeasurer, markerStyle)
            val lineLabels = layoutReferenceLineLabels(plot, referenceLines, textMeasurer, lineLabelStyle)
            drawReferenceLineLabels(lineLabels)
            drawPeaks(plot, peaks, textMeasurer, peakStyle, avoid = markerLabels.map { it.rect } + lineLabels.map { it.first })
            drawLineMarkers(plot, lineMarkers, textMeasurer, markerStyle)
            drawUserMarkers(plot, markerLabels)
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

/**
 * Pinch and pan with a separate zoom factor per axis: each one follows the fingers' distance
 * along that axis, so a horizontal pinch does not stretch vertically and vice versa. An axis on
 * which the fingers are closer than [minSpan] does not zoom (its ratio would be mostly noise).
 * Like detectTransformGestures, nothing is consumed until the touch slop is passed, so taps and
 * long presses still work.
 */
private suspend fun PointerInputScope.detectAxisZoomGestures(
    minSpan: Float,
    onGesture: (centroid: Offset, pan: Offset, zoomX: Float, zoomY: Float) -> Unit,
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var pastSlop = false
        var travel = Offset.Zero
        var spanChange = 0f
        do {
            val event = awaitPointerEvent()
            if (event.changes.any { it.isConsumed }) break
            val pointers = event.changes.filter { it.pressed && it.previousPressed }
            if (pointers.isEmpty()) continue
            val centroid = pointers.fold(Offset.Zero) { acc, c -> acc + c.position } / pointers.size.toFloat()
            val previous = pointers.fold(Offset.Zero) { acc, c -> acc + c.previousPosition } / pointers.size.toFloat()
            val pan = centroid - previous
            var zoomX = 1f
            var zoomY = 1f
            if (pointers.size >= 2) {
                val a = pointers[0]
                val b = pointers[1]
                fun ratio(now: Float, before: Float) = if (now >= minSpan && before >= minSpan) now / before else 1f
                val dxNow = abs(a.position.x - b.position.x)
                val dxBefore = abs(a.previousPosition.x - b.previousPosition.x)
                val dyNow = abs(a.position.y - b.position.y)
                val dyBefore = abs(a.previousPosition.y - b.previousPosition.y)
                zoomX = ratio(dxNow, dxBefore)
                zoomY = ratio(dyNow, dyBefore)
                spanChange += abs(dxNow - dxBefore) + abs(dyNow - dyBefore)
            }
            if (!pastSlop) {
                travel += pan
                pastSlop = travel.getDistance() > viewConfiguration.touchSlop || spanChange > viewConfiguration.touchSlop
            }
            if (pastSlop) {
                if (pan != Offset.Zero || zoomX != 1f || zoomY != 1f) onGesture(centroid, pan, zoomX, zoomY)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** Below this finger distance along an axis, a pinch does not zoom that axis. */
private val MIN_PINCH_SPAN = 40.dp

/** Horizontal inset of the plot area inside the chart; other views aligned with the plot use it too. */
internal val PLOT_PADDING = 4.dp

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

/** The wavelength colors in a thin strip just below the plot (Spectral Workbench style). */
private fun DrawScope.drawColorStrip(plot: PlotArea, colorAt: (Float) -> Color, height: Float) {
    val stops = Array(GRADIENT_STOPS) { i ->
        val t = i / (GRADIENT_STOPS - 1f)
        t to colorAt(plot.xStart + t * (plot.xEnd - plot.xStart))
    }
    drawRect(
        Brush.horizontalGradient(*stops, startX = plot.left, endX = plot.right),
        topLeft = Offset(plot.left, plot.bottom + 1.dp.toPx()),
        size = Size(plot.width, height),
    )
}

private fun DrawScope.drawGrid(
    plot: PlotArea,
    yScale: YScale,
    textMeasurer: TextMeasurer,
    labelStyle: TextStyle,
    labelOffset: Float,
) {
    val thin = 1.dp.toPx()

    for ((value, _) in yScale.ticks) {
        val y = plot.yOf(value)
        drawLine(if (value == 0f) ChartGridMajor else ChartGrid, Offset(plot.left, y), Offset(plot.right, y), thin)
    }

    // Only labelled lines: a "nice" step giving roughly 8 of them.
    val range = plot.xEnd - plot.xStart
    val step = niceStep(range / 8f)
    var x = ceil(plot.xStart / step) * step
    while (x <= plot.xEnd) {
        val px = plot.xOf(x)
        drawLine(ChartGrid, Offset(px, plot.top), Offset(px, plot.bottom), thin)
        val layout = textMeasurer.measure(formatTick(x), labelStyle)
        val labelX = (px - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
        drawText(layout, topLeft = Offset(labelX, plot.bottom + labelOffset + 2.dp.toPx()))
        x += step
    }

    // Y labels last, on a backdrop, so that no grid line runs through them.
    val pad = 2.dp.toPx()
    for ((value, label) in yScale.ticks) {
        if (value == 0f) continue
        val layout = textMeasurer.measure(label, labelStyle)
        val topLeft = Offset(plot.left + 3.dp.toPx(), plot.yOf(value) - layout.size.height - 1.dp.toPx())
        drawRect(
            LabelBackground,
            topLeft = topLeft - Offset(pad, 0f),
            size = Size(layout.size.width + 2 * pad, layout.size.height.toFloat()),
        )
        drawText(layout, topLeft = topLeft)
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
            t to fillColorAt(plot.xStart + t * (plot.xEnd - plot.xStart)).copy(alpha = FILL_ALPHA)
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
        drawPath(line, ChartLine, style = Stroke(width = 1.dp.toPx()))
    }
}

private fun DrawScope.drawReference(plot: PlotArea, reference: FloatArray, sampleX: (Int) -> Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
    for (run in finiteRuns(reference)) {
        val path = Path().apply {
            moveTo(plot.xOf(sampleX(run.first)), plot.yOf(reference[run.first]))
            for (i in run.first + 1..run.last) lineTo(plot.xOf(sampleX(i)), plot.yOf(reference[i]))
        }
        drawPath(path, ReferenceColor, style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash))
    }
}

private fun DrawScope.drawReferenceLines(plot: PlotArea, lines: List<ReferenceLineMarker>) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    for (line in lines) {
        val x = plot.xOf(line.x)
        if (x < plot.left || x > plot.right) continue
        drawLine(ReferenceLineColor, Offset(x, plot.top), Offset(x, plot.bottom), strokeWidth = 1.dp.toPx(), pathEffect = dash)
    }
}

/**
 * Places the labels of the visible reference lines in up to [REFERENCE_LABEL_ROWS] rows above
 * the bottom of the plot: the long label where it fits, else the short one, else none.
 */
private fun DrawScope.layoutReferenceLineLabels(
    plot: PlotArea,
    lines: List<ReferenceLineMarker>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
): List<Pair<Rect, TextLayoutResult>> {
    val pad = 2.dp.toPx()
    val gap = 2.dp.toPx()
    val placed = ArrayList<Pair<Rect, TextLayoutResult>>()
    for (line in lines.sortedBy { it.x }) {
        val x = plot.xOf(line.x)
        if (x < plot.left || x > plot.right) continue
        for (text in listOf(line.label, line.shortLabel).distinct()) {
            val layout = textMeasurer.measure(text, style)
            val w = layout.size.width + 2 * pad
            val h = layout.size.height.toFloat()
            val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
            val rect = (0 until REFERENCE_LABEL_ROWS)
                .map { row -> Rect(Offset(left, plot.bottom - gap - (row + 1) * (h + gap)), Size(w, h)) }
                .firstOrNull { r -> r.top >= plot.top && placed.none { it.first.inflate(gap).overlaps(r) } }
            if (rect != null) {
                placed.add(rect to layout)
                break
            }
        }
    }
    return placed
}

private fun DrawScope.drawReferenceLineLabels(labels: List<Pair<Rect, TextLayoutResult>>) {
    val pad = 2.dp.toPx()
    for ((rect, layout) in labels) {
        drawRoundRect(LabelBackground, rect.topLeft, rect.size, CornerRadius(3.dp.toPx()))
        drawText(layout, topLeft = Offset(rect.left + pad, rect.top))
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
    avoid: List<Rect> = emptyList(),
) {
    val placed = ArrayList<Rect>()
    val pad = 3.dp.toPx()
    for (peak in peaks) {
        if (peak.value.isNaN()) continue
        val x = plot.xOf(peak.x)
        if (x < plot.left || x > plot.right) continue
        val y = plot.yOf(peak.value)
        val layout = textMeasurer.measure(peak.label, style)
        val w = layout.size.width + 2 * pad
        val h = layout.size.height + pad
        val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
        var rect = Rect(Offset(left, (y - h - 4.dp.toPx()).coerceAtLeast(plot.top)), Size(w, h))
        // Move below marker labels in the way (each step moves down, so this ends).
        while (true) {
            val blocker = avoid.firstOrNull { it.overlaps(rect) } ?: break
            rect = Rect(Offset(left, blocker.bottom + 2.dp.toPx()), Size(w, h))
        }
        // Peaks come highest first; skip labels that would cover an already placed one.
        if (rect.bottom > plot.bottom || placed.any { it.overlaps(rect) }) continue
        placed.add(rect)
        // Plain text; a backdrop only where it was pushed down onto the curve.
        if (rect.top > y - h) drawRoundRect(LabelBackground, rect.topLeft, rect.size, CornerRadius(4.dp.toPx()))
        drawText(layout, topLeft = Offset(rect.left + pad, rect.top + pad / 2f))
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
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = if (marker.dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null,
        )
        val label = marker.label ?: continue
        val layout = textMeasurer.measure(label, style)
        val w = layout.size.width + 2 * pad
        val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
        val top = plot.bottom - layout.size.height - 2 * pad
        drawRoundRect(MarkerLabelBackground, Offset(left, top), Size(w, layout.size.height + pad), CornerRadius(4.dp.toPx()))
        drawText(layout, topLeft = Offset(left + pad, top + pad / 2f))
    }
}

/** Vertical lines with a dot on the curve; labels along the top, stacked where they would overlap. */
private class MarkerLabel(
    val marker: UserMarker,
    val x: Float,
    val color: Color,
    val layout: TextLayoutResult,
    val rect: Rect,
)

/** Measures the labels of the visible user markers and places them along the top, stacked where they would overlap. */
private fun DrawScope.layoutUserMarkerLabels(
    plot: PlotArea,
    markers: List<UserMarker>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
): List<MarkerLabel> {
    val pad = 3.dp.toPx()
    val placed = ArrayList<MarkerLabel>()
    for (marker in markers.sortedBy { it.x }) {
        val x = plot.xOf(marker.x)
        if (x < plot.left - 1f || x > plot.right + 1f) continue
        val color = if (marker.removing) MarkerColor.copy(alpha = 0.35f) else MarkerColor
        val textColor = style.color.copy(alpha = if (marker.removing) 0.4f else 1f)
        val layout = textMeasurer.measure(marker.label, style.copy(color = textColor))
        val w = layout.size.width + 2 * pad
        val h = layout.size.height + pad
        val left = (x - w / 2f).coerceIn(plot.left, plot.right - w)
        var rect = Rect(Offset(left, plot.top), Size(w, h))
        while (placed.any { it.rect.overlaps(rect) } && rect.bottom + h < plot.bottom) {
            rect = rect.translate(0f, h + 2.dp.toPx())
        }
        placed.add(MarkerLabel(marker, x, color, layout, rect))
    }
    return placed
}

/** Vertical lines with a dot on the curve, and their labels as placed by [layoutUserMarkerLabels]. */
private fun DrawScope.drawUserMarkers(plot: PlotArea, labels: List<MarkerLabel>) {
    val pad = 3.dp.toPx()
    for (label in labels) {
        val marker = label.marker
        val color = label.color
        drawLine(
            color.copy(alpha = color.alpha * 0.85f),
            Offset(label.x, plot.top),
            Offset(label.x, plot.bottom),
            strokeWidth = (if (marker.active) 2.dp else 1.dp).toPx(),
            pathEffect = if (marker.removing) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null,
        )
        if (!marker.value.isNaN()) {
            val center = Offset(label.x, plot.yOf(marker.value))
            val r = (if (marker.active) 5.dp else 3.5.dp).toPx()
            drawCircle(LabelBackground, radius = r + 1.5.dp.toPx(), center = center)
            drawCircle(color, radius = r, center = center)
        }
    }
    // Labels after all lines, so no line crosses a label.
    for (label in labels) {
        val rect = label.rect
        val active = label.marker.active
        drawRoundRect(MarkerLabelBackground, rect.topLeft, rect.size, CornerRadius(4.dp.toPx()))
        if (active) {
            drawRoundRect(label.color, rect.topLeft, rect.size, CornerRadius(4.dp.toPx()), style = Stroke(1.dp.toPx()))
        }
        drawText(label.layout, topLeft = Offset(rect.left + pad, rect.top + pad / 2f))
    }
}

/** Color of user placed markers (and calibration lines): the app accent. */
val MarkerColor = Accent
private val MarkerLabelBackground = Color(0xF226231F)
private val PeakLabel = Color(0xFFC9CAC6)
private val ReferenceColor = Color(0xCCA6A7A3)
private val NeutralFill = Color(0xFF8F918C)
private val LabelBackground = Color(0xD9121314)
private val ClippedColor = ErrorRed
private val ReferenceLineColor = Color(0x669FC3D6)
private val ReferenceLineLabel = Color(0xFFB7D3E2)
private const val REFERENCE_LABEL_ROWS = 3
private const val FILL_ALPHA = 1f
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
            userMarkers = listOf(UserMarker(540f, values[169], "540.0 nm · 137")),
            referenceLines = listOf(
                ReferenceLineMarker(435.8f, "Hg 435.8", "Hg"),
                ReferenceLineMarker(546.1f, "Hg 546.1", "Hg"),
                ReferenceLineMarker(589.0f, "Na D2 589.0", "Na D2"),
                ReferenceLineMarker(589.6f, "Na D1 589.6", "Na D1"),
            ),
        )
    }
}
