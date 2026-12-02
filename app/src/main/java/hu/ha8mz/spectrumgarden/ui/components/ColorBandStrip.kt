package hu.ha8mz.spectrumgarden.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import hu.ha8mz.spectrumgarden.ui.ColorBand
import kotlin.math.roundToInt

/**
 * The colorized camera band below the chart, drawn so that every column lines up with the
 * chart's x axis (including zoom and pan).
 *
 * @param firstPixel display column of the chart's first sample
 * @param lastPixel display column of the chart's last sample
 */
@Composable
fun ColorBandStrip(
    band: ColorBand,
    firstPixel: Int,
    lastPixel: Int,
    zoom: ChartZoom?,
    modifier: Modifier = Modifier,
) {
    val image = band.bitmap.asImageBitmap()
    Canvas(modifier.fillMaxWidth()) {
        val left = PLOT_PADDING.toPx()
        val right = size.width - PLOT_PADDING.toPx()
        val plotWidth = right - left
        val span = (lastPixel - firstPixel).toFloat()
        if (plotWidth <= 0f || span <= 0f) return@Canvas
        val zoomStart = zoom?.start ?: 0f
        val zoomEnd = zoom?.end ?: 1f

        // Screen x of a display column, the same mapping the chart uses for its samples.
        fun screenX(pixel: Float): Float =
            left + ((pixel - firstPixel) / span - zoomStart) / (zoomEnd - zoomStart) * plotWidth

        // Bitmap column c is centred on display column firstPixel + c.
        val x0 = screenX(band.firstPixel - 0.5f)
        val x1 = screenX(band.firstPixel + image.width - 0.5f)
        clipRect(left, 0f, right, size.height) {
            drawImage(
                image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(image.width, image.height),
                dstOffset = IntOffset(x0.roundToInt(), 0),
                dstSize = IntSize((x1 - x0).roundToInt().coerceAtLeast(1), size.height.roundToInt()),
                filterQuality = FilterQuality.Low,
            )
        }
    }
}
