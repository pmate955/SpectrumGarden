package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.ui.theme.ErrorRed
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen
import hu.ha8mz.usbspectrometer.usb.CameraSettings
import hu.ha8mz.usbspectrometer.usb.StreamInfo
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** Camera tab: stream info, signal level, exposure, gain and white balance. */
@Composable
fun CameraControls(
    stream: StreamInfo,
    settings: CameraSettings,
    peakLevel: Float,
    onSettingsChange: ((CameraSettings) -> CameraSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "${stream.format} ${stream.width}×${stream.height}",
            style = NumericTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SignalLevel(peakLevel)

        SwitchRow(
            label = stringResource(R.string.camera_auto_exposure),
            checked = settings.autoExposure,
            onCheckedChange = { checked -> onSettingsChange { it.copy(autoExposure = checked) } },
        )

        val range = stream.exposureRange
        if (range != null) {
            val value = settings.exposure.coerceIn(range.min, range.max)
            LabeledSlider(
                label = stringResource(R.string.camera_exposure),
                valueText = formatExposure(value),
                value = exposureToSlider(value, range.min, range.max),
                enabled = !settings.autoExposure,
                onValueChange = { t ->
                    val exposure = sliderToExposure(t, range.min, range.max)
                    onSettingsChange { it.copy(exposure = exposure) }
                },
            )
        } else {
            Text(
                stringResource(R.string.camera_exposure_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LabeledSlider(
            label = stringResource(R.string.camera_gain),
            valueText = "${settings.gainPercent} %",
            value = settings.gainPercent / 100f,
            onValueChange = { t -> onSettingsChange { it.copy(gainPercent = (t * 100).roundToInt()) } },
        )

        SwitchRow(
            label = stringResource(R.string.camera_auto_white_balance),
            checked = settings.autoWhiteBalance,
            onCheckedChange = { checked -> onSettingsChange { it.copy(autoWhiteBalance = checked) } },
        )
    }
}

@Composable
private fun SignalLevel(peakLevel: Float) {
    val saturated = peakLevel >= SATURATION_LEVEL
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.camera_peak_level),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (saturated) stringResource(R.string.camera_saturated)
                else String.format(Locale.ROOT, "%.0f %%", peakLevel * 100),
                style = NumericTextStyle,
                color = if (saturated) ErrorRed else MaterialTheme.colorScheme.onSurface,
            )
        }
        LinearProgressIndicator(
            progress = { peakLevel.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            color = if (saturated) ErrorRed else SuccessGreen,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean = true,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = NumericTextStyle)
        }
        Slider(value = value, onValueChange = onValueChange, enabled = enabled)
    }
}

/** Exposure slider is logarithmic: equal steps change the exposure by equal ratios. */
private fun exposureToSlider(value: Int, min: Int, max: Int): Float =
    ((ln(value.toFloat()) - ln(min.toFloat())) / (ln(max.toFloat()) - ln(min.toFloat()))).coerceIn(0f, 1f)

private fun sliderToExposure(t: Float, min: Int, max: Int): Int =
    exp(ln(min.toFloat()) + t * (ln(max.toFloat()) - ln(min.toFloat()))).roundToInt().coerceIn(min, max)

/** UVC exposure units are 100 µs. */
private fun formatExposure(units: Int): String {
    val ms = units / 10f
    return if (ms < 10f) String.format(Locale.ROOT, "%.1f ms", ms) else String.format(Locale.ROOT, "%.0f ms", ms)
}

private const val SATURATION_LEVEL = 0.98f
