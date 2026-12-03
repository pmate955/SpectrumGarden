package hu.ha8mz.spectrumgarden.export

import hu.ha8mz.spectrumgarden.spectrum.Calibration
import hu.ha8mz.spectrumgarden.spectrum.CalibrationPoint
import hu.ha8mz.spectrumgarden.spectrum.DisplayMode
import hu.ha8mz.spectrumgarden.spectrum.Peak
import hu.ha8mz.spectrumgarden.spectrum.RoiPixels
import hu.ha8mz.spectrumgarden.spectrum.SpectrumFrame
import hu.ha8mz.spectrumgarden.spectrum.yScaleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class CsvWriterTest {

    private fun snapshot(calibrated: Boolean): ExportSnapshot {
        val frame = SpectrumFrame(floatArrayOf(10f, 255f, 127.5f), firstPixel = 100, peaks = listOf(Peak(101, 255f)), booleanArrayOf(false, true, false))
        val cal = Calibration(listOf(CalibrationPoint(0f, 400f), CalibrationPoint(10f, 405f)), 1920)
        return ExportSnapshot(
            timestamp = LocalDateTime.of(2026, 11, 26, 20, 51, 3),
            deviceName = "USB-ZH",
            imageWidth = 1920,
            imageHeight = 1080,
            streamFormat = "MJPEG",
            exposureMs = 66.4f,
            roi = RoiPixels(100, 103, 500, 560),
            frame = frame,
            wavelengths = if (calibrated) floatArrayOf(450f, 450.5f, 451f) else null,
            calibration = if (calibrated) cal else null,
            dispersion = if (calibrated) 0.5f else null,
            yScale = yScaleFor(DisplayMode.Intensity, null, autoScale = false),
        )
    }

    @Test
    fun calibratedCsvHasWavelengthColumnAndMetadata() {
        val csv = CsvWriter.build(snapshot(calibrated = true))
        val lines = csv.trimEnd().lines()
        assertTrue(lines.first().startsWith("# source"))
        assertTrue(csv.contains("# exposure_ms: 66.4"))
        assertTrue(csv.contains("# peaks_nm: 450.5"))
        val header = lines.indexOf(CsvWriter.HEADER)
        assertEquals("100,450.000,10.000,0.03922,0,,,", lines[header + 1])
        assertEquals("101,450.500,255.000,1.00000,1,,,", lines[header + 2])
        assertEquals(header + 4, lines.size)
    }

    @Test
    fun uncalibratedCsvLeavesWavelengthEmpty() {
        val csv = CsvWriter.build(snapshot(calibrated = false))
        assertTrue(csv.contains("# calibration: none"))
        assertTrue(csv.contains("# peaks_px: 101.0"))
        assertTrue(csv.lines().contains("102,,127.500,0.50000,0,,,"))
    }

    @Test
    fun fileNameUsesTimestamp() {
        assertEquals("spectrum_2026-11-26_20-51-03", snapshot(true).baseFileName)
    }

    @Test
    fun fileNameAppendsSafeLabel() {
        val s = snapshot(true).apply { label = "  Neon lamp / 2. próba: \"jó\"?  " }
        assertEquals("spectrum_2026-11-26_20-51-03_Neon_lamp_2._próba_jó", s.baseFileName)
        assertEquals("", ExportSnapshot.fileNamePart(" ?*/ "))
        assertEquals(60, ExportSnapshot.fileNamePart("a".repeat(100)).length)
    }

    @Test
    fun labelIsWrittenAsSampleLine() {
        val csv = CsvWriter.build(snapshot(true).apply { label = "Neon\nlamp" })
        assertTrue(csv.contains("# sample: Neon lamp\n"))
        assertTrue(!CsvWriter.build(snapshot(true)).contains("# sample"))
    }

    @Test
    fun referenceAddsTransmissionAndAbsorbance() {
        val frame = SpectrumFrame(
            values = floatArrayOf(0.5f, Float.NaN),
            firstPixel = 0,
            peaks = emptyList(),
            intensity = floatArrayOf(50f, 1f),
            reference = floatArrayOf(100f, 1f),
            mode = DisplayMode.Transmission,
        )
        val base = snapshot(calibrated = false)
        val s = ExportSnapshot(
            base.timestamp, base.deviceName, base.imageWidth, base.imageHeight, base.streamFormat, null,
            base.roi, frame, null, null, null, base.yScale,
        )
        val csv = CsvWriter.build(s)
        assertTrue(csv.contains("# display_mode: transmission"))
        assertTrue(csv.lines().contains("0,,50.000,0.19608,0,100.000,0.50000,0.3010"))
        assertTrue(csv.lines().contains("1,,1.000,0.00392,0,1.000,,"))
    }
}
