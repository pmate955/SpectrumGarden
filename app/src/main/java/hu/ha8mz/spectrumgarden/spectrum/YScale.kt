package hu.ha8mz.spectrumgarden.spectrum

import kotlin.math.ceil

/** Vertical chart scale: value at the top and labelled grid lines. */
class YScale(val max: Float, val ticks: List<Pair<Float, String>>)

/**
 * Scale for [mode]. Intensity is shown in % of sensor full scale (255), transmission in %,
 * absorbance in absorbance units. [autoScale] fits the scale to the data.
 */
fun yScaleFor(mode: DisplayMode, values: FloatArray?, autoScale: Boolean, yZoom: Float = 1f): YScale {
    val dataMax = values?.filter { !it.isNaN() }?.maxOrNull() ?: 0f
    // Manual vertical stretch (only without auto scale): the top of the axis comes down.
    val z = if (autoScale) 1f else yZoom.coerceAtLeast(1f)
    return when (mode) {
        DisplayMode.Intensity -> {
            val max = if (autoScale && dataMax > 0f) dataMax * 1.1f else 255f / z
            percentTicks(max, fullScale = 255f)
        }
        DisplayMode.Transmission -> {
            val max = if (autoScale && dataMax > 0f) dataMax * 1.1f else 1.25f / z
            percentTicks(max, fullScale = 1f)
        }
        DisplayMode.Absorbance -> {
            val max = if (autoScale && dataMax > 0f) dataMax * 1.1f else maxOf(1f, dataMax * 1.1f) / z
            val step = niceStep(max / 4f)
            val ticks = (0..ceil(max / step).toInt()).map { it * step }.filter { it <= max * 1.0001f }
            YScale(max, ticks.map { it to "%.2f".format(it).trimEnd('0').trimEnd('.', ',') })
        }
    }
}

private fun percentTicks(max: Float, fullScale: Float): YScale {
    val maxPercent = max / fullScale * 100f
    val step = niceStep(maxPercent / 4f).coerceAtLeast(0.1f)
    // Multiples of the step (not a running sum, which drifts with fractional steps).
    val ticks = (0..(maxPercent / step + 1e-3f).toInt())
        .map { it * step }
        .map { it / 100f * fullScale to "${formatTick(it)} %" }
    return YScale(max, ticks)
}

/** A chart value as the y axis shows it: % of full scale, % transmission or absorbance; "-" if NaN. */
fun formatValue(mode: DisplayMode, value: Float): String = when {
    value.isNaN() -> "–"
    mode == DisplayMode.Intensity -> "%.1f %%".format(value / 255f * 100f)
    mode == DisplayMode.Transmission -> "%.1f %%".format(value * 100f)
    else -> "%.3f".format(value)
}
