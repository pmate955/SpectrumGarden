package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.spectrum.Calibration
import hu.ha8mz.usbspectrometer.spectrum.CalibrationPoint
import hu.ha8mz.usbspectrometer.spectrum.LinearFit
import hu.ha8mz.usbspectrometer.ui.CalibrationSession
import hu.ha8mz.usbspectrometer.ui.theme.Cyan
import hu.ha8mz.usbspectrometer.ui.theme.ErrorRed
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen
import kotlin.math.abs

/**
 * Calibration mode: tap a peak on the chart, then pick its known wavelength. Two or more points
 * give a linear pixel → nm mapping.
 *
 * @param toDisplayPixel converts a raw camera column to the displayed column (for showing values)
 * @param dispersion nm per displayed pixel of the current fit, or null if there is no fit yet
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalibrationPanel(
    session: CalibrationSession,
    toDisplayPixel: (Float) -> Float,
    fit: LinearFit?,
    dispersion: Float?,
    hasSavedCalibration: Boolean,
    onAssign: (Float) -> Unit,
    onRemove: (CalibrationPoint) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onClearSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = session.selectedRawPixel
    val directionOk = dispersion == null || dispersion > 0f
    var customText by remember { mutableStateOf("") }
    val customValue = customText.replace(',', '.').toFloatOrNull()?.takeIf { it in 200f..1200f }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = if (selected == null) {
                stringResource(R.string.calibration_step_select)
            } else {
                stringResource(R.string.calibration_step_assign, "%.1f".format(toDisplayPixel(selected)))
            },
            style = MaterialTheme.typography.bodyMedium,
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Calibration.CFL_REFERENCE_LINES.forEach { line ->
                val used = session.points.any { abs(it.nm - line.nm) < 0.05f }
                FilterChip(
                    selected = used,
                    enabled = selected != null,
                    onClick = { onAssign(line.nm) },
                    label = { Text("%.1f %s".format(line.nm, line.element), style = NumericTextStyle) },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it },
                label = { Text(stringResource(R.string.calibration_custom_nm)) },
                singleLine = true,
                enabled = selected != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    customValue?.let { onAssign(it); customText = "" }
                }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = { customValue?.let { onAssign(it); customText = "" } },
                enabled = selected != null && customValue != null,
            ) { Text(stringResource(R.string.calibration_add)) }
        }

        if (session.points.isNotEmpty()) {
            HorizontalDivider()
            session.points.forEach { point ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(
                            R.string.calibration_point,
                            "%.1f".format(point.nm),
                            "%.1f".format(toDisplayPixel(point.rawPixel)),
                        ),
                        style = NumericTextStyle,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { onRemove(point) }, modifier = Modifier.size(32.dp)) {
                        Text("×", style = MaterialTheme.typography.titleMedium, color = ErrorRed)
                    }
                }
            }
        }

        if (fit != null && dispersion != null) {
            Text(
                stringResource(R.string.calibration_dispersion, "%.3f".format(dispersion)),
                style = NumericTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (session.points.size >= 3) {
                Text(
                    stringResource(R.string.calibration_rms, "%.2f".format(fit.rmsError)),
                    style = NumericTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!directionOk) {
            Text(
                stringResource(R.string.calibration_wrong_direction),
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRed,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.calibration_cancel)) }
            if (hasSavedCalibration) {
                TextButton(onClick = onClearSaved) {
                    Text(stringResource(R.string.calibration_clear), color = ErrorRed)
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSave, enabled = fit != null && directionOk) {
                Text(stringResource(R.string.calibration_save))
            }
        }
    }
}

/**
 * Calibration tab: while a calibration is in progress shows [CalibrationPanel], otherwise a
 * summary of the saved calibration with a button to start a new one.
 */
@Composable
fun CalibrationTab(
    session: CalibrationSession?,
    saved: Calibration?,
    savedDispersion: Float?,
    toDisplayPixel: (Float) -> Float,
    fit: LinearFit?,
    dispersion: Float?,
    onStart: () -> Unit,
    onAssign: (Float) -> Unit,
    onRemove: (CalibrationPoint) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onClearSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (session != null) {
        CalibrationPanel(
            session = session,
            toDisplayPixel = toDisplayPixel,
            fit = fit,
            dispersion = dispersion,
            hasSavedCalibration = saved != null,
            onAssign = onAssign,
            onRemove = onRemove,
            onSave = onSave,
            onCancel = onCancel,
            onClearSaved = onClearSaved,
            modifier = modifier,
        )
        return
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (saved != null) {
            Text(stringResource(R.string.calibration_saved_title), style = MaterialTheme.typography.titleSmall, color = SuccessGreen)
            savedDispersion?.let {
                Text(stringResource(R.string.calibration_dispersion, "%.3f".format(it)), style = NumericTextStyle)
            }
            Text(stringResource(R.string.calibration_rms, "%.2f".format(saved.fit.rmsError)), style = NumericTextStyle)
            Text(
                saved.points.joinToString("  ·  ") { "%.1f nm".format(it.nm) },
                style = NumericTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(stringResource(R.string.calibration_none), style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onStart) { Text(stringResource(R.string.calibration_start)) }
            if (saved != null) {
                TextButton(onClick = onClearSaved) { Text(stringResource(R.string.calibration_clear), color = ErrorRed) }
            }
        }
    }
}
