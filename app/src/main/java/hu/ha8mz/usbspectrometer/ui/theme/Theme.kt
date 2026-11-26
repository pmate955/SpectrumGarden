package hu.ha8mz.usbspectrometer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val SpectrometerColors = darkColorScheme(
    primary = Amber,
    onPrimary = OnAmber,
    primaryContainer = AmberContainer,
    onPrimaryContainer = Amber,
    secondary = Cyan,
    onSecondary = OnCyan,
    background = Background,
    onBackground = OnBackground,
    surface = Surface,
    onSurface = OnBackground,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = OnSurfaceVariant,
    surfaceContainerLowest = Background,
    surfaceContainerLow = Surface,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHighest,
    outline = Outline,
    outlineVariant = OutlineVariant,
    error = ErrorRed,
)

private val BaseTypography = Typography()

private val SpectrometerTypography = BaseTypography.copy(
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    labelSmall = BaseTypography.labelSmall.copy(letterSpacing = 0.4.sp),
)

/** Monospaced style for numeric readouts (nm values, exposure, coordinates). */
val NumericTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    fontWeight = FontWeight.Medium,
)

/**
 * The app always uses the dark scheme: it is a measuring instrument that is often used in dim
 * light, and the spectrum colors read best on a dark background.
 */
@Composable
fun SpectrometerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SpectrometerColors,
        typography = SpectrometerTypography,
        content = content,
    )
}
