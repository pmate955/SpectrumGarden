package hu.ha8mz.spectrumgarden.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import hu.ha8mz.spectrumgarden.data.SettingsStore
import hu.ha8mz.spectrumgarden.export.ExportResult
import hu.ha8mz.spectrumgarden.export.ExportSnapshot
import hu.ha8mz.spectrumgarden.export.SpectrumExporter
import hu.ha8mz.spectrumgarden.spectrum.AutoExposure
import hu.ha8mz.spectrumgarden.spectrum.Calibration
import hu.ha8mz.spectrumgarden.spectrum.CalibrationPoint
import hu.ha8mz.spectrumgarden.spectrum.ColorBandRenderer
import hu.ha8mz.spectrumgarden.spectrum.DisplayMode
import hu.ha8mz.spectrumgarden.spectrum.LineSet
import hu.ha8mz.spectrumgarden.spectrum.StoredSpectrum
import hu.ha8mz.spectrumgarden.spectrum.yScaleFor
import hu.ha8mz.spectrumgarden.spectrum.FrameStats
import hu.ha8mz.spectrumgarden.spectrum.ProcessingSettings
import hu.ha8mz.spectrumgarden.spectrum.Roi
import hu.ha8mz.spectrumgarden.spectrum.SpectrumFrame
import hu.ha8mz.spectrumgarden.spectrum.SpectrumProcessor
import hu.ha8mz.spectrumgarden.spectrum.displayToRaw
import hu.ha8mz.spectrumgarden.spectrum.fitLinear
import hu.ha8mz.spectrumgarden.usb.CameraSettings
import hu.ha8mz.spectrumgarden.usb.CameraState
import hu.ha8mz.spectrumgarden.usb.FrameListener
import hu.ha8mz.spectrumgarden.usb.UvcCameraController
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** Sections of the settings sheet. Calibration is a separate mode, not a section. */
enum class ControlTab { Roi, Camera, Processing, Reference }

/** Runtime CAMERA permission; Android requires it for USB video class devices. */
enum class CameraPermission { Unknown, Granted, Denied, PermanentlyDenied }

/**
 * An ongoing calibration: reference lines assigned so far, and the position (raw camera column)
 * the user selected on the chart and has not yet assigned a wavelength to.
 */
/** One-off messages for the UI. */
sealed interface UiEvent {
    data class Exported(val result: ExportResult) : UiEvent
    data class ExportFailed(val message: String) : UiEvent
}

data class CalibrationSession(
    val points: List<CalibrationPoint> = emptyList(),
    val selectedRawPixel: Float? = null,
)

data class SpectrometerUiState(
    val camera: CameraState = CameraState.Idle,
    val cameraPermission: CameraPermission = CameraPermission.Unknown,
    val cameraSettings: CameraSettings = CameraSettings(),
    val frameRate: Float = 0f,
    /** Brightest pixel of the latest frame, 0..1 (1 = saturated). */
    val peakLevel: Float = 0f,
    /** Mirror the image horizontally (the spectrometer delivers short wavelengths on the right). */
    val flipHorizontal: Boolean = true,
    val roi: Roi = Roi(),
    val processing: ProcessingSettings = ProcessingSettings(),
    /** The section shown in the settings sheet, or null when the sheet is closed. */
    val openSheet: ControlTab? = null,
    val calibration: Calibration? = null,
    /** Non-null while calibration mode is open. */
    val calibrationSession: CalibrationSession? = null,
    val isExporting: Boolean = false,
    /** Peak hold: the chart and the color band keep the highest values seen. */
    val peakHold: Boolean = false,
    /** Non-null while the save dialog is open: the label it starts with (the previous one). */
    val saveDialogLabel: String? = null,
    val dark: StoredSpectrum? = null,
    val reference: StoredSpectrum? = null,
    val displayMode: DisplayMode = DisplayMode.Intensity,
    /** Show the reference as a dashed curve in intensity mode. */
    val showReferenceCurve: Boolean = true,
    /** The live camera image can be hidden to give the chart more room. */
    val previewVisible: Boolean = true,
    /** Height of the portrait settings sheet in dp (set by dragging its handle); null: default. */
    val sheetHeight: Float? = null,
    /** The camera image is shown full size (16:9, ROI editable) instead of as a strip around the ROI. */
    val previewExpanded: Boolean = false,
    /**
     * Markers placed by the user, as raw camera columns (like calibration points), so they stay
     * on the same spectral position when the ROI or the mirroring changes.
     */
    val markers: List<Float> = emptyList(),
    /** Index in [markers] of the marker being dragged, if any. */
    val draggedMarker: Int? = null,
    /** The dragged marker is off the chart and will be removed when released. */
    val draggedMarkerRemoving: Boolean = false,
    /** Known line lists drawn on the calibrated chart and used to name peaks and markers. */
    val lineSets: Set<LineSet> = emptySet(),
) {
    val isStreaming: Boolean get() = camera is CameraState.Streaming
    val imageWidth: Int get() = (camera as? CameraState.Streaming)?.info?.width ?: 0

    /**
     * The exposure in effect (100 µs units), or null if the camera decides it. Auto exposure is
     * done by the app and known, except with cameras that report no exposure range, where the
     * camera's own auto mode is used.
     */
    val effectiveExposure: Int?
        get() {
            val hasRange = (camera as? CameraState.Streaming)?.info?.exposureRange != null
            return cameraSettings.takeUnless { it.autoExposure && !hasRange }?.exposure
        }
}

