package hu.ha8mz.spectrumgarden.ui.components

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import hu.ha8mz.spectrumgarden.R
import hu.ha8mz.spectrumgarden.spectrum.Roi
import hu.ha8mz.spectrumgarden.ui.CameraPermission
import hu.ha8mz.spectrumgarden.ui.theme.Accent
import hu.ha8mz.spectrumgarden.ui.theme.NumericTextStyle
import hu.ha8mz.spectrumgarden.ui.theme.SuccessGreen
import hu.ha8mz.spectrumgarden.usb.CameraState
import kotlin.math.roundToInt

private enum class PaneMode { Full, Strip, Hidden }

/**
 * The camera image. While streaming it is normally a slim strip around the ROI; it can be
 * enlarged to the full 16:9 image (where the ROI can be dragged) or hidden. Status and error
 * messages always get the full 16:9 pane.
 *
 * The TextureView stays at the same place in the composition in every mode (in hidden mode
 * shrunk to 1 dp) because libuvc only streams while a preview surface exists.
 */
@Composable
fun CameraPreviewPane(
    camera: CameraState,
    cameraPermission: CameraPermission,
    onRequestCameraPermission: () -> Unit,
    flipHorizontal: Boolean,
    roi: Roi,
    onRoiChange: (Roi) -> Unit,
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onPreviewTexture: (SurfaceTexture) -> Unit,
    onPreviewTextureDestroyed: (SurfaceTexture) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val streaming = camera is CameraState.Streaming
    val mode = when {
        !streaming -> PaneMode.Full
        !visible -> PaneMode.Hidden
        expanded -> PaneMode.Full
        else -> PaneMode.Strip
    }
    val shape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                when (mode) {
                    PaneMode.Full -> Modifier.aspectRatio(16f / 9f)
                    PaneMode.Strip -> Modifier.height(STRIP_HEIGHT)
                    PaneMode.Hidden -> Modifier.height(40.dp)
                },
            )
            .clip(shape)
            .background(if (mode == PaneMode.Hidden) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Black)
            .then(if (mode == PaneMode.Strip) Modifier.clickable { onExpandedChange(true) } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        // The full 16:9 image; in strip mode it is positioned so that the ROI is in the middle.
        Box(
            modifier = when (mode) {
                PaneMode.Hidden -> Modifier
                    .size(1.dp)
                    .graphicsLayer { alpha = 0f }
                PaneMode.Full -> Modifier.fillMaxSize()
                PaneMode.Strip -> Modifier.layout { measurable, constraints ->
                    val width = constraints.maxWidth
                    val height = (width * 9f / 16f).roundToInt()
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(width, constraints.maxHeight) {
                        val y = (constraints.maxHeight / 2f - height * roi.centerY).roundToInt()
                        placeable.place(0, y.coerceIn(minOf(0, constraints.maxHeight - height), 0))
                    }
                }
            },
        ) {
            CameraTextureView(
                onAvailable = onPreviewTexture,
                onDestroyed = onPreviewTextureDestroyed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = if (flipHorizontal) -1f else 1f },
            )
            if (streaming && mode != PaneMode.Hidden) {
                RoiOverlay(roi = roi, onRoiChange = onRoiChange, editable = mode == PaneMode.Full)
            }
        }

        when (mode) {
            PaneMode.Hidden -> Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DeviceStatus(camera, cameraPermission, Modifier.weight(1f))
                IconButton(onClick = { onVisibleChange(true) }) {
                    Icon(painterResource(R.drawable.ic_visibility), stringResource(R.string.preview_show))
                }
            }
            PaneMode.Strip -> OverlayButtons(
                expanded = false,
                onExpandedChange = onExpandedChange,
                onHide = { onVisibleChange(false) },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp),
            )
            PaneMode.Full -> FullPaneContent(
                camera = camera,
                cameraPermission = cameraPermission,
                onRequestCameraPermission = onRequestCameraPermission,
                onRetry = onRetry,
                onCollapse = { onExpandedChange(false) },
                onHide = { onVisibleChange(false) },
            )
        }
    }
}

/** Height of the camera strip shown around the ROI. */
private val STRIP_HEIGHT = 60.dp

