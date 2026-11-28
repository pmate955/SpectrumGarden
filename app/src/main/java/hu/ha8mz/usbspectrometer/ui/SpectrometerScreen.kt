package hu.ha8mz.usbspectrometer.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.spectrum.CalibrationPoint
import hu.ha8mz.usbspectrometer.spectrum.DisplayMode
import hu.ha8mz.usbspectrometer.spectrum.Peak
import hu.ha8mz.usbspectrometer.spectrum.ProcessingSettings
import hu.ha8mz.usbspectrometer.spectrum.Roi
import hu.ha8mz.usbspectrometer.spectrum.SpectrumFrame
import hu.ha8mz.usbspectrometer.spectrum.displayToRaw
import hu.ha8mz.usbspectrometer.export.interpolate
import hu.ha8mz.usbspectrometer.spectrum.fitLinear
import hu.ha8mz.usbspectrometer.spectrum.formatValue
import hu.ha8mz.usbspectrometer.spectrum.wavelengthToColor
import hu.ha8mz.usbspectrometer.spectrum.yScaleFor
import hu.ha8mz.usbspectrometer.ui.components.CalibrationTab
import hu.ha8mz.usbspectrometer.ui.components.CameraControls
import hu.ha8mz.usbspectrometer.ui.components.CameraPreviewPane
import hu.ha8mz.usbspectrometer.ui.components.ControlPanel
import hu.ha8mz.usbspectrometer.ui.components.ControlPlaceholder
import hu.ha8mz.usbspectrometer.ui.components.LineMarker
import hu.ha8mz.usbspectrometer.ui.components.PeakMarker
import hu.ha8mz.usbspectrometer.ui.components.ProcessingControls
import hu.ha8mz.usbspectrometer.ui.components.ReferenceControls
import hu.ha8mz.usbspectrometer.ui.components.RoiControls
import hu.ha8mz.usbspectrometer.ui.components.SpectrumChart
import hu.ha8mz.usbspectrometer.ui.components.MarkerColor
import hu.ha8mz.usbspectrometer.ui.components.MarkerDragCallbacks
import hu.ha8mz.usbspectrometer.ui.components.UserMarker
import hu.ha8mz.usbspectrometer.ui.components.rememberChartZoom
import hu.ha8mz.usbspectrometer.ui.components.sampleSpectrum
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.Cyan
import hu.ha8mz.usbspectrometer.ui.theme.ErrorRed
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen
import hu.ha8mz.usbspectrometer.usb.CameraSettings
import hu.ha8mz.usbspectrometer.usb.CameraState
import hu.ha8mz.usbspectrometer.usb.ExposureRange
import hu.ha8mz.usbspectrometer.usb.FrameFormat
import hu.ha8mz.usbspectrometer.usb.StreamInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Callbacks from the screen to the view model. */
private class ScreenActions(
    val onTabSelected: (ControlTab) -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPreviewTexture: (SurfaceTexture) -> Unit = {},
    val onPreviewTextureDestroyed: (SurfaceTexture) -> Unit = {},
    val onPreviewVisibleChange: (Boolean) -> Unit = {},
    val onCameraSettingsChange: ((CameraSettings) -> CameraSettings) -> Unit = {},
    val onRequestCameraPermission: () -> Unit = {},
    val onRoiChange: (Roi) -> Unit = {},
    val onFlipChange: (Boolean) -> Unit = {},
    val onLocateBand: () -> Unit = {},
    val onResetRoi: () -> Unit = {},
    val onProcessingChange: ((ProcessingSettings) -> ProcessingSettings) -> Unit = {},
    val onResetHistory: () -> Unit = {},
    val onCaptureDark: () -> Unit = {},
    val onClearDark: () -> Unit = {},
    val onCaptureReference: () -> Unit = {},
    val onClearReference: () -> Unit = {},
    val onDisplayModeChange: (DisplayMode) -> Unit = {},
    val onShowReferenceCurveChange: (Boolean) -> Unit = {},
    val onChartTap: (Float, Float) -> Unit = { _, _ -> },
    val onMarkerDragStart: (Float, Float) -> Boolean = { _, _ -> false },
    val onMarkerDragMove: (Float, Boolean) -> Unit = { _, _ -> },
    val onMarkerDragEnd: () -> Unit = {},
    val onClearMarkers: () -> Unit = {},
    val onStartCalibration: () -> Unit = {},
    val onAssignWavelength: (Float) -> Unit = {},
    val onRemoveCalibrationPoint: (CalibrationPoint) -> Unit = {},
    val onSaveCalibration: () -> Unit = {},
    val onCancelCalibration: () -> Unit = {},
    val onClearCalibration: () -> Unit = {},
)

