package hu.ha8mz.usbspectrometer.spectrum

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp

/** Gaussian smoothing along the spectrum; edges are handled by clamping. */
internal class GaussianSmoother {
    private var sigma = -1f
    private var kernel = FloatArray(0)

    fun smooth(input: FloatArray, sigma: Float, output: FloatArray = FloatArray(input.size)): FloatArray {
        if (sigma < 0.3f) {
            input.copyInto(output)
            return output
        }
        if (sigma != this.sigma) {
            this.sigma = sigma
            kernel = buildKernel(sigma)
        }
        val radius = kernel.size / 2
        val last = input.lastIndex
        for (i in input.indices) {
            var sum = 0f
            for (k in kernel.indices) {
                val j = (i + k - radius).coerceIn(0, last)
                sum += input[j] * kernel[k]
            }
            output[i] = sum
        }
        return output
    }

    private fun buildKernel(sigma: Float): FloatArray {
        val radius = ceil(3 * sigma).toInt().coerceAtLeast(1)
        val k = FloatArray(2 * radius + 1) { i ->
            val d = (i - radius).toFloat()
            exp(-d * d / (2 * sigma * sigma))
        }
        val total = k.sum()
        for (i in k.indices) k[i] /= total
        return k
    }
}

/**
 * Finds local maxima that stand out from their surroundings.
 *
 * @param minRelativeHeight peaks lower than this fraction of the global maximum are ignored
 * @param minRelativeProminence required prominence as a fraction of the global maximum
 * @param minDistance peaks closer than this (in samples) to a higher peak are dropped
 * @return indices of the peaks, highest first
 */
internal fun findPeaks(
    values: FloatArray,
    maxPeaks: Int = 10,
    minRelativeHeight: Float = 0.08f,
    minRelativeProminence: Float = 0.04f,
    minDistance: Int = 8,
): List<Int> {
    if (values.size < 3) return emptyList()
    val globalMax = values.max()
    if (globalMax <= 0f) return emptyList()
    val minHeight = globalMax * minRelativeHeight
    val minProminence = globalMax * minRelativeProminence

    val candidates = ArrayList<Int>()
    var i = 1
    while (i < values.lastIndex) {
        val v = values[i]
        if (v >= minHeight && v > values[i - 1]) {
            // Handle flat tops: walk to the end of the plateau.
            var j = i
            while (j < values.lastIndex && values[j + 1] == v) j++
            if (j < values.lastIndex && values[j + 1] < v) {
                val center = (i + j) / 2
                if (prominence(values, center) >= minProminence) candidates.add(center)
            }
            i = j + 1
        } else {
            i++
        }
    }

    candidates.sortByDescending { values[it] }
    val result = ArrayList<Int>()
    for (c in candidates) {
        if (result.none { abs(it - c) < minDistance }) result.add(c)
        if (result.size == maxPeaks) break
    }
    return result
}

/** Height of a peak above the higher of the two minima separating it from taller terrain. */
private fun prominence(values: FloatArray, index: Int): Float {
    val v = values[index]
    var leftMin = v
    var k = index - 1
    while (k >= 0 && values[k] <= v) {
        if (values[k] < leftMin) leftMin = values[k]
        k--
    }
    var rightMin = v
    k = index + 1
    while (k <= values.lastIndex && values[k] <= v) {
        if (values[k] < rightMin) rightMin = values[k]
        k++
    }
    return v - maxOf(leftMin, rightMin)
}
