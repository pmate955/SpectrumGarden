package hu.ha8mz.spectrumgarden.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.spectrum.ProcessingSettings
import kotlin.math.roundToInt

/** Processing tab: Theremino-style rising / falling speed, spatial filter and display options. */
@Composable
fun ProcessingControls(
    settings: ProcessingSettings,
    onSettingsChange: ((ProcessingSettings) -> ProcessingSettings) -> Unit,
    onResetHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LabeledSlider(
            label = stringResource(R.string.processing_rising_speed),
            valueText = "${settings.risingSpeed}",
            value = settings.risingSpeed.toFloat(),
            valueRange = 1f..100f,
            onValueChange = { v -> onSettingsChange { it.copy(risingSpeed = v.roundToInt()) } },
        )
        LabeledSlider(
            label = stringResource(R.string.processing_falling_speed),
            valueText = "${settings.fallingSpeed}",
            value = settings.fallingSpeed.toFloat(),
            valueRange = 1f..100f,
            onValueChange = { v -> onSettingsChange { it.copy(fallingSpeed = v.roundToInt()) } },
        )
        LabeledSlider(
            label = stringResource(R.string.processing_filter),
            valueText = "${settings.filter}",
            value = settings.filter.toFloat(),
            valueRange = 0f..100f,
            onValueChange = { v -> onSettingsChange { it.copy(filter = v.roundToInt()) } },
        )
        SwitchRow(stringResource(R.string.processing_auto_scale), settings.autoScale) { checked ->
            onSettingsChange { it.copy(autoScale = checked) }
        }
        SwitchRow(stringResource(R.string.processing_show_peaks), settings.showPeaks) { checked ->
            onSettingsChange { it.copy(showPeaks = checked) }
        }
        SwitchRow(stringResource(R.string.processing_normalize_band), settings.normalizeBand) { checked ->
            onSettingsChange { it.copy(normalizeBand = checked) }
        }
        OutlinedButton(onClick = onResetHistory) { Text(stringResource(R.string.processing_reset)) }
    }
}
