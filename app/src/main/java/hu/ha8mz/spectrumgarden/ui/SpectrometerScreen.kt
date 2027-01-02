package hu.ha8mz.spectrumgarden.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.export.interpolate
import hu.ha8mz.spectrumgarden.spectrum.CalibrationPoint
import hu.ha8mz.spectrumgarden.spectrum.DisplayMode
import hu.ha8mz.spectrumgarden.spectrum.LINE_MATCH_TOLERANCE_NM
import hu.ha8mz.spectrumgarden.spectrum.LineMatch
import hu.ha8mz.spectrumgarden.spectrum.LineSet
import hu.ha8mz.spectrumgarden.spectrum.identifyLines
import hu.ha8mz.spectrumgarden.spectrum.linesOf
import hu.ha8mz.spectrumgarden.spectrum.Peak
import hu.ha8mz.spectrumgarden.spectrum.ProcessingSettings
import hu.ha8mz.spectrumgarden.spectrum.Roi
import hu.ha8mz.spectrumgarden.spectrum.SpectrumFrame
import hu.ha8mz.spectrumgarden.spectrum.displayToRaw
import hu.ha8mz.spectrumgarden.spectrum.fitLinear
import hu.ha8mz.spectrumgarden.spectrum.formatValue
import hu.ha8mz.spectrumgarden.spectrum.wavelengthToColor
import hu.ha8mz.spectrumgarden.spectrum.yScaleFor
import hu.ha8mz.spectrumgarden.ui.components.CalibrationPanel
import hu.ha8mz.spectrumgarden.ui.components.CameraControls
import hu.ha8mz.spectrumgarden.ui.components.CameraPreviewPane
import hu.ha8mz.spectrumgarden.ui.components.ColorBandStrip
import hu.ha8mz.spectrumgarden.ui.components.ChartZoom
import hu.ha8mz.spectrumgarden.ui.components.ControlPlaceholder
import hu.ha8mz.spectrumgarden.ui.components.LineMarker
import hu.ha8mz.spectrumgarden.ui.components.MarkerDragCallbacks
import hu.ha8mz.spectrumgarden.ui.components.PeakMarker
import hu.ha8mz.spectrumgarden.ui.components.ProcessingControls
import hu.ha8mz.spectrumgarden.ui.components.ReferenceLineMarker
import hu.ha8mz.spectrumgarden.ui.components.ReferenceControls
import hu.ha8mz.spectrumgarden.ui.components.RoiControls
import hu.ha8mz.spectrumgarden.ui.components.SettingsSheet
import hu.ha8mz.spectrumgarden.ui.components.SpectrumChart
import hu.ha8mz.spectrumgarden.ui.components.Tool
import hu.ha8mz.spectrumgarden.ui.components.ToolBar
import hu.ha8mz.spectrumgarden.ui.components.ToolRail
import hu.ha8mz.spectrumgarden.ui.components.UserMarker
import hu.ha8mz.spectrumgarden.ui.components.rememberChartZoom
import hu.ha8mz.spectrumgarden.ui.components.sampleSpectrum
import hu.ha8mz.spectrumgarden.ui.theme.Accent
import hu.ha8mz.spectrumgarden.ui.theme.OnAccent
import hu.ha8mz.spectrumgarden.ui.theme.ChartLine
import hu.ha8mz.spectrumgarden.ui.theme.ErrorRed
import hu.ha8mz.spectrumgarden.ui.theme.NumericTextStyle
import hu.ha8mz.spectrumgarden.ui.theme.SpectrometerTheme
import hu.ha8mz.spectrumgarden.usb.CameraSettings
import hu.ha8mz.spectrumgarden.usb.CameraState
import hu.ha8mz.spectrumgarden.usb.ExposureRange
import hu.ha8mz.spectrumgarden.usb.FrameFormat
import hu.ha8mz.spectrumgarden.usb.StreamInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** Callbacks from the screen to the view model. */
private class ScreenActions(
    val onOpenSheet: (ControlTab?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onPeakHoldChange: (Boolean) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPreviewTexture: (SurfaceTexture) -> Unit = {},
    val onPreviewTextureDestroyed: (SurfaceTexture) -> Unit = {},
    val onPreviewVisibleChange: (Boolean) -> Unit = {},
    val onSheetHeightChange: (Float) -> Unit = {},
    val onPreviewExpandedChange: (Boolean) -> Unit = {},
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
    val onToggleLineSet: (LineSet) -> Unit = {},
    val onClearLineSets: () -> Unit = {},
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

    // Back steps out of the current mode before leaving the app.
    BackHandler(enabled = state.calibrationSession != null) { viewModel.cancelCalibration() }
    BackHandler(enabled = state.calibrationSession == null && state.openSheet != null) { viewModel.openSheet(null) }
    BackHandler(enabled = state.calibrationSession == null && state.openSheet == null && state.previewExpanded) {
        viewModel.setPreviewExpanded(false)
    }

    SpectrometerScreenContent(
        state = state,
        spectrum = viewModel.spectrum,
        colorBand = viewModel.colorBand,
        snackbarHostState = snackbarHostState,
        actions = ScreenActions(
            onOpenSheet = viewModel::openSheet,
            onSave = viewModel::export,
            onPeakHoldChange = viewModel::setPeakHold,
            onRetry = viewModel::retryConnection,
            onPreviewTexture = viewModel::setPreviewTexture,
            onPreviewTextureDestroyed = viewModel::releasePreviewTexture,
            onPreviewVisibleChange = viewModel::setPreviewVisible,
            onSheetHeightChange = viewModel::setSheetHeight,
            onPreviewExpandedChange = viewModel::setPreviewExpanded,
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
            onToggleLineSet = viewModel::toggleLineSet,
            onClearLineSets = viewModel::clearLineSets,
            onStartCalibration = viewModel::startCalibration,
            onAssignWavelength = viewModel::assignCalibrationWavelength,
            onRemoveCalibrationPoint = viewModel::removeCalibrationPoint,
            onSaveCalibration = viewModel::saveCalibration,
            onCancelCalibration = viewModel::cancelCalibration,
            onClearCalibration = viewModel::clearCalibration,
        ),
    )

    state.saveDialogLabel?.let { initial ->
        SaveDialog(initial, onSave = viewModel::confirmExport, onDismiss = viewModel::cancelExport)
    }
}

/** Asks what the spectrum shows; the text goes into the file names and onto the chart. */
@Composable
private fun SaveDialog(initialLabel: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    // Selected, so typing replaces the previous label and Save keeps it.
    var label by remember { mutableStateOf(TextFieldValue(initialLabel, TextRange(0, initialLabel.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_dialog_title)) },
        text = {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.save_dialog_label)) },
                placeholder = { Text(stringResource(R.string.save_dialog_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(label.text) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(label.text) }) { Text(stringResource(R.string.save_dialog_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.save_dialog_cancel)) } },
    )
}

