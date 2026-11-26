package hu.ha8mz.usbspectrometer.ui.components

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import hu.ha8mz.usbspectrometer.R
import hu.ha8mz.usbspectrometer.spectrum.Roi
import hu.ha8mz.usbspectrometer.ui.CameraPermission
import hu.ha8mz.usbspectrometer.ui.theme.Amber
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import hu.ha8mz.usbspectrometer.ui.theme.SuccessGreen
import hu.ha8mz.usbspectrometer.usb.CameraState
import java.util.Locale

/**
 * The raw camera image (16:9) with the ROI overlay and the device status, or — when hidden while
 * streaming — a slim status bar. The TextureView stays in place in both cases (just shrunk to
 * 1 dp) because libuvc only streams while a preview surface exists.
 */
@Composable
fun CameraPreviewPane(
    camera: CameraState,
    cameraPermission: CameraPermission,
    onRequestCameraPermission: () -> Unit,
    flipHorizontal: Boolean,
    frameRate: Float,
    roi: Roi,
    onRoiChange: (Roi) -> Unit,
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onPreviewTexture: (SurfaceTexture) -> Unit,
    onPreviewTextureDestroyed: (SurfaceTexture) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val streaming = camera is CameraState.Streaming
    // Messages (permission, errors) need the full pane, so it can only be collapsed while streaming.
    val collapsed = streaming && !visible

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (collapsed) Modifier.height(44.dp) else Modifier.aspectRatio(16f / 9f))
            .clip(shape)
            .background(if (collapsed) MaterialTheme.colorScheme.surface else Color.Black)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        contentAlignment = Alignment.Center,
    ) {
        CameraTextureView(
            onAvailable = onPreviewTexture,
            onDestroyed = onPreviewTextureDestroyed,
            modifier = if (collapsed) {
                Modifier
                    .size(1.dp)
                    .graphicsLayer { alpha = 0f }
            } else {
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = if (flipHorizontal) -1f else 1f }
            },
        )

        if (collapsed) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DeviceStatus(camera, cameraPermission, Modifier.weight(1f))
                Text(fpsText(frameRate), style = NumericTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { onVisibleChange(true) }) {
                    Icon(painterResource(R.drawable.ic_visibility), stringResource(R.string.preview_show))
                }
            }
            return@Box
        }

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
            is CameraState.Streaming -> {
                RoiOverlay(roi = roi, onRoiChange = onRoiChange)
                Text(
                    text = fpsText(frameRate),
                    style = NumericTextStyle,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(OverlayBackground, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                IconButton(
                    onClick = { onVisibleChange(false) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(36.dp)
                        .background(OverlayBackground, CircleShape),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_visibility_off),
                        stringResource(R.string.preview_hide),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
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
}

private val OverlayBackground = Color(0x99000000)

private fun fpsText(frameRate: Float) = String.format(Locale.ROOT, "%.0f fps", frameRate)

/** Status dot + text: device name and resolution, or what the app is waiting for. */
@Composable
fun DeviceStatus(camera: CameraState, permission: CameraPermission, modifier: Modifier = Modifier) {
    val permissionMissing = permission == CameraPermission.Denied || permission == CameraPermission.PermanentlyDenied
    val (color, text) = if (permissionMissing) {
        MaterialTheme.colorScheme.error to stringResource(R.string.status_camera_permission)
    } else when (camera) {
        CameraState.Idle, CameraState.NoDevice ->
            MaterialTheme.colorScheme.onSurfaceVariant to stringResource(R.string.status_disconnected)
        is CameraState.WaitingForPermission -> Amber to stringResource(R.string.status_waiting_permission)
        is CameraState.PermissionDenied ->
            MaterialTheme.colorScheme.error to stringResource(R.string.status_permission_denied)
        is CameraState.Opening -> Amber to stringResource(R.string.status_connecting)
        is CameraState.Streaming -> SuccessGreen to stringResource(
            R.string.status_connected, camera.info.deviceName, camera.info.width, camera.info.height,
        )
        is CameraState.Error -> MaterialTheme.colorScheme.error to stringResource(R.string.status_error)
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(
            Modifier
                .size(8.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = NumericTextStyle, color = Color(0xFFD0D7DE), maxLines = 1)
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
