package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.ha8mz.usbspectrometer.spectrum.wavelengthToColor
import hu.ha8mz.usbspectrometer.ui.theme.ChartGrid
import hu.ha8mz.usbspectrometer.ui.theme.ChartGridMajor
import hu.ha8mz.usbspectrometer.ui.theme.ChartLabel
import hu.ha8mz.usbspectrometer.ui.theme.ChartLine
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme
import kotlin.math.ceil
import kotlin.math.exp

/**
 * Spectrum plot: wavelength grid with labels, and the spectrum drawn as a line with the area
 * below it filled in the color of each wavelength.
 *
 * @param spectrum intensity samples (0..1) evenly spaced between [minNm] and [maxNm], or null.
 */
@Composable
fun SpectrumChart(
    spectrum: FloatArray?,
    minNm: Float,
    maxNm: Float,
    modifier: Modifier = Modifier,
    emptyHint: String? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(color = ChartLabel, fontSize = 11.sp) }
    val hintStyle = remember { TextStyle(color = ChartLabel, fontSize = 14.sp) }

    Canvas(modifier = modifier.fillMaxSize()) {
        val labelBand = 20.dp.toPx()
        val plotLeft = 4.dp.toPx()
        val plotTop = 8.dp.toPx()
        val plotRight = size.width - 4.dp.toPx()
        val plotBottom = size.height - labelBand
        if (plotRight <= plotLeft || plotBottom <= plotTop) return@Canvas

        val plot = PlotArea(plotLeft, plotTop, plotRight, plotBottom, minNm, maxNm)
        drawGrid(plot, textMeasurer, labelStyle)

        if (spectrum != null && spectrum.size >= 2) {
            drawSpectrum(plot, spectrum)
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
    val minNm: Float,
    val maxNm: Float,
) {
    val width get() = right - left
    val height get() = bottom - top
    fun xOf(nm: Float): Float = left + (nm - minNm) / (maxNm - minNm) * width
}

private fun DrawScope.drawGrid(plot: PlotArea, textMeasurer: TextMeasurer, labelStyle: TextStyle) {
    val thin = 1.dp.toPx()

    // Horizontal lines at 25 % steps.
    for (i in 0..4) {
        val y = plot.bottom - plot.height * i / 4f
        drawLine(if (i == 0) ChartGridMajor else ChartGrid, Offset(plot.left, y), Offset(plot.right, y), thin)
    }

    // Vertical lines: minor every 10 nm, major (labelled) every 50 nm.
    var nm = ceil(plot.minNm / MINOR_STEP_NM) * MINOR_STEP_NM
    while (nm <= plot.maxNm) {
        val x = plot.xOf(nm)
        val isMajor = nm.toInt() % MAJOR_STEP_NM == 0
        drawLine(if (isMajor) ChartGridMajor else ChartGrid, Offset(x, plot.top), Offset(x, plot.bottom), thin)
        if (isMajor) {
            val layout = textMeasurer.measure(nm.toInt().toString(), labelStyle)
            val labelX = (x - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(labelX, plot.bottom + 3.dp.toPx()))
        }
        nm += MINOR_STEP_NM
    }
}

private fun DrawScope.drawSpectrum(plot: PlotArea, spectrum: FloatArray) {
    val lastIndex = spectrum.lastIndex
    fun x(i: Int) = plot.left + plot.width * i / lastIndex
    fun y(i: Int) = plot.bottom - plot.height * spectrum[i].coerceIn(0f, 1f)

    val line = Path().apply {
        moveTo(x(0), y(0))
        for (i in 1..lastIndex) lineTo(x(i), y(i))
    }
    val area = Path().apply {
        addPath(line)
        lineTo(x(lastIndex), plot.bottom)
        lineTo(x(0), plot.bottom)
        close()
    }

    val stops = Array(GRADIENT_STOPS) { i ->
        val t = i / (GRADIENT_STOPS - 1f)
        t to wavelengthToColor(plot.minNm + t * (plot.maxNm - plot.minNm))
    }
    drawPath(area, Brush.horizontalGradient(*stops, startX = plot.left, endX = plot.right))
    drawPath(line, ChartLine, style = Stroke(width = 1.5.dp.toPx()))
}

private const val MINOR_STEP_NM = 10f
private const val MAJOR_STEP_NM = 50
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
private fun SpectrumChartPreview() {
    SpectrometerTheme {
        SpectrumChart(spectrum = sampleSpectrum(350f, 800f), minNm = 350f, maxNm = 800f)
    }
}