/**
 * The camera image around the ROI, colorized by the calibrated wavelengths.
 * Column `i` of [bitmap] is display column [firstPixel] + i.
 */
class ColorBand(val bitmap: Bitmap, val firstPixel: Int)

class SpectrometerViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SettingsStore(application)
    private val camera = UvcCameraController(application)
    private val frameStats = FrameStats()
    private val processor = SpectrumProcessor()
    private val locateRequested = AtomicBoolean(false)
    private val exporter = SpectrumExporter(application)
    private val autoExposure = AutoExposure()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _events.receiveAsFlow()

    private val _uiState = MutableStateFlow(
        SpectrometerUiState(
            cameraSettings = store.loadCamera(),
            flipHorizontal = store.loadFlip(),
            roi = store.loadRoi(),
            processing = store.loadProcessing(),
            previewVisible = store.loadPreviewVisible(),
            sheetHeight = store.loadSheetHeight(),
            dark = store.loadDark(),
            reference = store.loadReference(),
            calibration = store.loadCalibration(),
            markers = store.loadMarkers(),
            lineSets = store.loadLineSets(),
        ),
    )
    val uiState: StateFlow<SpectrometerUiState> = _uiState.asStateFlow()

    /** Latest spectrum; kept separate from [uiState] because it changes with every frame. */
    private val _spectrum = MutableStateFlow<SpectrumFrame?>(null)
    val spectrum: StateFlow<SpectrumFrame?> = _spectrum.asStateFlow()

    /** Colorized camera band; null while uncalibrated (or calibrating). */
    private val _colorBand = MutableStateFlow<ColorBand?>(null)
    val colorBand: StateFlow<ColorBand?> = _colorBand.asStateFlow()

    private val colorBandRenderer = ColorBandRenderer()
    private var colorBandPixels = IntArray(0)

    /**
     * Bitmaps are reused in rotation so that a new one is not allocated for every frame; with
     * three of them the one being filled is never the one on screen.
     */
    private val colorBandBitmaps = arrayOfNulls<Bitmap>(COLOR_BAND_BUFFERS)
    private var colorBandIndex = 0

    /** Peak hold buffer of the color band (camera thread), and what it was made for. */
    private var bandHold: IntArray? = null
    private var bandHoldKey: Any? = null
    @Volatile private var bandHoldReset = false

    private var visible = false

    init {
        _uiState.value.let {
            processor.roi = it.roi
            processor.flipHorizontal = it.flipHorizontal
            processor.settings = it.processing
            processor.dark = it.dark
            processor.reference = it.reference
        }
        camera.frameListener = FrameListener { luma, width, height ->
            frameStats.onFrame(luma, width, height)
            if (locateRequested.getAndSet(false)) {
                processor.locateBand(luma, width, height)?.let(::updateRoi)
            }
            val frame = processor.process(luma, width, height)
            _spectrum.value = frame
            if (frame != null) runAutoExposure()
            _colorBand.value = renderColorBand(luma, width, height, frame)
        }
        viewModelScope.launch {
            camera.state.collect { state ->
                if (state !is CameraState.Streaming) {
                    frameStats.reset()
                    _spectrum.value = null
                    _colorBand.value = null
                }
                _uiState.update { it.copy(camera = state) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(STATS_INTERVAL_MS)
                if (_uiState.value.isStreaming) {
                    val snapshot = frameStats.snapshot()
                    _uiState.update { it.copy(frameRate = snapshot.fps, peakLevel = snapshot.peakLevel) }
                }
            }
        }
    }

    /** Called on the camera thread after each processed frame. */
    private fun runAutoExposure() {
        val state = _uiState.value
        // A held curve made of frames with different exposures would mean nothing.
        if (!state.cameraSettings.autoExposure || state.peakHold) return
        val range = (state.camera as? CameraState.Streaming)?.info?.exposureRange ?: return
        val next = autoExposure.update(
            processor.framePeak, processor.frameClipped, state.cameraSettings.exposure, range.min, range.max,
        ) ?: return
        updateCameraSettings { it.copy(exposure = next) }
        // The time-averaged curve would mix the old and new brightness for a while.
        processor.resetHistory()
    }

    /** The calibration as the chart applies it: saved, not calibrating, direction matching the mirroring. */
    private fun activeCalibration(state: SpectrometerUiState, width: Int): Calibration? =
        state.calibration?.takeIf {
            state.calibrationSession == null && width > 0 && it.displayDispersion(state.flipHorizontal, width) > 0f
        }

    /** Called on the camera thread. */
    private fun renderColorBand(luma: java.nio.ByteBuffer, width: Int, height: Int, frame: SpectrumFrame?): ColorBand? {
        val state = _uiState.value
        val calibration = activeCalibration(state, width) ?: return null
        if (frame == null || width < 4 || height < 1 || luma.limit() < width * height) return null
        val roi = processor.roi
        val (w, h) = colorBandRenderer.outputSize(roi, width, height)
        if (colorBandPixels.size < w * h) colorBandPixels = IntArray(w * h)

        // Scaled like the curve: its highest point (time averaged, dark subtracted) is full
        // brightness, whatever percentage of the sensor range it reaches.
        var gain = 1f
        var offset: FloatArray? = null
        if (state.processing.normalizeBand) {
            var peak = 0f
            for (v in frame.intensity) if (!v.isNaN() && v > peak) peak = v
            gain = 255f / peak.coerceAtLeast(MIN_BAND_PEAK)
            if (frame.darkApplied) offset = processor.dark?.values
        }
        val hold = if (state.peakHold) {
            val key = Triple(roi.toPixels(width, height), state.flipHorizontal, width to height)
            if (bandHoldReset || bandHold == null || bandHoldKey != key) {
                bandHoldReset = false
                bandHold = colorBandRenderer.newHold(roi, width, height)
                bandHoldKey = key
            }
            bandHold
        } else {
            bandHold = null
            null
        }
        val firstPixel = colorBandRenderer.render(
            luma, width, height, roi, state.flipHorizontal, calibration, colorBandPixels, gain, offset, hold,
        )

        colorBandIndex = (colorBandIndex + 1) % COLOR_BAND_BUFFERS
        val bitmap = colorBandBitmaps[colorBandIndex]?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { colorBandBitmaps[colorBandIndex] = it }
        bitmap.setPixels(colorBandPixels, 0, w, 0, 0, w, h)
        return ColorBand(bitmap, firstPixel)
    }

    fun onStart() {
        visible = true
        startCameraIfAllowed()
    }

    fun onStop() {
        visible = false
        camera.stop()
    }

    fun onCameraPermissionChanged(permission: CameraPermission) {
        _uiState.update { it.copy(cameraPermission = permission) }
        startCameraIfAllowed()
    }

    private fun startCameraIfAllowed() {
        if (visible && _uiState.value.cameraPermission == CameraPermission.Granted) {
            camera.start(_uiState.value.cameraSettings)
        }
    }

    fun retryConnection() = camera.retry()

    fun setPreviewTexture(texture: SurfaceTexture) = camera.setPreviewTexture(texture)

    fun releasePreviewTexture(texture: SurfaceTexture) = camera.releasePreviewTexture(texture)

    /** Opens the settings sheet on [tab], or closes it with null. */
    fun openSheet(tab: ControlTab?) = _uiState.update { it.copy(openSheet = tab) }

    fun setPreviewVisible(visible: Boolean) {
        _uiState.update { it.copy(previewVisible = visible) }
        store.savePreviewVisible(visible)
    }

    fun setSheetHeight(dp: Float) {
        _uiState.update { it.copy(sheetHeight = dp) }
        store.saveSheetHeight(dp)
    }

    fun setPreviewExpanded(expanded: Boolean) = _uiState.update { it.copy(previewExpanded = expanded) }

    /** Thread-safe: also called from the camera thread by the auto exposure. */
    fun updateCameraSettings(transform: (CameraSettings) -> CameraSettings) {
        val newSettings = _uiState.updateAndGet { it.copy(cameraSettings = transform(it.cameraSettings)) }.cameraSettings
        camera.applySettings(newSettings)
        store.saveCamera(newSettings)
    }

    /** Thread-safe: also called from the camera thread after an automatic band search. */
    fun updateRoi(roi: Roi) {
        val normalized = roi.normalized()
        processor.roi = normalized
        _uiState.update { it.copy(roi = normalized) }
        store.saveRoi(normalized)
    }

    fun resetRoi() = updateRoi(Roi())

    /** Finds the spectrum band in the next frame and moves the ROI onto it. */
    fun locateBand() = locateRequested.set(true)

    fun setFlip(flip: Boolean) {
        val state = _uiState.value
        // Keep the ROI on the same image region: mirror it along with the image.
        val mirrored = state.roi.copy(startX = 1f - state.roi.endX, endX = 1f - state.roi.startX)
        processor.flipHorizontal = flip
        _uiState.update { it.copy(flipHorizontal = flip) }
        store.saveFlip(flip)
        updateRoi(mirrored)
    }

    fun updateProcessing(transform: (ProcessingSettings) -> ProcessingSettings) {
        val newSettings = transform(_uiState.value.processing)
        processor.settings = newSettings
        _uiState.update { it.copy(processing = newSettings) }
        store.saveProcessing(newSettings)
    }

    fun resetHistory() {
        processor.resetHistory()
        bandHoldReset = true
    }

    fun setPeakHold(on: Boolean) {
        processor.peakHold = on
        bandHoldReset = true
        _uiState.update { it.copy(peakHold = on) }
    }

    // --- Dark frame & reference ----------------------------------------------------------------

    private fun currentExposure(): Int? = _uiState.value.effectiveExposure

    /** Stores the current (time-averaged) spectrum as dark frame; take it with the light blocked. */
    fun captureDark() {
        val dark = processor.captureCurrent(currentExposure()) ?: return
        processor.dark = dark
        _uiState.update { it.copy(dark = dark) }
        store.saveDark(dark)
    }

    fun clearDark() {
        processor.dark = null
        _uiState.update { it.copy(dark = null) }
        store.saveDark(null)
    }

    /** Stores the current spectrum as reference (light source without the sample). */
    fun captureReference() {
        val reference = processor.captureCurrent(currentExposure()) ?: return
        processor.reference = reference
        _uiState.update { it.copy(reference = reference) }
        store.saveReference(reference)
    }

    fun clearReference() {
        processor.reference = null
        processor.displayMode = DisplayMode.Intensity
        _uiState.update { it.copy(reference = null, displayMode = DisplayMode.Intensity) }
        store.saveReference(null)
    }

    fun setDisplayMode(mode: DisplayMode) {
        processor.displayMode = mode
        _uiState.update { it.copy(displayMode = mode) }
    }

    fun setShowReferenceCurve(show: Boolean) = _uiState.update { it.copy(showReferenceCurve = show) }

    // --- Export --------------------------------------------------------------------------------

    /** The spectrum frozen when Save was tapped, waiting for the user to name the sample. */
    private var pendingExport: ExportSnapshot? = null

    /** The label of the last save; offered again, since a sample is often measured repeatedly. */
    private var lastExportLabel = ""

    /** Freezes the current spectrum and opens the dialog that asks what was measured. */
    fun export() {
        if (_uiState.value.isExporting || pendingExport != null) return
        pendingExport = snapshot() ?: return
        _uiState.update { it.copy(saveDialogLabel = lastExportLabel) }
    }

    fun cancelExport() {
        pendingExport?.colorBand?.recycle()
        pendingExport = null
        _uiState.update { it.copy(saveDialogLabel = null) }
    }

    /** Saves the frozen spectrum as PNG + CSV, with [label] in the file names and on the chart. */
    fun confirmExport(label: String) {
        val snapshot = pendingExport ?: return
        pendingExport = null
        lastExportLabel = label.trim()
        snapshot.label = lastExportLabel
        _uiState.update { it.copy(saveDialogLabel = null, isExporting = true) }
        viewModelScope.launch {
            try {
                _events.send(UiEvent.Exported(exporter.export(snapshot)))
            } catch (e: Exception) {
                _events.send(UiEvent.ExportFailed(e.message ?: e.javaClass.simpleName))
            } finally {
                _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    private fun snapshot(): ExportSnapshot? {
        val state = _uiState.value
        val frame = _spectrum.value ?: return null
        val info = (state.camera as? CameraState.Streaming)?.info ?: return null

        val flip = state.flipHorizontal
        val calibration = activeCalibration(state, info.width)
        val wavelengths = calibration?.let { cal ->
            FloatArray(frame.values.size) { i -> cal.nmAtDisplay((frame.firstPixel + i).toFloat(), flip, info.width) }
        }
        val band = _colorBand.value?.takeIf { calibration != null }
        return ExportSnapshot(
            timestamp = LocalDateTime.now(),
            deviceName = info.deviceName,
            imageWidth = info.width,
            imageHeight = info.height,
            streamFormat = info.format.name,
            exposureMs = state.effectiveExposure?.let { it / 10f },
            roi = state.roi.toPixels(info.width, info.height),
            frame = frame,
            markers = state.markers.map { displayToRaw(it, flip, info.width) }
                .filter { it >= frame.firstPixel && it <= frame.lastPixel }
                .sorted(),
            wavelengths = wavelengths,
            calibration = calibration,
            dispersion = calibration?.displayDispersion(flip, info.width),
            yScale = yScaleFor(frame.mode, frame.values, state.processing.autoScale),
            // A copy: the live bitmaps are refilled by the camera thread.
            colorBand = band?.bitmap?.copy(Bitmap.Config.ARGB_8888, false),
            colorBandFirstPixel = band?.firstPixel ?: 0,
            lineSets = state.lineSets,
        )
    }

    // --- Markers -------------------------------------------------------------------------------

    /** Snap tolerance (display pixels) of the current marker drag. */
    private var markerDragTolerance = 0f

    /**
     * Long press on the chart at [displayPixel] (absolute display column): picks up the marker
     * within [tolerance] pixels, or places a new one there (snapped to a detected peak).
     * Returns false if nothing was picked up (no stream, or the marker limit is reached).
     */
    fun startMarkerDrag(displayPixel: Float, tolerance: Float): Boolean {
        val state = _uiState.value
        val width = state.imageWidth
        if (width == 0) return false
        markerDragTolerance = tolerance
        val distances = state.markers.map { abs(displayToRaw(it, state.flipHorizontal, width) - displayPixel) }
        val nearest = distances.indices.minByOrNull { distances[it] }?.takeIf { distances[it] <= tolerance }
        if (nearest != null) {
            _uiState.update { it.copy(draggedMarker = nearest, draggedMarkerRemoving = false) }
            return true
        }
        if (state.markers.size >= MAX_MARKERS) return false
        val raw = displayToRaw(snapToPeak(displayPixel, tolerance), state.flipHorizontal, width)
        _uiState.update {
            it.copy(markers = it.markers + raw, draggedMarker = it.markers.size, draggedMarkerRemoving = false)
        }
        return true
    }

    /** Moves the dragged marker under the finger; [outside]: the finger left the chart. */
    fun moveMarker(displayPixel: Float, outside: Boolean) = _uiState.update { state ->
        val index = state.draggedMarker ?: return@update state
        if (state.imageWidth == 0) return@update state
        val raw = displayToRaw(displayPixel, state.flipHorizontal, state.imageWidth)
        state.copy(
            markers = state.markers.toMutableList().also { it[index] = raw },
            draggedMarkerRemoving = outside,
        )
    }

    /** Drops the dragged marker: removed if released off the chart, else snapped to a near peak. */
    fun endMarkerDrag() {
        _uiState.update { state ->
            val index = state.draggedMarker ?: return@update state
            val markers = state.markers.toMutableList()
            if (state.draggedMarkerRemoving || state.imageWidth == 0) {
                markers.removeAt(index)
            } else {
                val width = state.imageWidth
                val display = displayToRaw(markers[index], state.flipHorizontal, width)
                markers[index] = displayToRaw(snapToPeak(display, markerDragTolerance), state.flipHorizontal, width)
            }
            state.copy(markers = markers, draggedMarker = null, draggedMarkerRemoving = false)
        }
        store.saveMarkers(_uiState.value.markers)
    }

    fun clearMarkers() {
        _uiState.update { it.copy(markers = emptyList(), draggedMarker = null, draggedMarkerRemoving = false) }
        store.saveMarkers(emptyList())
    }

    /** Sub-pixel position of the detected peak nearest to [displayPixel] within [tolerance], or [displayPixel]. */
    private fun snapToPeak(displayPixel: Float, tolerance: Float): Float =
        _spectrum.value?.peaks
            ?.minByOrNull { abs(it.exactPosition - displayPixel) }
            ?.takeIf { abs(it.exactPosition - displayPixel) <= tolerance }
            ?.exactPosition
            ?: displayPixel

    // --- Reference lines -----------------------------------------------------------------------

    fun toggleLineSet(set: LineSet) {
        val sets = _uiState.updateAndGet { it.copy(lineSets = if (set in it.lineSets) it.lineSets - set else it.lineSets + set) }.lineSets
        store.saveLineSets(sets)
    }

    fun clearLineSets() {
        _uiState.update { it.copy(lineSets = emptySet()) }
        store.saveLineSets(emptySet())
    }

    // --- Calibration ---------------------------------------------------------------------------

    fun startCalibration() = _uiState.update { it.copy(calibrationSession = CalibrationSession(), openSheet = null) }

    fun cancelCalibration() = _uiState.update { it.copy(calibrationSession = null) }

    /**
     * Selects the chart position the user tapped ([displayPixel], absolute display column).
     * Snaps to the nearest detected peak within [tolerance] pixels, using its sub-pixel position.
     */
    fun selectCalibrationPosition(displayPixel: Float, tolerance: Float) {
        val state = _uiState.value
        if (state.calibrationSession == null || state.imageWidth == 0) return
        val raw = displayToRaw(snapToPeak(displayPixel, tolerance), state.flipHorizontal, state.imageWidth)
        _uiState.update { it.copy(calibrationSession = it.calibrationSession?.copy(selectedRawPixel = raw)) }
    }

    /** Assigns a wavelength to the selected position, replacing points at the same place or wavelength. */
    fun assignCalibrationWavelength(nm: Float) = _uiState.update { state ->
        val session = state.calibrationSession ?: return@update state
        val raw = session.selectedRawPixel ?: return@update state
        val points = session.points.filterNot { abs(it.rawPixel - raw) < 2f || abs(it.nm - nm) < 0.05f } +
            CalibrationPoint(raw, nm)
        state.copy(calibrationSession = CalibrationSession(points.sortedBy { it.nm }, selectedRawPixel = null))
    }

    fun removeCalibrationPoint(point: CalibrationPoint) = _uiState.update { state ->
        val session = state.calibrationSession ?: return@update state
        state.copy(calibrationSession = session.copy(points = session.points - point))
    }

    fun saveCalibration() {
        val state = _uiState.value
        val session = state.calibrationSession ?: return
        if (state.imageWidth == 0 || fitLinear(session.points) == null) return
        val calibration = Calibration(session.points, state.imageWidth)
        store.saveCalibration(calibration)
        _uiState.update { it.copy(calibration = calibration, calibrationSession = null) }
    }

    fun clearCalibration() {
        store.saveCalibration(null)
        _uiState.update { it.copy(calibration = null) }
    }

    override fun onCleared() {
        camera.frameListener = null
        camera.release()
    }

    private companion object {
        const val STATS_INTERVAL_MS = 500L
        const val COLOR_BAND_BUFFERS = 3

        /** Peaks below this (of 255) are not stretched further, so darkness does not become noise. */
        const val MIN_BAND_PEAK = 8f
        const val MAX_MARKERS = 12
    }
}
