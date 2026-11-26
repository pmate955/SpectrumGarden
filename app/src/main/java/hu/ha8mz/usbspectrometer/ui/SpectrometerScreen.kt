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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.spectrum.CalibrationPoint
import hu.ha8mz.usbspectrometer.spectrum.Peak
import hu.ha8mz.usbspectrometer.spectrum.ProcessingSettings
import hu.ha8mz.usbspectrometer.spectrum.Roi
import hu.ha8mz.usbspectrometer.spectrum.SpectrumFrame
import hu.ha8mz.usbspectrometer.spectrum.displayToRaw
import hu.ha8mz.usbspectrometer.spectrum.fitLinear
import hu.ha8mz.usbspectrometer.spectrum.wavelengthToColor
import hu.ha8mz.usbspectrometer.ui.components.CalibrationPanel
import hu.ha8mz.usbspectrometer.ui.components.LineMarker
import hu.ha8mz.usbspectrometer.ui.components.CameraControls
import hu.ha8mz.usbspectrometer.ui.components.CameraPreviewPane
import hu.ha8mz.usbspectrometer.ui.components.ControlPanel
import hu.ha8mz.usbspectrometer.ui.components.ControlPlaceholder
import hu.ha8mz.usbspectrometer.ui.components.PeakMarker
import hu.ha8mz.usbspectrometer.ui.components.ProcessingControls
import hu.ha8mz.usbspectrometer.ui.components.RoiControls
import hu.ha8mz.usbspectrometer.ui.components.SpectrumChart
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
    val onCalibrate: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPreviewTexture: (SurfaceTexture?) -> Unit = {},
    val onCameraSettingsChange: ((CameraSettings) -> CameraSettings) -> Unit = {},
    val onRequestCameraPermission: () -> Unit = {},
    val onRoiChange: (Roi) -> Unit = {},
    val onFlipChange: (Boolean) -> Unit = {},
    val onLocateBand: () -> Unit = {},
    val onResetRoi: () -> Unit = {},
    val onProcessingChange: ((ProcessingSettings) -> ProcessingSettings) -> Unit = {},
    val onResetHistory: () -> Unit = {},
    val onChartTap: (Float, Float) -> Unit = { _, _ -> },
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
            onSave = viewModel::export,
            onTabSelected = viewModel::selectTab,
            onRetry = viewModel::retryConnection,
            onPreviewTexture = viewModel::setPreviewTexture,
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
            onCalibrate = {
                if (state.calibrationSession == null) viewModel.startCalibration() else viewModel.cancelCalibration()
            },
            onChartTap = viewModel::selectCalibrationPosition,
            onAssignWavelength = viewModel::assignCalibrationWavelength,
            onRemoveCalibrationPoint = viewModel::removeCalibrationPoint,
            onSaveCalibration = viewModel::saveCalibration,
            onCancelCalibration = viewModel::cancelCalibration,
            onClearCalibration = viewModel::clearCalibration,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpectrometerScreenContent(
    state: SpectrometerUiState,
    spectrum: StateFlow<SpectrumFrame?>,
    actions: ScreenActions,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                        DeviceStatus(state.camera, state.cameraPermission)
                    }
                },
                actions = {
                    IconButton(onClick = actions.onCalibrate, enabled = state.isStreaming) {
                        Icon(
                            painterResource(R.drawable.ic_calibrate),
                            stringResource(R.string.action_calibrate),
                            tint = if (state.calibrationSession != null) Cyan else LocalContentColor.current,
                        )
                    }
                    IconButton(onClick = actions.onSave, enabled = state.isStreaming && !state.isExporting) {
                        if (state.isExporting) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(painterResource(R.drawable.ic_save), stringResource(R.string.action_save))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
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
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SpectrumCard(
            spectrumFlow = spectrum,
            state = state,
            onChartTap = actions.onChartTap,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        Column(
            modifier = Modifier
                .width(340.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Preview(state, actions)
        SpectrumCard(
            spectrumFlow = spectrum,
            state = state,
            onChartTap = actions.onChartTap,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        Controls(
            state = state,
            actions = actions,
            modifier = Modifier
                .height(300.dp)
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
        onPreviewTexture = actions.onPreviewTexture,
        onRetry = actions.onRetry,
    )
}

@Composable
private fun Controls(state: SpectrometerUiState, actions: ScreenActions, modifier: Modifier) {
    val session = state.calibrationSession
    if (session != null) {
        val width = state.imageWidth
        val fit = fitLinear(session.points)
        // nm per displayed pixel: the sign tells whether wavelength grows to the right.
        val dispersion = fit?.let { (if (state.flipHorizontal) -it.slope else it.slope).toFloat() }
        CalibrationPanel(
            session = session,
            toDisplayPixel = { raw -> displayToRaw(raw, state.flipHorizontal, width) },
            fit = fit,
            dispersion = dispersion,
            hasSavedCalibration = state.calibration != null,
            onAssign = actions.onAssignWavelength,
            onRemove = actions.onRemoveCalibrationPoint,
            onSave = actions.onSaveCalibration,
            onCancel = actions.onCancelCalibration,
            onClearSaved = actions.onClearCalibration,
            modifier = modifier,
        )
        return
    }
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
        when (tab) {
            ControlTab.Roi -> RoiControls(
                roi = state.roi,
                imageWidth = camera.info.width,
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
        }
    }
}

@Composable
private fun SpectrumCard(
    spectrumFlow: StateFlow<SpectrumFrame?>,
    state: SpectrometerUiState,
    onChartTap: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Collected here so that per-frame updates only recompose this card.
    val frame by spectrumFlow.collectAsStateWithLifecycle()
    val axis = chartAxis(state)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.spectrum_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                frame?.peaks?.firstOrNull()?.let { top ->
                    Text(
                        stringResource(R.string.spectrum_max, axis.label(top.exactPosition)),
                        style = NumericTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (frame?.saturated == true) {
                    Text(
                        stringResource(R.string.camera_saturated),
                        style = MaterialTheme.typography.labelSmall,
                        color = ErrorRed,
                    )
                }
                val (badge, badgeColor) = when {
                    state.calibrationSession != null -> stringResource(R.string.spectrum_calibrating) to Cyan
                    axis.calibrated -> stringResource(R.string.spectrum_calibrated) to SuccessGreen
                    else -> stringResource(R.string.spectrum_uncalibrated) to Amber
                }
                Text(badge, style = MaterialTheme.typography.labelSmall, color = badgeColor)
            }
            Spacer(Modifier.height(6.dp))

            val current = frame
            val yMax = when {
                current == null -> 255f
                state.processing.autoScale -> (current.values.max() * 1.1f).coerceAtLeast(1f)
                else -> 255f
            }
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
            SpectrumChart(
                values = current?.values,
                xStart = current?.let { axis.x(it.firstPixel.toFloat()) } ?: 0f,
                xEnd = current?.let { axis.x(it.lastPixel.toFloat()) } ?: 1920f,
                yMax = yMax,
                fillColorAt = if (axis.calibrated) ::wavelengthToColor else null,
                peaks = current?.peaks.orEmpty().map {
                    PeakMarker(axis.x(it.exactPosition), it.value, axis.shortLabel(it.exactPosition))
                },
                lineMarkers = lineMarkers,
                clipped = current?.clipped,
                emptyHint = stringResource(R.string.spectrum_empty_hint),
                onTap = if (session != null) onChartTap else null,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Maps displayed pixel columns to chart x values: nm when calibrated, pixels otherwise. */
private class ChartAxis(val calibrated: Boolean, private val toX: (Float) -> Float) {
    fun x(displayPixel: Float): Float = toX(displayPixel)
    fun shortLabel(displayPixel: Float): String = "%.0f".format(toX(displayPixel))
    fun label(displayPixel: Float): String = shortLabel(displayPixel) + if (calibrated) " nm" else " px"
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

@Composable
private fun DeviceStatus(camera: CameraState, permission: CameraPermission) {
    val permissionMissing = permission == CameraPermission.Denied || permission == CameraPermission.PermanentlyDenied
    val (color, text) = if (permissionMissing) {
        MaterialTheme.colorScheme.error to stringResource(R.string.status_camera_permission)
    } else when (camera) {
        CameraState.Idle, CameraState.NoDevice ->
            MaterialTheme.colorScheme.onSurfaceVariant to stringResource(R.string.status_disconnected)
        is CameraState.WaitingForPermission -> Amber to stringResource(R.string.status_waiting_permission)
        is CameraState.PermissionDenied ->
            MaterialTheme.colorScheme.error to stringResource(R.string.status_permission_denied)
        is CameraState.Opening -> Amber to stringResource(R.string.status_connecting)
        is CameraState.Streaming -> SuccessGreen to stringResource(
            R.string.status_connected, camera.info.deviceName, camera.info.width, camera.info.height,
        )
        is CameraState.Error -> MaterialTheme.colorScheme.error to stringResource(R.string.status_error)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color)
        Spacer(Modifier.width(6.dp))
        Text(text, style = NumericTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusDot(color: Color) {
    Spacer(
        Modifier
            .size(8.dp)
            .background(color, CircleShape),
    )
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