@Composable
private fun SpectrometerScreenContent(
    state: SpectrometerUiState,
    spectrum: StateFlow<SpectrumFrame?>,
    actions: ScreenActions,
    colorBand: StateFlow<ColorBand?> = MutableStateFlow(null),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val axis = chartAxis(state)
    // A new zoom when the axis changes meaning (pixels <-> nm).
    val zoom = rememberChartZoom(axis.calibrated)
    // Auto scale fits the y axis to the data; a manual stretch would only linger unseen.
    LaunchedEffect(state.processing.autoScale) {
        if (state.processing.autoScale) zoom.resetY()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (maxWidth > maxHeight) {
                LandscapeLayout(state, spectrum, colorBand, axis, zoom, actions)
            } else {
                PortraitLayout(state, spectrum, colorBand, axis, zoom, actions, availableHeight = maxHeight)
            }
        }
    }
}

@Composable
private fun PortraitLayout(
    state: SpectrometerUiState,
    spectrum: StateFlow<SpectrumFrame?>,
    colorBand: StateFlow<ColorBand?>,
    axis: ChartAxis,
    zoom: ChartZoom,
    actions: ScreenActions,
    availableHeight: Dp,
) {
    // Sheet height in dp, set by dragging its handle (saved); while dragging, the unclamped value.
    val sheetHeight = state.sheetHeight ?: SHEET_DEFAULT_HEIGHT
    var dragHeight by remember { mutableStateOf<Float?>(null) }
    val maxSheetHeight = (availableHeight.value - SHEET_KEEP_FREE).coerceAtLeast(SHEET_MIN_HEIGHT)
    val shownSheetHeight = (dragHeight ?: sheetHeight).coerceIn(SHEET_MIN_HEIGHT, maxSheetHeight)

    Column(Modifier.fillMaxSize()) {
        TopBar(state, zoom, actions)
        CameraPane(state, actions, Modifier.padding(horizontal = 16.dp))
        SpectrumArea(
            spectrumFlow = spectrum,
            colorBandFlow = colorBand,
            state = state,
            axis = axis,
            zoom = zoom,
            actions = actions,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        val session = state.calibrationSession
        val sheet = state.openSheet
        when {
            session != null -> {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Calibration(state, session, actions, Modifier.heightIn(max = 360.dp))
            }
            sheet != null -> SettingsSheet(
                selectedTab = sheet,
                onTool = { tool -> onTool(tool, state, actions) },
                onClose = { actions.onOpenSheet(null) },
                side = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(shownSheetHeight.dp),
                onResize = { delta -> dragHeight = (dragHeight ?: shownSheetHeight) + delta },
                onResizeEnd = {
                    val h = dragHeight
                    dragHeight = null
                    if (h != null) {
                        // Pulled well below the minimum: close, keeping the previous height for next time.
                        if (h < SHEET_MIN_HEIGHT - SHEET_CLOSE_DISTANCE) {
                            actions.onOpenSheet(null)
                        } else {
                            actions.onSheetHeightChange(h.coerceIn(SHEET_MIN_HEIGHT, maxSheetHeight))
                        }
                    }
                },
            ) { tab -> Controls(tab, state, actions) }
            else -> ToolBar(onTool = { tool -> onTool(tool, state, actions) })
        }
    }
}

/** Bottom sheet heights (dp): default, minimum, room kept for the top bar, camera and chart, and how far below the minimum a drag closes it. */
private const val SHEET_DEFAULT_HEIGHT = 340f
private const val SHEET_MIN_HEIGHT = 160f
private const val SHEET_KEEP_FREE = 260f
private const val SHEET_CLOSE_DISTANCE = 64f

@Composable
private fun LandscapeLayout(
    state: SpectrometerUiState,
    spectrum: StateFlow<SpectrumFrame?>,
    colorBand: StateFlow<ColorBand?>,
    axis: ChartAxis,
    zoom: ChartZoom,
    actions: ScreenActions,
) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            TopBar(state, zoom, actions)
            // The full image would take the whole height; keep it small enough to leave room for the chart.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                CameraPane(state, actions, Modifier.heightIn(max = 200.dp))
            }
            SpectrumArea(
                spectrumFlow = spectrum,
                colorBandFlow = colorBand,
                state = state,
                axis = axis,
                zoom = zoom,
                actions = actions,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
        val session = state.calibrationSession
        val sheet = state.openSheet
        when {
            session != null -> Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .width(360.dp)
                    .fillMaxHeight(),
            ) { Calibration(state, session, actions) }
            sheet != null -> SettingsSheet(
                selectedTab = sheet,
                onTool = { tool -> onTool(tool, state, actions) },
                onClose = { actions.onOpenSheet(null) },
                side = true,
                modifier = Modifier
                    .width(360.dp)
                    .fillMaxHeight(),
            ) { tab -> Controls(tab, state, actions) }
        }
        if (session == null) {
            ToolRail(selectedTab = sheet, onTool = { tool -> onTool(tool, state, actions) })
        }
    }
}