@Composable
private fun BoxScope.FullPaneContent(
    camera: CameraState,
    cameraPermission: CameraPermission,
    onRequestCameraPermission: () -> Unit,
    onRetry: () -> Unit,
    onCollapse: () -> Unit,
    onHide: () -> Unit,
) {
    val permissionMissing = cameraPermission == CameraPermission.Denied ||
        cameraPermission == CameraPermission.PermanentlyDenied
    if (permissionMissing) {
        PaneMessage(
            title = stringResource(R.string.preview_camera_permission_title),
            subtitle = stringResource(R.string.preview_camera_permission_subtitle),
            tint = MaterialTheme.colorScheme.error,
            actionLabel = stringResource(
                if (cameraPermission == CameraPermission.PermanentlyDenied) R.string.action_open_settings
                else R.string.action_grant,
            ),
            onAction = onRequestCameraPermission,
        )
    } else when (camera) {
        CameraState.Idle, CameraState.NoDevice -> PaneMessage(
            title = stringResource(R.string.preview_no_device_title),
            subtitle = stringResource(R.string.preview_no_device_subtitle),
        )
        is CameraState.WaitingForPermission -> PaneMessage(
            title = stringResource(R.string.preview_permission_title),
            subtitle = stringResource(R.string.preview_permission_subtitle),
        )
        is CameraState.PermissionDenied -> PaneMessage(
            title = stringResource(R.string.preview_permission_denied_title),
            subtitle = stringResource(R.string.preview_permission_denied_subtitle),
            tint = MaterialTheme.colorScheme.error,
            actionLabel = stringResource(R.string.action_retry),
            onAction = onRetry,
        )
        is CameraState.Opening -> CircularProgressIndicator()
        is CameraState.Streaming -> OverlayButtons(
            expanded = true,
            onExpandedChange = { if (!it) onCollapse() },
            onHide = onHide,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
        )
        is CameraState.Error -> PaneMessage(
            title = stringResource(R.string.preview_error_title),
            subtitle = camera.message,
            tint = MaterialTheme.colorScheme.error,
            actionLabel = stringResource(R.string.action_retry),
            onAction = onRetry,
        )
    }

    DeviceStatus(
        camera,
        cameraPermission,
        Modifier
            .align(Alignment.TopStart)
            .padding(8.dp)
            .background(OverlayBackground, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Enlarge / shrink and hide buttons on the camera image. */
@Composable
private fun OverlayButtons(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OverlayButton(
            icon = if (expanded) R.drawable.ic_collapse else R.drawable.ic_expand,
            description = stringResource(if (expanded) R.string.preview_shrink else R.string.preview_enlarge),
            onClick = { onExpandedChange(!expanded) },
        )
        OverlayButton(R.drawable.ic_visibility_off, stringResource(R.string.preview_hide), onHide)
    }
}

@Composable
private fun OverlayButton(@DrawableRes icon: Int, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(40.dp),
        colors = IconButtonDefaults.iconButtonColors(containerColor = OverlayBackground),
    ) {
        Icon(painterResource(icon), description, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

private val OverlayBackground = Color(0xB31E1F22)

/** Status dot + text: device name and resolution, or what the app is waiting for. */
@Composable
fun DeviceStatus(camera: CameraState, permission: CameraPermission, modifier: Modifier = Modifier) {
    val permissionMissing = permission == CameraPermission.Denied || permission == CameraPermission.PermanentlyDenied
    val (color, text) = if (permissionMissing) {
        MaterialTheme.colorScheme.error to stringResource(R.string.status_camera_permission)
    } else when (camera) {
        CameraState.Idle, CameraState.NoDevice ->
            MaterialTheme.colorScheme.onSurfaceVariant to stringResource(R.string.status_disconnected)
        is CameraState.WaitingForPermission -> Accent to stringResource(R.string.status_waiting_permission)
        is CameraState.PermissionDenied ->
            MaterialTheme.colorScheme.error to stringResource(R.string.status_permission_denied)
        is CameraState.Opening -> Accent to stringResource(R.string.status_connecting)
        is CameraState.Streaming -> SuccessGreen to stringResource(
            R.string.status_connected, camera.info.deviceName, camera.info.width, camera.info.height,
        )
        is CameraState.Error -> MaterialTheme.colorScheme.error to stringResource(R.string.status_error)
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(
            Modifier
                .size(7.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = NumericTextStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun CameraTextureView(
    onAvailable: (SurfaceTexture) -> Unit,
    onDestroyed: (SurfaceTexture) -> Unit,
    modifier: Modifier,
) {
    val available = rememberUpdatedState(onAvailable)
    val destroyed = rememberUpdatedState(onDestroyed)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        available.value(surface)
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                    // The camera controller detaches and releases the texture.
                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        destroyed.value(surface)
                        return false
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
    )
}

@Composable
private fun PaneMessage(
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_usb),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(32.dp),
        )
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}
