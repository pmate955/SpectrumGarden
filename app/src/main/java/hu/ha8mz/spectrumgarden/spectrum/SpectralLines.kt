package hu.ha8mz.spectrumgarden.spectrum

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A known emission or absorption line. [nm] is the wavelength in air, [label] what the chart shows
 * (e.g. "Na D2", "Hα"), [species] the element or molecule causing it (e.g. "Na", "H").
 */
data class SpectralLine(val nm: Float, val label: String, val species: String)

/**
 * Small hand-picked line lists for common light sources. Deliberately not a full line database:
 * with a resolution of a few nm nearly every position is close to *some* line of *some* element,
 * so candidates are only meaningful from the lists that fit the source being measured.
 */
enum class LineSet(val lines: List<SpectralLine>) {
    /** Mercury lines plus the terbium / europium phosphor peaks of fluorescent lamps. */
    Mercury(
        listOf(
            SpectralLine(404.7f, "Hg", "Hg"),
            SpectralLine(407.8f, "Hg", "Hg"),
            SpectralLine(435.8f, "Hg", "Hg"),
            SpectralLine(487.7f, "Tb", "Tb"),
            SpectralLine(546.1f, "Hg", "Hg"),
            SpectralLine(577.0f, "Hg", "Hg"),
            SpectralLine(579.1f, "Hg", "Hg"),
            SpectralLine(611.6f, "Eu", "Eu"),
        ),
    ),
    Sodium(
        listOf(
            SpectralLine(568.8f, "Na", "Na"),
            SpectralLine(589.0f, "Na D2", "Na"),
            SpectralLine(589.6f, "Na D1", "Na"),
            SpectralLine(616.1f, "Na", "Na"),
            SpectralLine(819.5f, "Na", "Na"),
        ),
    ),
    /** The strongest neon lines (neon glow lamps, signs). */
    Neon(
        listOf(540.1f, 585.2f, 588.2f, 594.5f, 607.4f, 614.3f, 621.7f, 626.6f, 633.4f, 640.2f, 650.7f, 659.9f, 692.9f, 703.2f, 724.5f)
            .map { SpectralLine(it, "Ne", "Ne") },
    ),
    /** Balmer series. */
    Hydrogen(
        listOf(
            SpectralLine(397.0f, "Hε", "H"),
            SpectralLine(410.2f, "Hδ", "H"),
            SpectralLine(434.0f, "Hγ", "H"),
            SpectralLine(486.1f, "Hβ", "H"),
            SpectralLine(656.3f, "Hα", "H"),
        ),
    ),
    Helium(
        listOf(388.9f, 447.1f, 471.3f, 492.2f, 501.6f, 587.6f, 667.8f, 706.5f)
            .map { SpectralLine(it, "He", "He") },
    ),
    /** Dark lines of sunlight: solar absorption plus the atmosphere's oxygen (telluric) bands. */
    Fraunhofer(
        listOf(
            SpectralLine(393.4f, "Ca⁺ K", "Ca⁺"),
            SpectralLine(396.8f, "Ca⁺ H", "Ca⁺"),
            SpectralLine(410.2f, "Hδ", "H"),
            SpectralLine(430.8f, "Fe G", "Fe"),
            SpectralLine(486.1f, "Hβ F", "H"),
            SpectralLine(517.3f, "Mg b2", "Mg"),
            SpectralLine(518.4f, "Mg b1", "Mg"),
            SpectralLine(527.0f, "Fe E", "Fe"),
            SpectralLine(589.0f, "Na D2", "Na"),
            SpectralLine(589.6f, "Na D1", "Na"),
            SpectralLine(656.3f, "Hα C", "H"),
            SpectralLine(686.7f, "O₂ B", "O₂"),
            SpectralLine(759.4f, "O₂ A", "O₂"),
        ),
    ),
    /**
     * Atomic lines of flame tests. Some flame colors (Ca orange, Sr red, Cu green/blue) come
     * mostly from molecular bands, which are wide and not listed here.
     */
    FlameTest(
        listOf(
            SpectralLine(422.7f, "Ca", "Ca"),
            SpectralLine(460.7f, "Sr", "Sr"),
            SpectralLine(510.6f, "Cu", "Cu"),
            SpectralLine(521.8f, "Cu", "Cu"),
            SpectralLine(553.5f, "Ba", "Ba"),
            SpectralLine(589.0f, "Na D2", "Na"),
            SpectralLine(589.6f, "Na D1", "Na"),
            SpectralLine(610.4f, "Li", "Li"),
            SpectralLine(670.8f, "Li", "Li"),
            SpectralLine(766.5f, "K", "K"),
            SpectralLine(769.9f, "K", "K"),
            SpectralLine(780.0f, "Rb", "Rb"),
        ),
    ),
    /** Band heads of hydrocarbon flames (candle, gas stove, lighter). */
    GasFlame(
        listOf(
            SpectralLine(431.4f, "CH", "CH"),
            SpectralLine(473.7f, "C₂", "C₂"),
            SpectralLine(516.5f, "C₂", "C₂"),
            SpectralLine(563.5f, "C₂", "C₂"),
        ),
    ),
}

/** A known line near a measured wavelength; [delta] = measured − line (nm). */
data class LineMatch(val line: SpectralLine, val delta: Float)

/**
 * How far (nm) a measured position may be from a line to be offered as a candidate: about the
 * resolution of a slit + grating + webcam spectrometer plus a typical calibration error.
 */
const val LINE_MATCH_TOLERANCE_NM = 2f

/** The lines of [sets] without duplicates (the same line listed in several sets), sorted by wavelength. */
fun linesOf(sets: Collection<LineSet>): List<SpectralLine> =
    LineSet.entries.filter { it in sets }
        .flatMap { it.lines }
        .distinctBy { it.species to (it.nm * 10).roundToInt() }
        .sortedBy { it.nm }

/** Lines of [sets] within [tolerance] of [nm], nearest first. */
fun identifyLines(nm: Float, sets: Collection<LineSet>, tolerance: Float = LINE_MATCH_TOLERANCE_NM): List<LineMatch> =
    if (sets.isEmpty()) emptyList() else identifyLines(nm, linesOf(sets), tolerance)

/** [lines] within [tolerance] of [nm], nearest first. */
fun identifyLines(nm: Float, lines: List<SpectralLine>, tolerance: Float = LINE_MATCH_TOLERANCE_NM): List<LineMatch> {
    if (nm.isNaN()) return emptyList()
    return lines
        .map { LineMatch(it, nm - it.nm) }
        .filter { abs(it.delta) <= tolerance }
        .sortedBy { abs(it.delta) }
}
