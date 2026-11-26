package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.spectrum.DisplayMode
import hu.ha8mz.usbspectrometer.spectrum.RoiPixels
import hu.ha8mz.usbspectrometer.spectrum.StoredSpectrum
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen
import java.text.DateFormat
import java.util.Date

/**
 * Reference tab: capture a dark frame (subtracted from everything) and a reference spectrum
 * (light source without sample), and choose intensity / transmission / absorbance display.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferenceControls(
    dark: StoredSpectrum?,
    reference: StoredSpectrum?,
    roiPixels: RoiPixels,
    flip: Boolean,
    currentExposure: Int?,
    displayMode: DisplayMode,
    showReferenceCurve: Boolean,
    onCaptureDark: () -> Unit,
    onClearDark: () -> Unit,
    onCaptureReference: () -> Unit,
    onClearReference: () -> Unit,
    onModeChange: (DisplayMode) -> Unit,
    onShowReferenceCurveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val referenceValid = reference?.matches(roiPixels, flip) == true

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CaptureSection(
            title = stringResource(R.string.reference_dark_title),
            hint = stringResource(R.string.reference_dark_hint),
            stored = dark,
            valid = dark?.matches(roiPixels, flip) == true,
            currentExposure = currentExposure,
            onCapture = onCaptureDark,
            onClear = onClearDark,
        )
        HorizontalDivider()
        CaptureSection(
            title = stringResource(R.string.reference_reference_title),
            hint = stringResource(R.string.reference_reference_hint),
            stored = reference,
            valid = referenceValid,
            currentExposure = currentExposure,
            onCapture = onCaptureReference,
            onClear = onClearReference,
        )
        HorizontalDivider()

        Text(stringResource(R.string.reference_display), style = MaterialTheme.typography.titleSmall)
        val modes = DisplayMode.entries
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = displayMode == mode,
                    onClick = { onModeChange(mode) },
                    enabled = mode == DisplayMode.Intensity || referenceValid,
                    shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    icon = {},
                    label = {
                        Text(
                            stringResource(mode.shortLabel),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                )
            }
        }
        if (displayMode == DisplayMode.Intensity && referenceValid) {
            SwitchRow(stringResource(R.string.reference_show_curve), showReferenceCurve, onShowReferenceCurveChange)
        }
    }
}

@Composable
private fun CaptureSection(
    title: String,
    hint: String,
    stored: StoredSpectrum?,
    valid: Boolean,
    currentExposure: Int?,
    onCapture: () -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        val (status, color) = when {
            stored == null -> stringResource(R.string.reference_status_none) to MaterialTheme.colorScheme.onSurfaceVariant
            !valid -> stringResource(R.string.reference_status_roi_changed) to Amber
            stored.exposure != currentExposure ->
                stringResource(R.string.reference_status_exposure_changed, stored.time()) to Amber
            else -> stringResource(R.string.reference_status_active, stored.time()) to SuccessGreen
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = color)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onCapture) {
                Text(stringResource(if (stored == null) R.string.reference_capture else R.string.reference_recapture))
            }
            if (stored != null) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.reference_clear), color = Color(0xFFFF6B6B)) }
            }
        }
    }
}

private fun StoredSpectrum.time(): String = DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(capturedAtMillis))

private val DisplayMode.shortLabel: Int
    get() = when (this) {
        DisplayMode.Intensity -> R.string.mode_intensity
        DisplayMode.Transmission -> R.string.mode_transmission_short
        DisplayMode.Absorbance -> R.string.mode_absorbance_short
    }