@Composable
fun SpectrometerScreen(viewModel: SpectrometerViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Exported -> {
                    val result = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.export_saved, event.result.location),
                        actionLabel = if (event.result.shareable) context.getString(R.string.action_share) else null,
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "*/*"
                            putParcelableArrayListExtra(
                                Intent.EXTRA_STREAM,
                                arrayListOf(event.result.pngUri, event.result.csvUri),
                            )
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(share, context.getString(R.string.export_share_title)))
                    }
                }
                is UiEvent.ExportFailed -> snackbarHostState.showSnackbar(
                    context.getString(R.string.export_failed, event.message),
                    withDismissAction = true,
                )
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val permission = when {
            granted -> CameraPermission.Granted
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true -> CameraPermission.Denied
            else -> CameraPermission.PermanentlyDenied
        }
        viewModel.onCameraPermissionChanged(permission)
    }

    // Open the camera only while the app is visible. The permission is re-checked on every start
    // because it may have been granted in the system settings meanwhile.
    LifecycleStartEffect(viewModel) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.onCameraPermissionChanged(CameraPermission.Granted)
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }

    LaunchedEffect(Unit) {
        if (viewModel.uiState.value.cameraPermission != CameraPermission.Granted) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    SpectrometerScreenContent(
        state = state,
        spectrum = viewModel.spectrum,
        snackbarHostState = snackbarHostState,
        actions = ScreenActions(
            onTabSelected = viewModel::selectTab,
            onSave = viewModel::export,
            onRetry = viewModel::retryConnection,
            onPreviewTexture = viewModel::setPreviewTexture,
            onPreviewTextureDestroyed = viewModel::releasePreviewTexture,
            onPreviewVisibleChange = viewModel::setPreviewVisible,
            onCameraSettingsChange = viewModel::updateCameraSettings,
            onRequestCameraPermission = {
                if (state.cameraPermission == CameraPermission.PermanentlyDenied) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                } else {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onRoiChange = viewModel::updateRoi,
            onFlipChange = viewModel::setFlip,
            onLocateBand = viewModel::locateBand,
            onResetRoi = viewModel::resetRoi,
            onProcessingChange = viewModel::updateProcessing,
            onResetHistory = viewModel::resetHistory,
            onCaptureDark = viewModel::captureDark,
            onClearDark = viewModel::clearDark,
            onCaptureReference = viewModel::captureReference,
            onClearReference = viewModel::clearReference,
            onDisplayModeChange = viewModel::setDisplayMode,
            onShowReferenceCurveChange = viewModel::setShowReferenceCurve,
            onChartTap = viewModel::selectCalibrationPosition,
            onMarkerDragStart = viewModel::startMarkerDrag,
            onMarkerDragMove = viewModel::moveMarker,
            onMarkerDragEnd = viewModel::endMarkerDrag,
            onClearMarkers = viewModel::clearMarkers,
            onStartCalibration = viewModel::startCalibration,
            onAssignWavelength = viewModel::assignCalibrationWavelength,
            onRemoveCalibrationPoint = viewModel::removeCalibrationPoint,
            onSaveCalibration = viewModel::saveCalibration,
            onCancelCalibration = viewModel::cancelCalibration,
            onClearCalibration = viewModel::clearCalibration,
        ),
    )
}

@Composable
private fun SpectrometerScreenContent(
    state: SpectrometerUiState,
    spectrum: StateFlow<SpectrumFrame?>,
    actions: ScreenActions,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    // No app bar: the device status lives on the preview and the actions next to the chart,
    // leaving the height for the spectrum and the controls.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)),
        ) {
            if (maxWidth > maxHeight) {
                LandscapeLayout(state, spectrum, actions)
            } else {
                PortraitLayout(state, spectrum, actions)
            }
        }
    }
}

