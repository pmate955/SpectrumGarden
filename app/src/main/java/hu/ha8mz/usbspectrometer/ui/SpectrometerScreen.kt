package hu.ha8mz.usbspectrometer.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.ui.components.CameraPreviewPane
import hu.ha8mz.usbspectrometer.ui.components.ControlPanel
import hu.ha8mz.usbspectrometer.ui.components.SpectrumChart
import hu.ha8mz.usbspectrometer.ui.components.sampleSpectrum
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import hu.ha8mz.usbspectrometer.ui.theme.SpectrometerTheme
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen

@Composable
fun SpectrometerScreen(viewModel: SpectrometerViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SpectrometerScreenContent(
        state = state,
        onTabSelected = viewModel::selectTab,
        onCalibrate = {},
        onSave = {},
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpectrometerScreenContent(
    state: SpectrometerUiState,
    onTabSelected: (ControlTab) -> Unit,
    onCalibrate: () -> Unit,
    onSave: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                        DeviceStatus(state.device)
                    }
                },
                actions = {
                    IconButton(onClick = onCalibrate, enabled = state.isConnected) {
                        Icon(painterResource(R.drawable.ic_calibrate), stringResource(R.string.action_calibrate))
                    }
                    IconButton(onClick = onSave, enabled = state.spectrum != null) {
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
                LandscapeLayout(state, onTabSelected)
            } else {
                PortraitLayout(state, onTabSelected)
            }
        }
    }
}

@Composable
private fun LandscapeLayout(state: SpectrometerUiState, onTabSelected: (ControlTab) -> Unit) {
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
            CameraPreviewPane(state.device)
            ControlPanel(
                selectedTab = state.selectedTab,
                onTabSelected = onTabSelected,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PortraitLayout(state: SpectrometerUiState, onTabSelected: (ControlTab) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CameraPreviewPane(state.device)
        SpectrumCard(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        ControlPanel(
            selectedTab = state.selectedTab,
            onTabSelected = onTabSelected,
            modifier = Modifier
                .height(220.dp)
                .fillMaxWidth(),
        )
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
private fun DeviceStatus(device: DeviceState) {
    val (color, text) = when (device) {
        DeviceState.Disconnected ->
            MaterialTheme.colorScheme.onSurfaceVariant to stringResource(R.string.status_disconnected)
        DeviceState.Connecting -> Amber to stringResource(R.string.status_connecting)
        is DeviceState.Connected ->
            SuccessGreen to stringResource(R.string.status_connected, device.name, device.width, device.height)
        is DeviceState.Error -> MaterialTheme.colorScheme.error to stringResource(R.string.status_error)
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

@Preview(widthDp = 891, heightDp = 411)
@Composable
private fun LandscapePreview() {
    SpectrometerTheme {
        SpectrometerScreenContent(
            state = SpectrometerUiState(
                device = DeviceState.Connected("USB-ZH", 1920, 1080),
                spectrum = sampleSpectrum(350f, 800f),
            ),
            onTabSelected = {},
            onCalibrate = {},
            onSave = {},
        )
    }
}

@Preview(widthDp = 411, heightDp = 891)
@Composable
private fun PortraitPreview() {
    SpectrometerTheme {
        SpectrometerScreenContent(
            state = SpectrometerUiState(),
            onTabSelected = {},
            onCalibrate = {},
            onSave = {},
        )
    }
}
