package hu.ha8mz.spectrumgarden.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val SpectrometerColors = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = AccentContainer,
    onPrimaryContainer = OnAccentContainer,
    secondary = Accent,
    onSecondary = OnAccent,
    secondaryContainer = SurfaceHighest,
    onSecondaryContainer = OnBackground,
    tertiary = Accent,
    background = Background,
    onBackground = OnBackground,
    surface = Background,
    onSurface = OnBackground,
    surfaceVariant = SurfaceHighest,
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
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.Medium, fontSize = 20.sp),
)

/** Numeric readouts (nm values, exposure, coordinates): equal-width digits so values don't jitter. */
val NumericTextStyle = TextStyle(
    fontSize = 13.sp,
    fontFeatureSettings = "tnum",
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