@Composable
private fun LandscapeLayout(state: SpectrometerUiState, spectrum: StateFlow<SpectrumFrame?>, actions: ScreenActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpectrumCard(
            spectrumFlow = spectrum,
            state = state,
            actions = actions,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        Column(
            modifier = Modifier
                .width(360.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Preview(state, actions)
            Controls(
                state = state,
                actions = actions,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PortraitLayout(state: SpectrometerUiState, spectrum: StateFlow<SpectrumFrame?>, actions: ScreenActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Preview(state, actions)
        SpectrumCard(
            spectrumFlow = spectrum,
            state = state,
            actions = actions,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        Controls(
            state = state,
            actions = actions,
            modifier = Modifier
                .height(320.dp)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun Preview(state: SpectrometerUiState, actions: ScreenActions) {
    CameraPreviewPane(
        camera = state.camera,
        cameraPermission = state.cameraPermission,
        onRequestCameraPermission = actions.onRequestCameraPermission,
        flipHorizontal = state.flipHorizontal,
        frameRate = state.frameRate,
        roi = state.roi,
        onRoiChange = actions.onRoiChange,
        visible = state.previewVisible,
        onVisibleChange = actions.onPreviewVisibleChange,
        onPreviewTexture = actions.onPreviewTexture,
        onPreviewTextureDestroyed = actions.onPreviewTextureDestroyed,
        onRetry = actions.onRetry,
    )
}

@Composable
private fun Controls(state: SpectrometerUiState, actions: ScreenActions, modifier: Modifier) {
    ControlPanel(
        selectedTab = state.selectedTab,
        onTabSelected = actions.onTabSelected,
        modifier = modifier,
    ) { tab ->
        val camera = state.camera
        if (camera !is CameraState.Streaming) {
            ControlPlaceholder(stringResource(R.string.controls_placeholder))
            return@ControlPanel
        }
        val width = camera.info.width
        when (tab) {
            ControlTab.Roi -> RoiControls(
                roi = state.roi,
                imageWidth = width,
                imageHeight = camera.info.height,
                flipHorizontal = state.flipHorizontal,
                onRoiChange = actions.onRoiChange,
                onFlipChange = actions.onFlipChange,
                onLocateBand = actions.onLocateBand,
                onReset = actions.onResetRoi,
            )
            ControlTab.Camera -> CameraControls(
                stream = camera.info,
                settings = state.cameraSettings,
                peakLevel = state.peakLevel,
                onSettingsChange = actions.onCameraSettingsChange,
            )
            ControlTab.Processing -> ProcessingControls(
                settings = state.processing,
                onSettingsChange = actions.onProcessingChange,
                onResetHistory = actions.onResetHistory,
            )
            ControlTab.Reference -> ReferenceControls(
                dark = state.dark,
                reference = state.reference,
                roiPixels = state.roi.toPixels(width, camera.info.height),
                flip = state.flipHorizontal,
                currentExposure = state.cameraSettings.takeUnless { it.autoExposure }?.exposure,
                displayMode = state.displayMode,
                showReferenceCurve = state.showReferenceCurve,
                onCaptureDark = actions.onCaptureDark,
                onClearDark = actions.onClearDark,
                onCaptureReference = actions.onCaptureReference,
                onClearReference = actions.onClearReference,
                onModeChange = actions.onDisplayModeChange,
                onShowReferenceCurveChange = actions.onShowReferenceCurveChange,
            )
            ControlTab.Calibration -> {
                val session = state.calibrationSession
                val fit = session?.let { fitLinear(it.points) }
                CalibrationTab(
                    session = session,
                    saved = state.calibration,
                    savedDispersion = state.calibration?.displayDispersion(state.flipHorizontal, width),
                    toDisplayPixel = { raw -> displayToRaw(raw, state.flipHorizontal, width) },
                    fit = fit,
                    // nm per displayed pixel: the sign tells whether wavelength grows to the right.
                    dispersion = fit?.let { (if (state.flipHorizontal) -it.slope else it.slope).toFloat() },
                    onStart = actions.onStartCalibration,
                    onAssign = actions.onAssignWavelength,
                    onRemove = actions.onRemoveCalibrationPoint,
                    onSave = actions.onSaveCalibration,
                    onCancel = actions.onCancelCalibration,
                    onClearSaved = actions.onClearCalibration,
                )
            }
        }
    }
}

@Composable
private fun SpectrumCard(
    spectrumFlow: StateFlow<SpectrumFrame?>,
    state: SpectrometerUiState,
    actions: ScreenActions,
    modifier: Modifier = Modifier,
) {
    // Collected here so that per-frame updates only recompose this card.
    val frame by spectrumFlow.collectAsStateWithLifecycle()
    val axis = chartAxis(state)
    // A new zoom when the axis changes meaning (pixels <-> nm).
    val zoom = rememberChartZoom(axis.calibrated)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Texts take what the buttons leave: the max label shrinks first, the buttons never.
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.spectrum_title), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    val current = frame
                    val top = current?.peaks?.firstOrNull()
                    if (top != null) {
                        val label = if (current.mode == DisplayMode.Transmission) R.string.spectrum_min else R.string.spectrum_max
                        Text(
                            stringResource(label, axis.label(top.exactPosition)),
                            style = NumericTextStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    StatusBadges(frame, state, axis.calibrated)
                }
                if (state.markers.isNotEmpty()) {
                    val clearDescription = stringResource(R.string.markers_clear, state.markers.size)
                    IconButton(onClick = actions.onClearMarkers, modifier = Modifier.size(40.dp)) {
                        Text(
                            "✕${state.markers.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MarkerColor,
                            maxLines = 1,
                            modifier = Modifier.semantics { contentDescription = clearDescription },
                        )
                    }
                }
                if (zoom.isZoomed) {
                    IconButton(onClick = zoom::reset, modifier = Modifier.size(40.dp)) {
                        Icon(painterResource(R.drawable.ic_zoom_reset), stringResource(R.string.chart_zoom_reset))
                    }
                }
                IconButton(
                    modifier = Modifier.size(40.dp),onClick = actions.onSave, enabled = state.isStreaming && !state.isExporting) {
                    if (state.isExporting) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(painterResource(R.drawable.ic_save), stringResource(R.string.action_save))
                    }
                }
            }

            val current = frame
            val session = state.calibrationSession
            val lineMarkers = buildList {
                if (session != null && state.imageWidth > 0) {
                    session.points.forEach { p ->
                        val x = displayToRaw(p.rawPixel, state.flipHorizontal, state.imageWidth)
                        add(LineMarker(x, "%.1f".format(p.nm), Cyan))
                    }
                    session.selectedRawPixel?.let { raw ->
                        add(LineMarker(displayToRaw(raw, state.flipHorizontal, state.imageWidth), null, Amber, dashed = true))
                    }
                }
            }
            val userMarkers = if (current != null && state.imageWidth > 0) {
                state.markers.mapIndexed { i, raw ->
                    val pixel = displayToRaw(raw, state.flipHorizontal, state.imageWidth)
                    val value = interpolate(current.values, pixel - current.firstPixel)
                    val active = i == state.draggedMarker
                    UserMarker(
                        x = axis.x(pixel),
                        value = value,
                        label = axis.preciseLabel(pixel) + " · " + formatValue(current.mode, value),
                        active = active,
                        removing = active && state.draggedMarkerRemoving,
                    )
                }
            } else {
                emptyList()
            }
            val haptics = LocalHapticFeedback.current
            SpectrumChart(
                values = current?.values,
                xStart = current?.let { axis.x(it.firstPixel.toFloat()) } ?: 0f,
                xEnd = current?.let { axis.x(it.lastPixel.toFloat()) } ?: 1920f,
                yScale = yScaleFor(current?.mode ?: DisplayMode.Intensity, current?.values, state.processing.autoScale),
                fillColorAt = if (axis.calibrated) ::wavelengthToColor else null,
                peaks = current?.peaks.orEmpty().map {
                    PeakMarker(axis.x(it.exactPosition), it.value, axis.shortLabel(it.exactPosition))
                },
                lineMarkers = lineMarkers,
                userMarkers = userMarkers,
                reference = current?.reference?.takeIf { current.mode == DisplayMode.Intensity && state.showReferenceCurve },
                clipped = current?.clipped,
                zoom = zoom,
                emptyHint = stringResource(R.string.spectrum_empty_hint),
                onTap = if (session != null) actions.onChartTap else null,
                markerDrag = MarkerDragCallbacks(
                    onStart = { x, tolerance ->
                        if (actions.onMarkerDragStart(axis.displayPixel(x), tolerance / axis.unitsPerPixel)) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onMove = { x, outside -> actions.onMarkerDragMove(axis.displayPixel(x), outside) },
                    onEnd = actions.onMarkerDragEnd,
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )
        }
    }
}

@Composable
private fun StatusBadges(frame: SpectrumFrame?, state: SpectrometerUiState, calibrated: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (frame?.saturated == true) {
            Badge(stringResource(R.string.camera_saturated), ErrorRed)
        }
        when (frame?.mode) {
            DisplayMode.Transmission -> Badge(stringResource(R.string.mode_transmission_short), Cyan)
            DisplayMode.Absorbance -> Badge(stringResource(R.string.mode_absorbance_short), Cyan)
            else -> Unit
        }
        if (frame?.darkApplied == true) Badge(stringResource(R.string.badge_dark), MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            state.calibrationSession != null -> Badge(stringResource(R.string.spectrum_calibrating), Cyan)
            calibrated -> Badge(stringResource(R.string.spectrum_calibrated), SuccessGreen)
            else -> Badge(stringResource(R.string.spectrum_uncalibrated), Amber)
        }
    }
}

@Composable
private fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Clip,
    )
}

/**
 * Maps displayed pixel columns to chart x values: nm when calibrated, pixels otherwise.
 * The mapping is linear, so it is inverted from two points.
 */
private class ChartAxis(val calibrated: Boolean, private val toX: (Float) -> Float) {
    private val origin = toX(0f)

    /** Axis units per display pixel (positive for a valid axis). */
    val unitsPerPixel: Float = (toX(1f) - origin).takeIf { it != 0f } ?: 1f

    fun x(displayPixel: Float): Float = toX(displayPixel)
    fun displayPixel(x: Float): Float = (x - origin) / unitsPerPixel
    fun shortLabel(displayPixel: Float): String = "%.0f".format(toX(displayPixel))
    fun label(displayPixel: Float): String = shortLabel(displayPixel) + unit
    fun preciseLabel(displayPixel: Float): String = (if (calibrated) "%.1f" else "%.0f").format(toX(displayPixel)) + unit
    private val unit get() = if (calibrated) " nm" else " px"
}

private fun chartAxis(state: SpectrometerUiState): ChartAxis {
    val calibration = state.calibration
    val width = state.imageWidth
    // While calibrating, positions are picked on the pixel axis. A saved calibration whose
    // direction no longer matches the mirroring is not applied.
    if (state.calibrationSession == null && calibration != null && width > 0 &&
        calibration.displayDispersion(state.flipHorizontal, width) > 0f
    ) {
        return ChartAxis(calibrated = true) { calibration.nmAtDisplay(it, state.flipHorizontal, width) }
    }
    return ChartAxis(calibrated = false) { it }
}

private val previewStream = StreamInfo("USB-ZH", 1920, 1080, FrameFormat.MJPEG, ExposureRange(1, 5000, 157))

private fun previewFrame(): SpectrumFrame {
    val values = sampleSpectrum(350f, 800f, points = 960).map { it * 230f }.toFloatArray()
    return SpectrumFrame(values, 192, listOf(Peak(192 + 700, values[700])))
}

@Preview(widthDp = 891, heightDp = 411)
@Composable
private fun LandscapePreview() {
    SpectrometerTheme {
        SpectrometerScreenContent(
            state = SpectrometerUiState(
                camera = CameraState.Streaming(previewStream),
                cameraPermission = CameraPermission.Granted,
                peakLevel = 0.82f,
                frameRate = 20f,
            ),
            spectrum = MutableStateFlow(previewFrame()),
            actions = ScreenActions(),
        )
    }
}

@Preview(widthDp = 411, heightDp = 891)
@Composable
private fun PortraitPreview() {
    SpectrometerTheme {
        SpectrometerScreenContent(
            state = SpectrometerUiState(camera = CameraState.NoDevice),
            spectrum = MutableStateFlow(null),
            actions = ScreenActions(),
        )
    }
}