/** A tool button opens its section; the section that is already open closes instead. */
private fun onTool(tool: Tool, state: SpectrometerUiState, actions: ScreenActions) = when (tool) {
    is Tool.Section -> actions.onOpenSheet(tool.tab.takeUnless { it == state.openSheet })
    Tool.Calibrate -> actions.onStartCalibration()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(state: SpectrometerUiState, zoom: ChartZoom, actions: ScreenActions) {
    val colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    val session = state.calibrationSession
    if (session != null) {
        val fit = fitLinear(session.points)
        val width = state.imageWidth
        val directionOk = fit != null && width > 0 &&
            (if (state.flipHorizontal) -fit.slope else fit.slope) > 0
        TopAppBar(
            title = { Text(stringResource(R.string.calibration_title)) },
            navigationIcon = {
                IconButton(onClick = actions.onCancelCalibration) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.calibration_cancel_action))
                }
            },
            actions = {
                ZoomResetButton(zoom)
                TextButton(onClick = actions.onSaveCalibration, enabled = directionOk) {
                    Text(stringResource(R.string.calibration_save))
                }
            },
            colors = colors,
            // The Scaffold already pads for the status bar.
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        return
    }

    var menuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = {
            ZoomResetButton(zoom)
            LineSetsButton(
                sets = state.lineSets,
                calibrated = chartAxis(state).calibrated,
                onToggle = actions.onToggleLineSet,
                onClear = actions.onClearLineSets,
            )
            IconToggleButton(
                checked = state.peakHold,
                onCheckedChange = actions.onPeakHoldChange,
                enabled = state.isStreaming,
                colors = IconButtonDefaults.iconToggleButtonColors(
                    checkedContainerColor = Accent,
                    checkedContentColor = OnAccent,
                ),
            ) {
                Icon(painterResource(R.drawable.ic_peak_hold), stringResource(R.string.action_peak_hold))
            }
            IconButton(onClick = actions.onSave, enabled = state.isStreaming && !state.isExporting) {
                if (state.isExporting) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(R.drawable.ic_download), stringResource(R.string.action_save))
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more), stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_remove_markers, state.markers.size)) },
                        enabled = state.markers.isNotEmpty(),
                        onClick = {
                            menuOpen = false
                            actions.onClearMarkers()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_delete_calibration)) },
                        enabled = state.calibration != null,
                        onClick = {
                            menuOpen = false
                            actions.onClearCalibration()
                        },
                    )
                }
            }
        },
        colors = colors,
        // The Scaffold already pads for the status bar.
        windowInsets = WindowInsets(0, 0, 0, 0),
    )
}

