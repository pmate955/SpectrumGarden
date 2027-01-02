package hu.ha8mz.spectrumgarden.ui.components

import androidx.annotation.StringRes
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.spectrum.LineMatch
import hu.ha8mz.spectrumgarden.spectrum.LineSet
import hu.ha8mz.spectrumgarden.spectrum.SpectralLine

/** Texts for known spectral lines, shared by the chart and the saved image. */

@get:StringRes
val LineSet.titleRes: Int
    get() = when (this) {
        LineSet.Mercury -> R.string.line_set_mercury
        LineSet.Sodium -> R.string.line_set_sodium
        LineSet.Neon -> R.string.line_set_neon
        LineSet.Hydrogen -> R.string.line_set_hydrogen
        LineSet.Helium -> R.string.line_set_helium
        LineSet.Fraunhofer -> R.string.line_set_fraunhofer
        LineSet.FlameTest -> R.string.line_set_flame_test
        LineSet.GasFlame -> R.string.line_set_gas_flame
    }

/** Long label of a line on the chart, e.g. "Na D2 589.0". */
fun SpectralLine.chartLabel(): String = label + " " + "%.1f".format(nm)

/** Known lines near a marker: the nearest with its offset, or up to three names when several fit. */
fun candidatesText(matches: List<LineMatch>): String? = when {
    matches.isEmpty() -> null
    matches.size == 1 -> matches[0].let { "%s %.1f (Δ%+.1f)".format(it.line.label, it.line.nm, it.delta) }
    else -> matches.take(3).joinToString(" · ") { "%s %.1f".format(it.line.label, it.line.nm) }
}

/** Appended to a peak label: the species of the known lines near it, e.g. " Na" or " H/Ne"; empty if none. */
fun speciesSuffix(matches: List<LineMatch>): String {
    val species = matches.map { it.line.species }.distinct().take(2)
    return if (species.isEmpty()) "" else " " + species.joinToString("/")
}
