package hu.ha8mz.spectrumgarden.spectrum

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

/** A "nice" tick step (1, 2 or 5 × 10^n) close to [rough]. */
fun niceStep(rough: Float): Float {
    if (rough <= 0f) return 1f
    val magnitude = 10f.pow(floor(log10(rough)))
    val n = rough / magnitude
    val nice = when {
        n < 1.5f -> 1f
        n < 3.5f -> 2f
        n < 7.5f -> 5f
        else -> 10f
    }
    return nice * magnitude
}

fun isMultipleOf(x: Float, step: Float): Boolean {
    val q = x / step
    return abs(q - q.roundToLong()) < 1e-3
}

fun formatTick(x: Float): String =
    if (abs(x - x.roundToLong()) < 1e-4f) x.roundToLong().toString() else "%.1f".format(x)