/**
 * Opens the list of known line sets; the chosen ones are drawn on the chart and name the peaks
 * and markers near them. Highlighted while any set is shown.
 */
@Composable
private fun LineSetsButton(
    sets: Set<LineSet>,
    calibrated: Boolean,
    onToggle: (LineSet) -> Unit,
    onClear: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconToggleButton(
            checked = calibrated && sets.isNotEmpty(),
            onCheckedChange = { open = true },
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = Accent,
                checkedContentColor = OnAccent,
            ),
        ) {
            Icon(painterResource(R.drawable.ic_lines), stringResource(R.string.action_reference_lines))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (calibrated) {
                            stringResource(R.string.lines_hint, "%.0f".format(LINE_MATCH_TOLERANCE_NM))
                        } else {
                            stringResource(R.string.lines_need_calibration)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                enabled = false,
                onClick = {},
            )
            LineSet.entries.forEach { set ->
                DropdownMenuItem(
                    text = { Text(stringResource(set.titleRes)) },
                    leadingIcon = { Checkbox(checked = set in sets, onCheckedChange = null, enabled = calibrated) },
                    enabled = calibrated,
                    // The menu stays open, so that several sets can be chosen.
                    onClick = { onToggle(set) },
                )
            }
            if (calibrated && sets.isNotEmpty()) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lines_hide_all)) },
                    onClick = {
                        open = false
                        onClear()
                    },
                )
            }
        }
    }
}

private val LineSet.titleRes: Int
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

/** Known lines near a marker: the nearest with its offset, or up to three names when several fit. */
private fun candidatesText(matches: List<LineMatch>): String? = when {
    matches.isEmpty() -> null
    matches.size == 1 -> matches[0].let { "%s %.1f (Δ%+.1f)".format(it.line.label, it.line.nm, it.delta) }
    else -> matches.take(3).joinToString(" · ") { "%s %.1f".format(it.line.label, it.line.nm) }
}

