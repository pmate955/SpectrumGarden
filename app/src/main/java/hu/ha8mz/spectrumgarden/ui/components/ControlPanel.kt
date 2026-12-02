package hu.ha8mz.spectrumgarden.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.ui.ControlTab

/**
 * Settings sheet for one section. Not modal: the chart above (or beside) it stays live while
 * settings are changed.
 *
 * As a bottom sheet ([side] false) its top row repeats the tool bar's buttons, so switching
 * sections works the same as opening them.
 * As a side sheet (landscape, the rail stays visible next to it) it has a title and a close button.
 *
 * @param onResize bottom sheet: the handle was dragged; the argument is the height change in dp
 *   (positive = taller)
 * @param onResizeEnd bottom sheet: the handle was released
 */
@Composable
fun SettingsSheet(
    selectedTab: ControlTab,
    onTool: (Tool) -> Unit,
    onClose: () -> Unit,
    side: Boolean,
    modifier: Modifier = Modifier,
    onResize: (deltaDp: Float) -> Unit = {},
    onResizeEnd: () -> Unit = {},
    content: @Composable (ControlTab) -> Unit,
) {
    val density = LocalDensity.current.density
    val dragState = rememberDraggableState { deltaPx -> onResize(-deltaPx / density) }
    Surface(
        modifier = modifier,
        shape = if (side) RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column {
            if (!side) {
                // The handle: drag it to resize the sheet. The touch area spans the full width.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(HANDLE_AREA_HEIGHT)
                        .draggable(dragState, Orientation.Vertical, onDragStopped = { onResizeEnd() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 32.dp, height = 4.dp)
                            .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)),
                    )
                }
            }
            if (side) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, top = 4.dp)) {
                    Text(
                        stringResource(selectedTab.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            stringResource(R.string.sheet_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth()) {
                    Tools.forEach { tool ->
                        val selected = tool is Tool.Section && tool.tab == selectedTab
                        ToolButton(
                            tool,
                            selected = selected,
                            onClick = { onTool(tool) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.fillMaxSize()) {
                content(selectedTab)
            }
        }
    }
}

private val HANDLE_AREA_HEIGHT = 20.dp

/** What the tool bar / rail buttons do: open a settings section, or start calibrating. */
sealed interface Tool {
    data class Section(val tab: ControlTab) : Tool
    data object Calibrate : Tool
}

private val Tools: List<Tool> = ControlTab.entries.map { Tool.Section(it) } + Tool.Calibrate

/** Portrait: a row of tool buttons at the bottom of the screen. */
@Composable
fun ToolBar(onTool: (Tool) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth()) {
            Tools.forEach { tool -> ToolButton(tool, selected = false, onClick = { onTool(tool) }, modifier = Modifier.weight(1f)) }
        }
    }
}

/** Landscape: the tool buttons in a column at the right edge; [selectedTab] is the open section. */
@Composable
fun ToolRail(selectedTab: ControlTab?, onTool: (Tool) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(76.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        verticalArrangement = Arrangement.Center,
    ) {
        Tools.forEach { tool ->
            ToolButton(
                tool,
                selected = tool is Tool.Section && tool.tab == selectedTab,
                onClick = { onTool(tool) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ToolButton(tool: Tool, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = modifier.semantics { this.selected = selected },
    ) {
        Box {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(painterResource(tool.icon), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                Text(stringResource(tool.label), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .size(width = 32.dp, height = 3.dp)
                        .background(color, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)),
                )
            }
        }
    }
}

@get:DrawableRes
private val Tool.icon: Int
    get() = when (this) {
        Tool.Calibrate -> R.drawable.ic_calibrate
        is Tool.Section -> when (tab) {
            ControlTab.Roi -> R.drawable.ic_region
            ControlTab.Camera -> R.drawable.ic_camera
            ControlTab.Processing -> R.drawable.ic_tune
            ControlTab.Reference -> R.drawable.ic_reference
        }
    }

@get:StringRes
private val Tool.label: Int
    get() = when (this) {
        Tool.Calibrate -> R.string.tool_calibrate
        is Tool.Section -> tab.titleRes
    }

/** Centered hint shown in a section that has nothing to control yet. */
@Composable
fun ControlPlaceholder(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@get:StringRes
private val ControlTab.titleRes: Int
    get() = when (this) {
        ControlTab.Roi -> R.string.tab_roi
        ControlTab.Camera -> R.string.tab_camera
        ControlTab.Processing -> R.string.tab_processing
        ControlTab.Reference -> R.string.tab_reference
    }
