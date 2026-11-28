package hu.ha8mz.spectrumgarden.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import hu.ha8mz.spectrumgarden.spectrum.Roi
import hu.ha8mz.spectrumgarden.ui.theme.Accent
import kotlin.math.abs

private enum class DragMode { Move, ResizeStart, ResizeEnd }

/**
 * Draws the ROI over the camera preview (display coordinates) and lets the user move it by
 * dragging, or change its horizontal extent by dragging its left / right edge.
 * With [editable] false it is only drawn.
 */
@Composable
fun RoiOverlay(roi: Roi, onRoiChange: (Roi) -> Unit, modifier: Modifier = Modifier, editable: Boolean = true) {
    val currentRoi by rememberUpdatedState(roi)
    val onChange by rememberUpdatedState(onRoiChange)
    val dragState = remember { arrayOfNulls<DragMode>(1) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(editable) {
                if (!editable) return@pointerInput
                val edgeTolerance = 24.dp.toPx()
                detectDragGestures(
                    onDragStart = { start ->
                        val rect = currentRoi.toRect(Size(size.width.toFloat(), size.height.toFloat()))
                        val nearVertically = start.y in (rect.top - edgeTolerance)..(rect.bottom + edgeTolerance)
                        dragState[0] = when {
                            !nearVertically -> null
                            abs(start.x - rect.left) < edgeTolerance -> DragMode.ResizeStart
                            abs(start.x - rect.right) < edgeTolerance -> DragMode.ResizeEnd
                            start.x in rect.left..rect.right -> DragMode.Move
                            else -> null
                        }
                    },
                    onDragEnd = { dragState[0] = null },
                    onDragCancel = { dragState[0] = null },
                ) { change, drag ->
                    val mode = dragState[0] ?: return@detectDragGestures
                    change.consume()
                    val dx = drag.x / size.width
                    val dy = drag.y / size.height
                    val r = currentRoi
                    val updated = when (mode) {
                        DragMode.Move -> {
                            val w = r.endX - r.startX
                            val start = (r.startX + dx).coerceIn(0f, 1f - w)
                            r.copy(startX = start, endX = start + w, centerY = r.centerY + dy)
                        }
                        DragMode.ResizeStart -> r.copy(startX = (r.startX + dx).coerceAtMost(r.endX - Roi.MIN_WIDTH))
                        DragMode.ResizeEnd -> r.copy(endX = (r.endX + dx).coerceAtLeast(r.startX + Roi.MIN_WIDTH))
                    }
                    onChange(updated.normalized())
                }
            },
    ) {
        val rect = roi.toRect(size)
        val stroke = 1.5.dp.toPx()
        // Keep very thin ROIs visible.
        val minVisible = 4.dp.toPx()
        val visible = if (rect.height < minVisible) {
            Rect(rect.left, rect.center.y - minVisible / 2, rect.right, rect.center.y + minVisible / 2)
        } else {
            rect
        }

        drawRect(Accent.copy(alpha = 0.10f), visible.topLeft, visible.size)
        drawRect(Accent, visible.topLeft, visible.size, style = Stroke(stroke))
        if (!editable) return@Canvas

        // Edge handles.
        val handleHeight = maxOf(visible.height + 12.dp.toPx(), 20.dp.toPx())
        val handleTop = visible.center.y - handleHeight / 2
        for (x in listOf(visible.left, visible.right)) {
            drawLine(Accent, Offset(x, handleTop), Offset(x, handleTop + handleHeight), strokeWidth = 4.dp.toPx())
        }
    }
}

private fun Roi.toRect(size: Size): Rect {
    val top = (centerY - height / 2f) * size.height
    val bottom = (centerY + height / 2f) * size.height
    return Rect(startX * size.width, top, endX * size.width, bottom)
}