@Composable
private fun ZoomResetButton(zoom: ChartZoom) {
    if (zoom.isZoomed) {
        IconButton(onClick = zoom::reset) {
            Icon(painterResource(R.drawable.ic_zoom_reset), stringResource(R.string.chart_zoom_reset))
        }
    }
}

@Composable
private fun CameraPane(state: SpectrometerUiState, actions: ScreenActions, modifier: Modifier = Modifier) {
    CameraPreviewPane(
        camera = state.camera,
        cameraPermission = state.cameraPermission,
        onRequestCameraPermission = actions.onRequestCameraPermission,
        flipHorizontal = state.flipHorizontal,
        roi = state.roi,
        onRoiChange = actions.onRoiChange,
        visible = state.previewVisible,
        onVisibleChange = actions.onPreviewVisibleChange,
        expanded = state.previewExpanded,
        onExpandedChange = actions.onPreviewExpandedChange,
        onPreviewTexture = actions.onPreviewTexture,
        onPreviewTextureDestroyed = actions.onPreviewTextureDestroyed,
        onRetry = actions.onRetry,
        modifier = modifier,
    )
}

@Composable
private fun Calibration(
    state: SpectrometerUiState,
    session: CalibrationSession,
    actions: ScreenActions,
    modifier: Modifier = Modifier,
) {
    val fit = fitLinear(session.points)
    val width = state.imageWidth
    CalibrationPanel(
        session = session,
        toDisplayPixel = { raw -> displayToRaw(raw, state.flipHorizontal, width) },
        fit = fit,
        // nm per displayed pixel: the sign tells whether wavelength grows to the right.
        dispersion = fit?.let { (if (state.flipHorizontal) -it.slope else it.slope).toFloat() },
        onAssign = actions.onAssignWavelength,
        onRemove = actions.onRemoveCalibrationPoint,
        modifier = modifier,
    )
}

@Composable
private fun Controls(tab: ControlTab, state: SpectrometerUiState, actions: ScreenActions) {
    val camera = state.camera
    if (camera !is CameraState.Streaming) {
        ControlPlaceholder(stringResource(R.string.controls_placeholder))
        return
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
            currentExposure = state.effectiveExposure,
            displayMode = state.displayMode,
            showReferenceCurve = state.showReferenceCurve,
            onCaptureDark = actions.onCaptureDark,
            onClearDark = actions.onClearDark,
            onCaptureReference = actions.onCaptureReference,
            onClearReference = actions.onClearReference,
            onModeChange = actions.onDisplayModeChange,
            onShowReferenceCurveChange = actions.onShowReferenceCurveChange,
        )
    }
}

