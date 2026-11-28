package hu.ha8mz.spectrumgarden.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.spectrum.Calibration
import hu.ha8mz.spectrumgarden.spectrum.CalibrationPoint
import hu.ha8mz.spectrumgarden.spectrum.LinearFit
import hu.ha8mz.spectrumgarden.spectrum.ReferenceLine
import hu.ha8mz.spectrumgarden.ui.CalibrationSession
import hu.ha8mz.spectrumgarden.ui.theme.NumericTextStyle
import kotlin.math.abs

/**
 * Calibration mode, below the chart: tap a peak on the chart, then pick its known wavelength.
 * Two or more points give a linear pixel → nm mapping. Save / cancel live in the top bar.
 *
 * @param toDisplayPixel converts a raw camera column to the displayed column (for showing values)
 * @param dispersion nm per displayed pixel of the current fit, or null if there is no fit yet
 */
@Composable
fun CalibrationPanel(
    session: CalibrationSession,
    toDisplayPixel: (Float) -> Float,
    fit: LinearFit?,
    dispersion: Float?,
    onAssign: (Float) -> Unit,
    onRemove: (CalibrationPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = session.selectedRawPixel
    var customText by remember { mutableStateOf("") }
    val customValue = customText.replace(',', '.').toFloatOrNull()?.takeIf { it in 200f..1200f }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selected == null) {
            Text(
                stringResource(R.string.calibration_step_select),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                stringResource(R.string.calibration_step_assign, "%.1f".format(toDisplayPixel(selected))),
                style = MaterialTheme.typography.titleSmall.merge(NumericTextStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize)),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Calibration.CFL_REFERENCE_LINES.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { line ->
                        LineButton(
                            line = line,
                            assigned = session.points.any { abs(it.nm - line.nm) < 0.05f },
                            enabled = selected != null,
                            onClick = { onAssign(line.nm) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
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
            Column {
                session.points.forEach { point ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(
                                R.string.calibration_point,
                                "%.1f".format(point.nm),
                                "%.1f".format(toDisplayPixel(point.rawPixel)),
                            ),
                            style = MaterialTheme.typography.bodyMedium.merge(NumericTextStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize)),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { onRemove(point) }) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                stringResource(R.string.calibration_remove_point, "%.1f".format(point.nm)),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        FitSummary(session.points.size, fit, dispersion)
    }
}

@Composable
private fun LineButton(
    line: ReferenceLine,
    assigned: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = if (assigned) colors.primaryContainer else colors.background,
        border = if (assigned) null else BorderStroke(1.dp, colors.outline),
        modifier = modifier.height(44.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val alpha = if (enabled || assigned) 1f else 0.5f
            Text(
                "%.1f".format(line.nm),
                style = NumericTextStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                color = (if (assigned) colors.onPrimaryContainer else colors.onSurface).copy(alpha = alpha),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                line.element,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
private fun FitSummary(points: Int, fit: LinearFit?, dispersion: Float?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        if (fit != null && dispersion != null) {
            Text(
                stringResource(R.string.calibration_fit_summary, points, "%.3f".format(abs(dispersion))),
                style = NumericTextStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
            )
            if (dispersion <= 0f) {
                Text(
                    stringResource(R.string.calibration_wrong_direction),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (points >= 3) {
                Text(stringResource(R.string.calibration_rms, "%.2f".format(fit.rmsError)), style = NumericTextStyle, color = muted)
            } else {
                Text(stringResource(R.string.calibration_need_third), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        } else {
            Text(stringResource(R.string.calibration_need_two), style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}
