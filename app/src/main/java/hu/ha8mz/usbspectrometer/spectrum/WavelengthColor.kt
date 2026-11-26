package hu.ha8mz.usbspectrometer.spectrum

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * Approximate display color of a wavelength (Dan Bruton's algorithm).
 * Outside the visible range a dim violet (UV) or dim dark red (IR) is returned so the
 * area under the curve stays visible on a dark background.
 */
fun wavelengthToColor(nm: Float): Color {
    if (nm < 380f) return Color(0xFF2A1240)
    if (nm > 780f) return Color(0xFF3A0A0A)

    val (r, g, b) = when {
        nm < 440f -> Triple(-(nm - 440f) / (440f - 380f), 0f, 1f)
        nm < 490f -> Triple(0f, (nm - 440f) / (490f - 440f), 1f)
        nm < 510f -> Triple(0f, 1f, -(nm - 510f) / (510f - 490f))
        nm < 580f -> Triple((nm - 510f) / (580f - 510f), 1f, 0f)
        nm < 645f -> Triple(1f, -(nm - 645f) / (645f - 580f), 0f)
        else -> Triple(1f, 0f, 0f)
    }

    // Intensity falls off near the vision limits.
    val attenuation = when {
        nm < 420f -> 0.3f + 0.7f * (nm - 380f) / (420f - 380f)
        nm > 700f -> 0.3f + 0.7f * (780f - nm) / (780f - 700f)
        else -> 1f
    }

    fun channel(v: Float): Float = (v * attenuation).toDouble().pow(GAMMA).toFloat().coerceIn(0f, 1f)
    return Color(channel(r), channel(g), channel(b))
}

private const val GAMMA = 0.8