/** The chart (no card around it) and the status line below it. */
@Composable
private fun SpectrumArea(
    spectrumFlow: StateFlow<SpectrumFrame?>,
    colorBandFlow: StateFlow<ColorBand?>,
    state: SpectrometerUiState,
    axis: ChartAxis,
    zoom: ChartZoom,
    actions: ScreenActions,
    modifier: Modifier = Modifier,
) {
    // Collected here so that per-frame updates only recompose this part.
    val frame by spectrumFlow.collectAsStateWithLifecycle()
    val current = frame
    val session = state.calibrationSession

    Column(modifier) {
        val lineMarkers = buildList {
            if (session != null && state.imageWidth > 0) {
                session.points.forEach { p ->
                    val x = displayToRaw(p.rawPixel, state.flipHorizontal, state.imageWidth)
                    add(LineMarker(x, "%.1f".format(p.nm), Accent))
                }
                session.selectedRawPixel?.let { raw ->
                    add(LineMarker(displayToRaw(raw, state.flipHorizontal, state.imageWidth), null, ChartLine, dashed = true))
                }
            }
        }
        // Known lines only make sense on a wavelength axis.
        val knownLines = if (axis.calibrated) linesOf(state.lineSets) else emptyList()
        val userMarkers = if (current != null && state.imageWidth > 0) {
            state.markers.mapIndexed { i, raw ->
                val pixel = displayToRaw(raw, state.flipHorizontal, state.imageWidth)
                val value = interpolate(current.values, pixel - current.firstPixel)
                val active = i == state.draggedMarker
                UserMarker(
                    x = axis.x(pixel),
                    value = value,
                    label = axis.preciseLabel(pixel) + " · " + formatValue(current.mode, value) +
                        (candidatesText(identifyLines(axis.x(pixel), knownLines))?.let { "\n" + it } ?: ""),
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
            yScale = yScaleFor(current?.mode ?: DisplayMode.Intensity, current?.values, state.processing.autoScale, zoom.yZoom),
            fillColorAt = if (axis.calibrated) ::wavelengthToColor else null,
            peaks = current?.peaks.orEmpty().map {
                val nm = axis.x(it.exactPosition)
                // The species of the known lines near the peak, e.g. "589 Na".
                val species = identifyLines(nm, knownLines).map { m -> m.line.species }.distinct().take(2)
                val label = axis.shortLabel(it.exactPosition) + if (species.isEmpty()) "" else " " + species.joinToString("/")
                PeakMarker(nm, it.value, label)
            },
            lineMarkers = lineMarkers,
            userMarkers = userMarkers,
            referenceLines = knownLines.map { ReferenceLineMarker(it.nm, it.label + " " + "%.1f".format(it.nm), it.label) },
            reference = current?.reference?.takeIf { current.mode == DisplayMode.Intensity && state.showReferenceCurve },
            clipped = current?.clipped,
            zoom = zoom,
            // With auto scale the y axis follows the data; otherwise it can be stretched by hand.
            verticalZoom = !state.processing.autoScale,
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
                .padding(start = 12.dp, end = 12.dp, top = 8.dp),
        )
        // The camera band in wavelength colors, column by column under the chart.
        val band by colorBandFlow.collectAsStateWithLifecycle()
        val currentBand = band
        if (current != null && currentBand != null && axis.calibrated) {
            ColorBandStrip(
                band = currentBand,
                firstPixel = current.firstPixel,
                lastPixel = current.lastPixel,
                zoom = zoom,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 4.dp)
                    .height(COLOR_BAND_HEIGHT),
            )
        }
        StatusLine(current, state, axis.calibrated)
    }
}

private val COLOR_BAND_HEIGHT = 40.dp

/** One quiet line: calibration and processing state on the left, exposure and frame rate on the right. */
@Composable
private fun StatusLine(frame: SpectrumFrame?, state: SpectrometerUiState, calibrated: Boolean) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val left = buildAnnotatedString {
        when {
            state.calibrationSession != null -> append(stringResource(R.string.status_calibrating))
            calibrated -> append(stringResource(R.string.status_calibrated))
            else -> withStyle(SpanStyle(color = Accent)) {
                append(stringResource(R.string.status_uncalibrated))
            }
        }
        val extras = listOfNotNull(
            stringResource(R.string.status_peak_hold).takeIf { frame?.peakHold == true },
            stringResource(R.string.status_dark).takeIf { frame?.darkApplied == true },
            when (frame?.mode) {
                DisplayMode.Transmission -> stringResource(R.string.mode_transmission)
                DisplayMode.Absorbance -> stringResource(R.string.mode_absorbance)
                else -> null
            },
        )
        extras.forEach { append(" · "); append(it) }
        if (frame?.saturated == true) {
            append(" · ")
            withStyle(SpanStyle(color = ErrorRed)) { append(stringResource(R.string.camera_saturated)) }
        }
    }
    val right = if (state.isStreaming) {
        val known = state.effectiveExposure
        val exposure = when {
            known == null -> stringResource(R.string.status_auto_exposure)
            state.cameraSettings.autoExposure -> stringResource(R.string.status_auto_exposure_value, formatExposureMs(known))
            else -> formatExposureMs(known)
        }
        exposure + " · " + String.format(Locale.ROOT, "%.0f fps", state.frameRate)
    } else {
        ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            left,
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(right, style = MaterialTheme.typography.bodySmall.merge(NumericTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize)), color = muted, maxLines = 1)
    }
}

/** UVC exposure units are 100 µs. */
private fun formatExposureMs(units: Int): String {
    val ms = units / 10f
    return if (ms < 10f) String.format(Locale.ROOT, "%.1f ms", ms) else String.format(Locale.ROOT, "%.0f ms", ms)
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
