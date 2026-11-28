package hu.ha8mz.usbspectrometer.spectrum

import kotlin.math.ceil

/** Vertical chart scale: value at the top and labelled grid lines. */
class YScale(val max: Float, val ticks: List<Pair<Float, String>>)

/**
 * Scale for [mode]. Intensity is shown in % of sensor full scale (255), transmission in %,
 * absorbance in absorbance units. [autoScale] fits the scale to the data.
 */
fun yScaleFor(mode: DisplayMode, values: FloatArray?, autoScale: Boolean): YScale {
    val dataMax = values?.filter { !it.isNaN() }?.maxOrNull() ?: 0f
    return when (mode) {
        DisplayMode.Intensity -> {
            val max = if (autoScale && dataMax > 0f) dataMax * 1.1f else 255f
            percentTicks(max, fullScale = 255f)
        }
        DisplayMode.Transmission -> {
            val max = if (autoScale && dataMax > 0f) dataMax * 1.1f else 1.25f
            percentTicks(max, fullScale = 1f)
        }
        DisplayMode.Absorbance -> {
            val max = if (autoScale && dataMax > 0f) dataMax * 1.1f else maxOf(1f, dataMax * 1.1f)
            val step = niceStep(max / 4f)
            val ticks = (0..ceil(max / step).toInt()).map { it * step }.filter { it <= max * 1.0001f }
            YScale(max, ticks.map { it to "%.2f".format(it).trimEnd('0').trimEnd('.', ',') })
        }
    }
}

private fun percentTicks(max: Float, fullScale: Float): YScale {
    val maxPercent = max / fullScale * 100f
    val step = niceStep(maxPercent / 4f).coerceAtLeast(1f)
    val ticks = generateSequence(0f) { it + step }.takeWhile { it <= maxPercent * 1.0001f }
        .map { it / 100f * fullScale to "${formatTick(it)} %" }
        .toList()
    return YScale(max, ticks)
}

/** A chart value as the y axis shows it: % of full scale, % transmission or absorbance; "-" if NaN. */
fun formatValue(mode: DisplayMode, value: Float): String = when {
    value.isNaN() -> "–"
    mode == DisplayMode.Intensity -> "%.1f %%".format(value / 255f * 100f)
    mode == DisplayMode.Transmission -> "%.1f %%".format(value * 100f)
    else -> "%.3f".format(value)
}
