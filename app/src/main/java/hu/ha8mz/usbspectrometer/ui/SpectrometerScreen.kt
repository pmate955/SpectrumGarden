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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import hu.ha8mz.usbspectrometer.ui.components.CameraControls
import hu.ha8mz.usbspectrometer.ui.components.CameraPreviewPane
import hu.ha8mz.usbspectrometer.ui.components.ControlPanel
import hu.ha8mz.usbspectrometer.ui.components.ControlPlaceholder
import hu.ha8mz.usbspectrometer.ui.components.SpectrumChart
import hu.ha8mz.usbspectrometer.ui.components.sampleSpectrum
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen
import hu.ha8mz.usbspectrometer.usb.CameraSettings
import hu.ha8mz.usbspectrometer.usb.CameraState
import hu.ha8mz.usbspectrometer.usb.ExposureRange
import hu.ha8mz.usbspectrometer.usb.FrameFormat
import hu.ha8mz.usbspectrometer.usb.StreamInfo

/** Callbacks from the screen to the view model. */
private class ScreenActions(
    val onTabSelected: (ControlTab) -> Unit = {},
    val onCalibrate: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPreviewTexture: (SurfaceTexture?) -> Unit = {},
    val onCameraSettingsChange: ((CameraSettings) -> CameraSettings) -> Unit = {},
    val onRequestCameraPermission: () -> Unit = {},
)

@Composable
fun SpectrometerScreen(viewModel: SpectrometerViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current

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
        actions = ScreenActions(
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
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpectrometerScreenContent(state: SpectrometerUiState, actions: ScreenActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                        Icon(painterResource(R.drawable.ic_calibrate), stringResource(R.string.action_calibrate))
                    }
                    IconButton(onClick = actions.onSave, enabled = state.spectrum != null) {
                        Icon(painterResource(R.drawable.ic_save), stringResource(R.string.action_save))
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
                LandscapeLayout(state, actions)
            } else {
                PortraitLayout(state, actions)
            }
        }
    }
}

@Composable
private fun LandscapeLayout(state: SpectrometerUiState, actions: ScreenActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SpectrumCard(
            state = state,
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
private fun PortraitLayout(state: SpectrometerUiState, actions: ScreenActions) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Preview(state, actions)
        SpectrumCard(
            state = state,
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
        onPreviewTexture = actions.onPreviewTexture,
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
        when {
            camera !is CameraState.Streaming ->
                ControlPlaceholder(stringResource(R.string.controls_placeholder))
            tab == ControlTab.Camera -> CameraControls(
                stream = camera.info,
                settings = state.cameraSettings,
                peakLevel = state.peakLevel,
                onSettingsChange = actions.onCameraSettingsChange,
            )
            else -> ControlPlaceholder(stringResource(R.string.controls_coming_soon))
        }
    }
}

@Composable
private fun SpectrumCard(state: SpectrometerUiState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.spectrum_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.spectrum_uncalibrated),
                    style = MaterialTheme.typography.labelSmall,
                    color = Amber,
                )
            }
            Spacer(Modifier.height(6.dp))
            SpectrumChart(
                spectrum = state.spectrum,
                minNm = state.displayMinNm,
                maxNm = state.displayMaxNm,
                emptyHint = stringResource(R.string.spectrum_empty_hint),
                modifier = Modifier.weight(1f),
            )
        }
    }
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

private val previewStream = StreamInfo("USB-ZH", 1920, 1080, FrameFormat.MJPEG, ExposureRange(1, 5000, 156))

@Preview(widthDp = 891, heightDp = 411)
@Composable
private fun LandscapePreview() {
    SpectrometerTheme {
        SpectrometerScreenContent(
            state = SpectrometerUiState(
                camera = CameraState.Streaming(previewStream),
                cameraPermission = CameraPermission.Granted,
                spectrum = sampleSpectrum(350f, 800f),
                peakLevel = 0.82f,
                frameRate = 30f,
            ),
            actions = ScreenActions(),
        )
    }
}

@Preview(widthDp = 411, heightDp = 891)
@Composable
private fun PortraitPreview() {
    SpectrometerTheme {
        SpectrometerScreenContent(state = SpectrometerUiState(camera = CameraState.NoDevice), actions = ScreenActions())
    }
}
