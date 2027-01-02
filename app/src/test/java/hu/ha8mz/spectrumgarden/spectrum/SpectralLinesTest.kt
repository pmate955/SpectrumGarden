package hu.ha8mz.spectrumgarden.spectrum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectralLinesTest {

    @Test
    fun `finds both sodium D lines, nearest first`() {
        val matches = identifyLines(589.5f, setOf(LineSet.Sodium))
        assertEquals(listOf("Na D1", "Na D2"), matches.map { it.line.label })
        assertEquals(-0.1f, matches[0].delta, 1e-4f)
    }

    @Test
    fun `nothing outside the tolerance or without active sets`() {
        assertTrue(identifyLines(600f, setOf(LineSet.Sodium)).isEmpty())
        assertTrue(identifyLines(589.0f, emptySet()).isEmpty())
        assertTrue(identifyLines(Float.NaN, setOf(LineSet.Sodium)).isEmpty())
    }

    @Test
    fun `a line listed in several sets is offered once`() {
        val matches = identifyLines(589.0f, setOf(LineSet.Sodium, LineSet.Fraunhofer, LineSet.FlameTest), tolerance = 0.2f)
        assertEquals(1, matches.size)
        assertEquals("Na", matches[0].line.species)
    }

    @Test
    fun `different species at the same place are all candidates`() {
        // Hα (hydrogen) and the 656.3 nm Fraunhofer C line are the same; neon 659.9 is also near.
        val matches = identifyLines(657.5f, setOf(LineSet.Hydrogen, LineSet.Neon), tolerance = 3f)
        assertEquals(listOf("H", "Ne"), matches.map { it.line.species })
    }

    @Test
    fun `merged lines are sorted by wavelength`() {
        val nm = linesOf(LineSet.entries.toSet()).map { it.nm }
        assertEquals(nm.sorted(), nm)
    }
}
