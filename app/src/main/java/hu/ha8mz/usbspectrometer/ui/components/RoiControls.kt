package hu.ha8mz.usbspectrometer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.spectrum.Roi
import kotlin.math.roundToInt

/**
 * ROI tab: automatic band search, flip, and pixel-exact adjustment of the ROI
 * (start / end column, center row, height).
 */
@Composable
fun RoiControls(
    roi: Roi,
    imageWidth: Int,
    imageHeight: Int,
    flipHorizontal: Boolean,
    onRoiChange: (Roi) -> Unit,
    onFlipChange: (Boolean) -> Unit,
    onLocateBand: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val px = roi.toPixels(imageWidth, imageHeight)
    val dx = 1f / imageWidth
    val dy = 1f / imageHeight

    fun update(transform: (Roi) -> Roi) = onRoiChange(transform(roi).normalized())

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onLocateBand, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.roi_locate))
            }
            OutlinedButton(onClick = onReset) { Text(stringResource(R.string.roi_reset)) }
        }
        Text(
            stringResource(R.string.roi_drag_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SwitchRow(stringResource(R.string.roi_flip), flipHorizontal, onFlipChange)

        StepperRow(
            label = stringResource(R.string.roi_start_x),
            valueText = "${px.x0}",
            onDecrement = { update { it.copy(startX = it.startX - dx) } },
            onIncrement = { update { it.copy(startX = minOf(it.startX + dx, it.endX - Roi.MIN_WIDTH)) } },
        )
        StepperRow(
            label = stringResource(R.string.roi_end_x),
            valueText = "${px.x1}",
            onDecrement = { update { it.copy(endX = maxOf(it.endX - dx, it.startX + Roi.MIN_WIDTH)) } },
            onIncrement = { update { it.copy(endX = it.endX + dx) } },
        )
        StepperRow(
            label = stringResource(R.string.roi_center_y),
            valueText = "${(roi.centerY * imageHeight).roundToInt()}",
            onDecrement = { update { it.copy(centerY = it.centerY - dy) } },
            onIncrement = { update { it.copy(centerY = it.centerY + dy) } },
        )
        StepperRow(
            label = stringResource(R.string.roi_height),
            valueText = "${px.height}",
            onDecrement = { update { it.copy(height = it.height - dy) } },
            onIncrement = { update { it.copy(height = it.height + dy) } },
        )
    }
}
