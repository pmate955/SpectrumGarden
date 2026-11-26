package hu.ha8mz.usbspectrometer.ui.components

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import hu.ha8mz.usbspectrometer.usb.CameraState
import hu.ha8mz.usbspectrometer.ui.theme.NumericTextStyle
import java.util.Locale

/**
 * 16:9 area showing the raw camera image. The TextureView is always present so its surface is
 * ready before the camera starts; status messages are drawn on top while not streaming.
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
    onPreviewTexture: (SurfaceTexture?) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        contentAlignment = Alignment.Center,
    ) {
        CameraTextureView(
            onPreviewTexture = onPreviewTexture,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = if (flipHorizontal) -1f else 1f },
        )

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
                    text = String.format(Locale.ROOT, "%.0f fps", frameRate),
                    style = NumericTextStyle,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(Color(0x99000000), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            is CameraState.Error -> PaneMessage(
                title = stringResource(R.string.preview_error_title),
                subtitle = camera.message,
                tint = MaterialTheme.colorScheme.error,
                actionLabel = stringResource(R.string.action_retry),
                onAction = onRetry,
            )
        }
    }
}

@Composable
private fun CameraTextureView(onPreviewTexture: (SurfaceTexture?) -> Unit, modifier: Modifier) {
    val callback = rememberUpdatedState(onPreviewTexture)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        callback.value(surface)
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                    // The camera controller owns and releases the texture once it has detached it.
                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        callback.value(null)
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
